package id.kopds.kopkokobow;

import id.kopds.kopkokobow.reporting.application.ReportingQueryService;
import id.kopds.kopkokobow.telemetry.application.TelemetryBundleService;
import id.kopds.kopkokobow.telemetry.application.TelemetryContext;
import id.kopds.kopkokobow.telemetry.infrastructure.DeviceIdentityStore;
import id.kopds.kopkokobow.telemetry.infrastructure.TelemetrySanitizer;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.Tracer;
import io.opentelemetry.context.Scope;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "kopkokobow.jdbc-url=jdbc:h2:mem:kopkokobow_otel_test;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH;DB_CLOSE_DELAY=-1",
        "kopkokobow.telemetry.dir=target/test-telemetry",
        "kopkokobow.log.dir=target/test-logs",
        "kopkokobow.device-config-file=target/test-telemetry/device.properties"
})
class TelemetryObservationTest {

    @Autowired
    private Tracer tracer;

    @Autowired
    private ReportingQueryService reportingService;

    @Autowired
    private TelemetryBundleService telemetryBundleService;

    @Test
    void sanitizerRedactsSecretsAndTruncatesLongStrings() {
        String raw = "jdbc:postgresql://host:26257/kopds?user=kenny&password=superSecret123&token=abcXYZ Authorization: Bearer eyJhbGciOiJIUzI1NiJ9";
        String clean = TelemetrySanitizer.sanitize(raw);
        assertFalse(clean.contains("superSecret123"), "Password harus disembunyikan!");
        assertFalse(clean.contains("abcXYZ"), "Token harus disembunyikan!");
        assertFalse(clean.contains("eyJhbGciOiJIUzI1NiJ9"), "Bearer token harus disembunyikan!");
        assertTrue(clean.contains("password=****"));
        assertTrue(clean.contains("Bearer ****"));

        String huge = "x".repeat(5000);
        String truncated = TelemetrySanitizer.sanitize(huge, 100);
        assertTrue(truncated.length() < 130);
        assertTrue(truncated.endsWith("...(truncated)"));
    }

    @Test
    void deviceIdentityPersistsUuidAndEditableLabel(@TempDir Path tempDir) {
        Path cfg = tempDir.resolve("device.properties");
        DeviceIdentityStore store = new DeviceIdentityStore(cfg, "1.2.3", "2026-12-28T00:00:00Z");

        var first = store.loadOrCreate();
        assertNotNull(first.deviceId());
        assertFalse(first.deviceId().isBlank());
        assertEquals("1.2.3", first.appVersion());

        var renamed = store.updateLabel("Laptop Bendahara Sumbawa");
        assertEquals(first.deviceId(), renamed.deviceId(), "UUID harus tetap sama saat label diubah");
        assertEquals("Laptop Bendahara Sumbawa", renamed.deviceLabel());
        assertEquals("laptop-bendahara-sumbawa", renamed.safeSlug());

        var reloaded = store.loadOrCreate();
        assertEquals("Laptop Bendahara Sumbawa", reloaded.deviceLabel());
    }

    @Test
    void userActionSpanCapturesServiceChildSqlChildAndDomainContext() throws IOException {
        String traceId;
        Span parent = tracer.spanBuilder("ui.click [laporan] Export Tabelaris").startSpan();
        try (Scope ignored = parent.makeCurrent()) {
            parent.setAttribute("ui.event", "click");
            parent.setAttribute("ui.route", "/laporan");
            parent.setAttribute("ui.label", "Export Tabelaris");
            parent.setAttribute("enduser.id", "bendahara");
            TelemetryContext.tagMember(1, "I GEDE SUWECA");
            TelemetryContext.tagReport("tabelaris_kas_masuk", 2026, 1, LocalDate.of(2026, 1, 31));

            // Calls real service -> pure Spring AOP Observation span + datasource-micrometer JDBC span
            reportingService.getTabelarisKasMasuk(2026, 1);

            traceId = parent.getSpanContext().getTraceId();
        } finally {
            parent.end();
        }

        telemetryBundleService.forceFlushAll();
        Path tracesFile = telemetryBundleService.telemetryDir().resolve("otel-traces.jsonl");
        assertTrue(Files.exists(tracesFile), "File otel-traces.jsonl harus terbentuk di " + tracesFile);

        String content = Files.readString(tracesFile, StandardCharsets.UTF_8);
        assertTrue(content.contains(traceId), "traceId harus tercatat di otel-traces.jsonl");
        assertTrue(content.contains("ui.click [laporan] Export Tabelaris"), "Parent span klik tombol harus tercatat");
        assertTrue(content.contains("kopds.ReportingQueryService.getTabelarisKasMasuk"), "Child span service harus tercatat");
        assertTrue(content.contains("I GEDE SUWECA"), "Nama anggota harus tercatat di span");
        assertTrue(content.contains("kopds.report.date"), "Tanggal laporan harus tercatat di span");
        assertTrue(content.contains("2026-01-31"), "Nilai tanggal laporan harus tercatat di span");
        assertTrue(content.contains("kopds.fiscal_year"), "Tahun buku harus tercatat di span");
        assertTrue(content.contains("service.instance.id"), "Identitas perangkat harus tercatat di Resource OTel");
        assertTrue(content.contains("db.system") || content.contains("SELECT"), "Child span SQL JDBC harus tercatat");
    }

    @Test
    void diagnosticBundleZipContainsSystemInfoAndTelemetryFiles() throws IOException {
        String traceId = telemetryBundleService.emitTestTrace("test-admin");
        assertFalse(traceId.isBlank());

        byte[] zipBytes = telemetryBundleService.buildTelemetryBundleZip("test-admin");
        assertTrue(zipBytes.length > 0);

        Map<String, String> entries = new HashMap<>();
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(zipBytes))) {
            ZipEntry e;
            while ((e = zis.getNextEntry()) != null) {
                entries.put(e.getName(), new String(zis.readAllBytes(), StandardCharsets.UTF_8));
            }
        }

        assertTrue(entries.containsKey("system-info.txt"), "ZIP harus berisi system-info.txt");
        String sysInfo = entries.get("system-info.txt");
        assertTrue(sysInfo.contains("Device ID"));
        assertTrue(sysInfo.contains("Label Laptop"));
        assertFalse(sysInfo.contains("yegpvWkn"), "Tidak boleh mengandung password mentah!");

        assertTrue(entries.containsKey("telemetry/otel-traces.jsonl"), "ZIP harus berisi telemetry/otel-traces.jsonl");
        assertTrue(entries.get("telemetry/otel-traces.jsonl").contains(traceId),
                "otel-traces.jsonl di dalam ZIP harus berisi trace uji terbaru");
    }
}
