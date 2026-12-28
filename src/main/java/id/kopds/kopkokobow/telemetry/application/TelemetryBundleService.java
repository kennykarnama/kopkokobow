package id.kopds.kopkokobow.telemetry.application;

import id.kopds.kopkokobow.reporting.infrastructure.ThermalPrinterService;
import id.kopds.kopkokobow.settings.infrastructure.DatabaseConfig;
import id.kopds.kopkokobow.settings.infrastructure.DatabaseHealthService;
import id.kopds.kopkokobow.telemetry.infrastructure.DeviceIdentityStore;
import id.kopds.kopkokobow.telemetry.infrastructure.DeviceIdentityStore.DeviceIdentity;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.Tracer;
import io.opentelemetry.context.Scope;
import io.opentelemetry.sdk.logs.SdkLoggerProvider;
import io.opentelemetry.sdk.metrics.SdkMeterProvider;
import io.opentelemetry.sdk.trace.SdkTracerProvider;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Provides telemetry file status, self-test trace emission, buffer flushing,
 * and 1-click diagnostic .zip bundle generation for remote WhatsApp debugging.
 */
@Service
public class TelemetryBundleService {

    private static final Logger log = LoggerFactory.getLogger(TelemetryBundleService.class);
    private static final DateTimeFormatter FILE_TS = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

    private final DeviceIdentityStore identityStore;
    private final DatabaseConfig.DatabaseInfo dbInfo;
    private final DatabaseHealthService healthService;
    private final ThermalPrinterService thermalPrinterService;
    private final ObjectProvider<Tracer> tracerProvider;
    private final ObjectProvider<SdkTracerProvider> sdkTracerProvider;
    private final ObjectProvider<SdkMeterProvider> sdkMeterProvider;
    private final ObjectProvider<SdkLoggerProvider> sdkLoggerProvider;
    private final Path telemetryDir;
    private final Path logDir;

    public TelemetryBundleService(
            DeviceIdentityStore identityStore,
            DatabaseConfig.DatabaseInfo dbInfo,
            DatabaseHealthService healthService,
            ThermalPrinterService thermalPrinterService,
            ObjectProvider<Tracer> tracerProvider,
            ObjectProvider<SdkTracerProvider> sdkTracerProvider,
            ObjectProvider<SdkMeterProvider> sdkMeterProvider,
            ObjectProvider<SdkLoggerProvider> sdkLoggerProvider,
            @Value("${kopkokobow.telemetry.dir:${user.home}/.kopkokobow/telemetry}") String telemetryDir,
            @Value("${kopkokobow.log.dir:${user.home}/.kopkokobow/logs}") String logDir
    ) {
        this.identityStore = identityStore;
        this.dbInfo = dbInfo;
        this.healthService = healthService;
        this.thermalPrinterService = thermalPrinterService;
        this.tracerProvider = tracerProvider;
        this.sdkTracerProvider = sdkTracerProvider;
        this.sdkMeterProvider = sdkMeterProvider;
        this.sdkLoggerProvider = sdkLoggerProvider;
        this.telemetryDir = Path.of(telemetryDir);
        this.logDir = Path.of(logDir);
    }

    public Path telemetryDir() {
        return telemetryDir;
    }

    public Path logDir() {
        return logDir;
    }

    public void forceFlushAll() {
        try {
            SdkTracerProvider tp = sdkTracerProvider.getIfAvailable();
            if (tp != null) tp.forceFlush().join(5, TimeUnit.SECONDS);
            SdkMeterProvider mp = sdkMeterProvider.getIfAvailable();
            if (mp != null) mp.forceFlush().join(5, TimeUnit.SECONDS);
            SdkLoggerProvider lp = sdkLoggerProvider.getIfAvailable();
            if (lp != null) lp.forceFlush().join(5, TimeUnit.SECONDS);
        } catch (Exception ex) {
            log.warn("Gagal melakukan flush buffer OpenTelemetry: {}", ex.getMessage());
        }
    }

    public String emitTestTrace(String actor) {
        Tracer tracer = tracerProvider.getIfAvailable();
        if (tracer == null) {
            return "";
        }
        String traceId;
        Span parent = tracer.spanBuilder("ui.test_trace [pengaturan] Uji Kirim Jejak").startSpan();
        try (Scope ps = parent.makeCurrent()) {
            parent.setAttribute("ui.route", "/pengaturan");
            parent.setAttribute("ui.event", "click");
            parent.setAttribute("ui.label", "Uji Kirim Jejak (Test Trace)");
            parent.setAttribute("enduser.id", actor == null ? "system" : actor);
            TelemetryContext.tagReport("telemetry_self_check", LocalDate.now().getYear(), LocalDate.now().getMonthValue(), LocalDate.now());
            Span child = tracer.spanBuilder("kopds.telemetry.self_check").startSpan();
            try (Scope cs = child.makeCurrent()) {
                child.setAttribute("kopds.device.label", identityStore.loadOrCreate().deviceLabel());
                child.setAttribute("kopds.db.state", healthService.lastKnownState().name());
            } finally {
                child.end();
            }
            traceId = parent.getSpanContext().getTraceId();
        } finally {
            parent.end();
        }
        log.info("Test trace OpenTelemetry berhasil dibuat (traceId={}, actor={})", traceId, actor);
        forceFlushAll();
        return traceId;
    }

    public TelemetryStatusSummary getStatusSummary() {
        DeviceIdentity id = identityStore.loadOrCreate();
        List<FileStat> files = List.of(
                statOf("otel-traces.jsonl", telemetryDir.resolve("otel-traces.jsonl")),
                statOf("otel-metrics.jsonl", telemetryDir.resolve("otel-metrics.jsonl")),
                statOf("otel-logs.jsonl", telemetryDir.resolve("otel-logs.jsonl")),
                statOf("kopkokobow.log", logDir.resolve("kopkokobow.log"))
        );
        return new TelemetryStatusSummary(id, telemetryDir, logDir, "OpenTelemetry OTLP/JSON (File Lokal)", files);
    }

    public byte[] buildTelemetryBundleZip(String actor) throws IOException {
        forceFlushAll();
        DeviceIdentity id = identityStore.loadOrCreate();
        String sysInfo = buildSystemInfoText(id, actor);

        try (ByteArrayOutputStream baos = new ByteArrayOutputStream();
             ZipOutputStream zos = new ZipOutputStream(baos)) {

            writeZipEntry(zos, "system-info.txt", sysInfo.getBytes(StandardCharsets.UTF_8));
            addTailFileToZip(zos, "telemetry/otel-traces.jsonl", telemetryDir.resolve("otel-traces.jsonl"), 5 * 1024 * 1024);
            addTailFileToZip(zos, "telemetry/otel-metrics.jsonl", telemetryDir.resolve("otel-metrics.jsonl"), 2 * 1024 * 1024);
            addTailFileToZip(zos, "telemetry/otel-logs.jsonl", telemetryDir.resolve("otel-logs.jsonl"), 5 * 1024 * 1024);
            addTailFileToZip(zos, "logs/kopkokobow.log", logDir.resolve("kopkokobow.log"), 1024 * 1024);

            zos.finish();
            return baos.toByteArray();
        }
    }

    public Path saveDiagnosticBundleToDesktop(String actor) throws IOException {
        DeviceIdentity id = identityStore.loadOrCreate();
        byte[] zipBytes = buildTelemetryBundleZip(actor);
        String slug = id.safeSlug().isBlank() ? "laptop" : id.safeSlug();
        String fileName = "kopds-telemetri-" + slug + "-" + LocalDateTime.now().format(FILE_TS) + ".zip";
        Path desktop = Path.of(System.getProperty("user.home", ""), "Desktop");
        Path targetDir = Files.isDirectory(desktop) ? desktop : telemetryDir;
        Files.createDirectories(targetDir);
        Path target = targetDir.resolve(fileName);
        Files.write(target, zipBytes);
        return target;
    }

    private String buildSystemInfoText(DeviceIdentity id, String actor) {
        Runtime rt = Runtime.getRuntime();
        long heapUsedMb = (rt.totalMemory() - rt.freeMemory()) / (1024L * 1024L);
        long heapMaxMb = rt.maxMemory() / (1024L * 1024L);
        String printerMode;
        try {
            printerMode = thermalPrinterService.loadConfig().mode().name();
        } catch (Exception ex) {
            printerMode = "UNKNOWN";
        }
        return """
                === KOPERASI DHS — PAKET DIAGNOSTIK OPENTELEMETRY ===
                Waktu Ekspor   : %s
                Persona Ekspor : %s
                Device ID      : %s
                Label Laptop   : %s
                Hostname       : %s
                Versi Aplikasi : %s (build: %s)
                Sistem Operasi : %s %s (%s)
                Java Version   : %s
                Heap JVM       : %d MB / %d MB
                Database       : %s
                URL (Masked)   : %s
                Status DB      : %s (%d ms)
                Mode Printer   : %s
                Folder OTel    : %s
                Folder Log     : %s
                """.formatted(
                LocalDateTime.now(),
                actor == null ? "system" : actor,
                id.deviceId(),
                id.deviceLabel(),
                id.hostname(),
                id.appVersion(),
                id.buildTime(),
                id.osName(),
                id.osVersion(),
                System.getProperty("os.arch", "unknown"),
                id.javaVersion(),
                heapUsedMb,
                heapMaxMb,
                dbInfo.providerLabel(),
                dbInfo.maskedUrl(),
                healthService.lastKnownState().name(),
                healthService.lastLatencyMs(),
                printerMode,
                telemetryDir.toAbsolutePath(),
                logDir.toAbsolutePath()
        );
    }

    private void addTailFileToZip(ZipOutputStream zos, String entryName, Path file, int maxBytes) throws IOException {
        if (!Files.isRegularFile(file)) return;
        byte[] data = readTailBytes(file, maxBytes);
        writeZipEntry(zos, entryName, data);
    }

    private byte[] readTailBytes(Path file, int maxBytes) throws IOException {
        long size = Files.size(file);
        if (size <= maxBytes) {
            return Files.readAllBytes(file);
        }
        try (RandomAccessFile raf = new RandomAccessFile(file.toFile(), "r")) {
            long start = size - maxBytes;
            raf.seek(start);
            byte[] buf = new byte[maxBytes];
            int read = raf.read(buf);
            if (read <= 0) return new byte[0];
            // Align to next newline so JSONL remains valid
            int nl = -1;
            for (int i = 0; i < read; i++) {
                if (buf[i] == '\n') {
                    nl = i + 1;
                    break;
                }
            }
            if (nl > 0 && nl < read) {
                byte[] aligned = new byte[read - nl];
                System.arraycopy(buf, nl, aligned, 0, aligned.length);
                return aligned;
            }
            if (read == buf.length) return buf;
            byte[] trimmed = new byte[read];
            System.arraycopy(buf, 0, trimmed, 0, read);
            return trimmed;
        }
    }

    private void writeZipEntry(ZipOutputStream zos, String name, byte[] bytes) throws IOException {
        ZipEntry entry = new ZipEntry(name);
        zos.putNextEntry(entry);
        zos.write(bytes);
        zos.closeEntry();
    }

    private FileStat statOf(String name, Path path) {
        try {
            if (Files.isRegularFile(path)) {
                return new FileStat(name, path.toAbsolutePath().toString(), Files.size(path), true);
            }
        } catch (IOException ignored) {
            // report missing
        }
        return new FileStat(name, path.toAbsolutePath().toString(), 0L, false);
    }

    public record FileStat(String name, String fullPath, long sizeBytes, boolean exists) {
        public String formattedSize() {
            if (!exists) return "Belum ada";
            if (sizeBytes < 1024) return sizeBytes + " B";
            if (sizeBytes < 1024 * 1024) return String.format("%.1f KB", sizeBytes / 1024.0);
            return String.format("%.2f MB", sizeBytes / (1024.0 * 1024.0));
        }
    }

    public record TelemetryStatusSummary(
            DeviceIdentity identity,
            Path telemetryDir,
            Path logDir,
            String modeLabel,
            List<FileStat> files
    ) {}
}
