package id.kopds.kopkokobow;

import com.sun.net.httpserver.HttpServer;
import id.kopds.kopkokobow.accounting.application.AuditLogService;
import id.kopds.kopkokobow.settings.application.LicenseService;
import id.kopds.kopkokobow.settings.domain.LicenseState;
import id.kopds.kopkokobow.settings.domain.LicenseState.LicenseStatus;
import id.kopds.kopkokobow.telemetry.infrastructure.DeviceIdentityStore;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.Signature;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Base64;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
class LicenseServiceTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String TEST_KEY = "KOPDS-TEST-0001-0002-0003";

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private AuditLogService auditLogService;

    @TempDir
    Path tempDir;

    private HttpServer server;
    private KeyPair keyPair;
    private String pubB64;
    private String baseUrl;
    private final AtomicInteger responseCode = new AtomicInteger(200);
    private final AtomicReference<String> responseBody = new AtomicReference<>("");
    private LicenseService licenseService;

    @BeforeEach
    void setUp() throws Exception {
        KeyPairGenerator kpg = KeyPairGenerator.getInstance("Ed25519");
        keyPair = kpg.generateKeyPair();
        pubB64 = Base64.getEncoder().encodeToString(keyPair.getPublic().getEncoded());

        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        String expectedPath = "/" + LicenseService.sha256Hex(TEST_KEY) + ".json";
        server.createContext(expectedPath, exchange -> {
            byte[] bytes = responseBody.get().getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(responseCode.get(), bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
        baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();

        jdbc.sql("DELETE FROM registered_devices").update();
        jdbc.sql("DELETE FROM app_settings WHERE setting_key IN ('license.key','license.cached_payload','license.last_verified_at')").update();
        jdbc.sql("""
                INSERT INTO app_settings (setting_key, setting_value, category, description, updated_at)
                VALUES ('license.key', :k, 'LICENSE', 'test', '2026-12-31T00:00:00')
                """).param("k", TEST_KEY).update();

        Path devFile = tempDir.resolve("device.properties");
        Files.writeString(devFile, "device.id=dev-lic-1\ndevice.label=PC-DHS-1\n");
        DeviceIdentityStore devStore = new DeviceIdentityStore(devFile, "1.9.0", "test");

        licenseService = new LicenseService(jdbc, devStore, auditLogService, true, baseUrl, pubB64);
    }

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void validRevokedTamperedExpiredDeviceLimitAndOfflineGraceWorkProperly() throws Exception {
        // 1. Valid signed license
        responseCode.set(200);
        responseBody.set(signJson("ACTIVE", LocalDate.now().plusYears(1).toString(), 2, List.of(), 24, "", keyPair.getPrivate()));
        LicenseState valid = licenseService.refreshNow();
        assertEquals(LicenseStatus.VALID, valid.status());
        assertTrue(valid.isAllowed());
        assertEquals(1, valid.activeDevices());

        // 2. Tampered signature / payload rejected
        responseBody.set(responseBody.get().replace("\"ACTIVE\"", "\"REVOKED\""));
        LicenseState tampered = licenseService.refreshNow();
        assertEquals(LicenseStatus.INVALID_SIGNATURE, tampered.status());
        assertFalse(tampered.isAllowed());

        // 3. Legitimately revoked remotely with custom message
        responseBody.set(signJson("REVOKED", LocalDate.now().plusYears(1).toString(), 2, List.of(), 24,
                "Lisensi ditangguhkan sementara.", keyPair.getPrivate()));
        LicenseState revoked = licenseService.refreshNow();
        assertEquals(LicenseStatus.REVOKED, revoked.status());
        assertFalse(revoked.isAllowed());
        assertEquals("Lisensi ditangguhkan sementara.", revoked.message());

        // 4. Per-device revocation
        responseBody.set(signJson("ACTIVE", LocalDate.now().plusYears(1).toString(), 2, List.of("dev-lic-1"), 24,
                "Laptop hilang", keyPair.getPrivate()));
        LicenseState devRevoked = licenseService.refreshNow();
        assertEquals(LicenseStatus.DEVICE_REVOKED, devRevoked.status());
        assertFalse(devRevoked.isAllowed());

        // 5. Expired license against DB clock
        responseBody.set(signJson("ACTIVE", LocalDate.now().minusDays(2).toString(), 2, List.of(), 24, "", keyPair.getPrivate()));
        LicenseState expired = licenseService.refreshNow();
        assertEquals(LicenseStatus.EXPIRED, expired.status());
        assertFalse(expired.isAllowed());

        // 6. Device seat cap exceeded (maxDevices=1, already 2 ACTIVE devices)
        jdbc.sql("""
                INSERT INTO registered_devices (device_id, device_label, hostname, os_name, app_version, status, first_seen_at, last_seen_at)
                VALUES ('dev-other-2', 'PC-Other', 'host2', 'Windows', '1.9.0', 'ACTIVE', '2026-12-31T00:00:00Z', '2026-12-31T00:00:00Z')
                """).update();
        responseBody.set(signJson("ACTIVE", LocalDate.now().plusYears(1).toString(), 1, List.of(), 24, "", keyPair.getPrivate()));
        LicenseState overLimit = licenseService.refreshNow();
        assertEquals(LicenseStatus.DEVICE_LIMIT_EXCEEDED, overLimit.status());
        assertFalse(overLimit.isAllowed());

        // 7. Offline grace allowed while fresh, then fails closed when expired
        jdbc.sql("DELETE FROM registered_devices WHERE device_id = 'dev-other-2'").update();
        responseBody.set(signJson("ACTIVE", LocalDate.now().plusYears(1).toString(), 2, List.of(), 24, "", keyPair.getPrivate()));
        assertTrue(licenseService.refreshNow().isAllowed());

        responseCode.set(503);
        LicenseState graced = licenseService.refreshNow();
        assertTrue(graced.isAllowed());
        assertTrue(graced.usingOfflineGrace());

        jdbc.sql("UPDATE app_settings SET setting_value = :old WHERE setting_key = 'license.last_verified_at'")
                .param("old", Instant.now().minusSeconds(30 * 3600L).toString())
                .update();
        LicenseState failedClosed = licenseService.refreshNow();
        assertEquals(LicenseStatus.UNREACHABLE_EXPIRED, failedClosed.status());
        assertFalse(failedClosed.isAllowed());
    }

    private static String signJson(
            String status,
            String expiresAt,
            int maxDevices,
            List<String> revokedIds,
            int offlineGraceHours,
            String message,
            PrivateKey privateKey
    ) throws Exception {
        List<String> sorted = new java.util.ArrayList<>(revokedIds);
        Collections.sort(sorted);
        String issuedAt = Instant.now().toString();

        ObjectNode canonicalNode = JSON.createObjectNode();
        canonicalNode.put("licenseId", "LIC-TEST-001");
        canonicalNode.put("organization", "Koperasi Test");
        canonicalNode.put("status", status);
        canonicalNode.put("expiresAt", expiresAt);
        canonicalNode.put("maxDevices", maxDevices);
        ArrayNode arr = canonicalNode.putArray("revokedDeviceIds");
        sorted.forEach(arr::add);
        canonicalNode.put("offlineGraceHours", offlineGraceHours);
        canonicalNode.put("message", message);
        canonicalNode.put("issuedAt", issuedAt);
        String canonical = JSON.writeValueAsString(canonicalNode);

        Signature sig = Signature.getInstance("Ed25519");
        sig.initSign(privateKey);
        sig.update(canonical.getBytes(StandardCharsets.UTF_8));
        String sigB64 = Base64.getEncoder().encodeToString(sig.sign());

        ObjectNode full = canonicalNode.deepCopy();
        full.put("signature", sigB64);
        return JSON.writeValueAsString(full);
    }
}
