package id.kopds.kopkokobow.telemetry.infrastructure;

import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.AppenderBase;
import id.kopds.kopkokobow.settings.infrastructure.DatabaseConfig;
import id.kopds.kopkokobow.settings.infrastructure.DatabaseHealthService;
import id.kopds.kopkokobow.settings.infrastructure.DatabaseHealthService.ConnectionState;
import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.api.common.Attributes;
import io.opentelemetry.api.common.AttributesBuilder;
import io.opentelemetry.api.logs.LogRecordBuilder;
import io.opentelemetry.api.logs.Severity;
import io.opentelemetry.api.metrics.LongCounter;
import io.opentelemetry.api.metrics.Meter;
import io.opentelemetry.exporter.logging.otlp.OtlpJsonLoggingLogRecordExporter;
import io.opentelemetry.exporter.logging.otlp.OtlpJsonLoggingMetricExporter;
import io.opentelemetry.exporter.logging.otlp.OtlpJsonLoggingSpanExporter;
import io.opentelemetry.sdk.logs.SdkLoggerProvider;
import io.opentelemetry.sdk.logs.export.LogRecordExporter;
import io.opentelemetry.sdk.metrics.SdkMeterProvider;
import io.opentelemetry.sdk.metrics.export.PeriodicMetricReader;
import io.opentelemetry.sdk.resources.Resource;
import io.opentelemetry.sdk.trace.export.SpanExporter;
import jakarta.annotation.PostConstruct;
import org.slf4j.LoggerFactory;
import org.slf4j.bridge.SLF4JBridgeHandler;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Configures standard OpenTelemetry OTLP/JSON file exporters for traces, metrics, and logs,
 * enriches the OTel Resource with per-laptop identity, and registers low-cardinality runtime meters.
 */
@Configuration
public class OpenTelemetryConfig {

    static {
        // Ensure JUL -> SLF4J bridge is active before OtlpJsonLogging*Exporters emit records
        SLF4JBridgeHandler.removeHandlersForRootLogger();
        SLF4JBridgeHandler.install();
        Logger.getLogger(OtlpJsonLoggingSpanExporter.class.getName()).setLevel(Level.INFO);
        Logger.getLogger(OtlpJsonLoggingMetricExporter.class.getName()).setLevel(Level.INFO);
        Logger.getLogger(OtlpJsonLoggingLogRecordExporter.class.getName()).setLevel(Level.INFO);
    }

    @Bean
    public Resource openTelemetryResource(
            DeviceIdentityStore identityStore,
            DatabaseConfig.DatabaseInfo dbInfo
    ) {
        DeviceIdentityStore.DeviceIdentity id = identityStore.loadOrCreate();
        String schema = DatabaseConfig.extractCurrentSchema(dbInfo.maskedUrl());
        String env = (schema != null && !schema.isBlank()) ? schema : "public";

        AttributesBuilder attrs = Attributes.builder()
                .put("service.name", "kopkokobow")
                .put("service.version", id.appVersion())
                .put("service.instance.id", id.deviceId())
                .put("host.name", id.deviceLabel())
                .put("host.arch", System.getProperty("os.arch", "unknown"))
                .put("os.type", normalizeOsType(id.osName()))
                .put("os.description", id.osName() + " " + id.osVersion())
                .put("process.runtime.name", "Java")
                .put("process.runtime.version", id.javaVersion())
                .put("deployment.environment.name", env)
                .put("kopds.db.provider", dbInfo.providerLabel());

        return Resource.getDefault().merge(Resource.create(attrs.build()));
    }

    @Bean
    public SpanExporter otlpJsonFileSpanExporter() {
        return OtlpJsonLoggingSpanExporter.create();
    }

    @Bean
    public LogRecordExporter otlpJsonFileLogRecordExporter() {
        return OtlpJsonLoggingLogRecordExporter.create();
    }

    @Bean(destroyMethod = "close")
    public SdkMeterProvider otlpSdkMeterProvider(
            Resource resource,
            @Value("${kopkokobow.telemetry.metrics-interval-seconds:60}") long intervalSeconds
    ) {
        long safeInterval = Math.max(10L, intervalSeconds);
        return SdkMeterProvider.builder()
                .setResource(resource)
                .registerMetricReader(
                        PeriodicMetricReader.builder(OtlpJsonLoggingMetricExporter.create())
                                .setInterval(Duration.ofSeconds(safeInterval))
                                .build()
                )
                .build();
    }

    @Bean
    public OtelDomainMeters otelDomainMeters(
            SdkMeterProvider meterProvider,
            DatabaseHealthService healthService
    ) {
        Meter meter = meterProvider.get("kopkokobow");
        meter.gaugeBuilder("kopds.db.status")
                .setDescription("Status koneksi database (1=CONNECTED, 0.5=SLOW, 0=DISCONNECTED)")
                .buildWithCallback(obs -> {
                    ConnectionState st = healthService.lastKnownState();
                    double val = switch (st) {
                        case CONNECTED -> 1.0;
                        case SLOW -> 0.5;
                        case DISCONNECTED -> 0.0;
                    };
                    obs.record(val, Attributes.of(AttributeKey.stringKey("kopds.db.state"), st.name()));
                });
        meter.gaugeBuilder("kopds.db.latency.ms")
                .setDescription("Latensi probe koneksi database terakhir (ms)")
                .setUnit("ms")
                .ofLongs()
                .buildWithCallback(obs -> obs.record(healthService.lastLatencyMs()));
        meter.gaugeBuilder("jvm.memory.heap.used.mb")
                .setDescription("Memori heap JVM terpakai (MB)")
                .setUnit("MB")
                .ofLongs()
                .buildWithCallback(obs -> {
                    Runtime rt = Runtime.getRuntime();
                    obs.record((rt.totalMemory() - rt.freeMemory()) / (1024L * 1024L));
                });

        LongCounter dbTransitions = meter.counterBuilder("kopds.db.transitions")
                .setDescription("Perubahan status konektivitas database")
                .build();
        LongCounter uiErrors = meter.counterBuilder("kopds.ui.errors")
                .setDescription("Jumlah error UI/JS/DB yang tercatat")
                .build();
        LongCounter printerJobs = meter.counterBuilder("kopds.printer.jobs")
                .setDescription("Jumlah cetak struk thermal berdasarkan mode & hasil")
                .build();

        OtelDomainMeters meters = new OtelDomainMeters(dbTransitions, uiErrors, printerJobs);
        healthService.setTransitionListener((prev, next) -> {
            if (prev != null && next != null && prev != next) {
                meters.recordDbTransition(prev.name(), next.name());
            }
        });
        return meters;
    }

    @Bean
    public LogbackOtelBridgeInstaller logbackOtelBridgeInstaller(
            ObjectProvider<SdkLoggerProvider> loggerProviderProvider
    ) {
        return new LogbackOtelBridgeInstaller(loggerProviderProvider);
    }

    public record OtelDomainMeters(
            LongCounter dbTransitions,
            LongCounter uiErrors,
            LongCounter printerJobs
    ) {
        public void recordDbTransition(String from, String to) {
            dbTransitions.add(1, Attributes.of(
                    AttributeKey.stringKey("from"), from == null ? "UNKNOWN" : from,
                    AttributeKey.stringKey("to"), to == null ? "UNKNOWN" : to
            ));
        }

        public void recordUiError(String category, String route) {
            uiErrors.add(1, Attributes.of(
                    AttributeKey.stringKey("category"), category == null ? "unhandled" : category,
                    AttributeKey.stringKey("ui.route"), route == null || route.isBlank() ? "/" : route
            ));
        }

        public void recordPrinterJob(String mode, boolean success) {
            printerJobs.add(1, Attributes.of(
                    AttributeKey.stringKey("kopds.printer.mode"), mode == null ? "UNKNOWN" : mode,
                    AttributeKey.stringKey("result"), success ? "ok" : "error"
            ));
        }
    }

    /**
     * Lightweight Logback -> OpenTelemetry SdkLoggerProvider bridge so WARN/ERROR and app INFO logs
     * are exported in standard OTLP/JSON with correlated traceId/spanId.
     */
    public static class LogbackOtelBridgeInstaller {
        private static final String APPENDER_NAME = "OTEL_SDK_BRIDGE";
        private final ObjectProvider<SdkLoggerProvider> loggerProviderProvider;

        public LogbackOtelBridgeInstaller(ObjectProvider<SdkLoggerProvider> loggerProviderProvider) {
            this.loggerProviderProvider = loggerProviderProvider;
        }

        @PostConstruct
        void install() {
            SdkLoggerProvider sdkLoggerProvider = loggerProviderProvider.getIfAvailable();
            if (sdkLoggerProvider == null) return;
            if (!(LoggerFactory.getILoggerFactory() instanceof LoggerContext ctx)) return;
            ch.qos.logback.classic.Logger root = ctx.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME);
            if (root.getAppender(APPENDER_NAME) != null) return;

            io.opentelemetry.api.logs.Logger otelLogger = sdkLoggerProvider.get("kopkokobow");
            AppenderBase<ILoggingEvent> appender = new AppenderBase<>() {
                @Override
                protected void append(ILoggingEvent event) {
                    String loggerName = event.getLoggerName();
                    if (loggerName != null && loggerName.startsWith("io.opentelemetry.exporter.logging.otlp")) {
                        return; // prevent recursion
                    }
                    ch.qos.logback.classic.Level lvl = event.getLevel();
                    boolean isApp = loggerName != null && loggerName.startsWith("id.kopds.kopkokobow");
                    if (!lvl.isGreaterOrEqual(ch.qos.logback.classic.Level.WARN)
                            && !(isApp && lvl.isGreaterOrEqual(ch.qos.logback.classic.Level.INFO))) {
                        return;
                    }
                    Severity sev = switch (lvl.toInt()) {
                        case ch.qos.logback.classic.Level.ERROR_INT -> Severity.ERROR;
                        case ch.qos.logback.classic.Level.WARN_INT -> Severity.WARN;
                        default -> Severity.INFO;
                    };
                    LogRecordBuilder b = otelLogger.logRecordBuilder()
                            .setTimestamp(Instant.ofEpochMilli(event.getTimeStamp()))
                            .setSeverity(sev)
                            .setSeverityText(lvl.toString())
                            .setBody(TelemetrySanitizer.sanitize(event.getFormattedMessage()))
                            .setAttribute(AttributeKey.stringKey("logger.name"), loggerName == null ? "" : loggerName);
                    var tp = event.getThrowableProxy();
                    if (tp != null) {
                        b.setAttribute(AttributeKey.stringKey("exception.type"), tp.getClassName());
                        b.setAttribute(AttributeKey.stringKey("exception.message"), TelemetrySanitizer.sanitize(tp.getMessage()));
                    }
                    b.emit();
                }
            };
            appender.setName(APPENDER_NAME);
            appender.setContext(ctx);
            appender.start();
            root.addAppender(appender);
        }

        public static void flush(SdkLoggerProvider provider) {
            if (provider != null) {
                provider.forceFlush().join(3, TimeUnit.SECONDS);
            }
        }
    }

    private static String normalizeOsType(String osName) {
        String lower = osName == null ? "" : osName.toLowerCase();
        if (lower.contains("win")) return "windows";
        if (lower.contains("mac")) return "darwin";
        if (lower.contains("linux")) return "linux";
        return lower.isBlank() ? "unknown" : lower;
    }
}
