package id.kopds.kopkokobow.settings.application;

import id.kopds.kopkokobow.accounting.application.AuditLogService;
import id.kopds.kopkokobow.settings.domain.LicenseState;
import id.kopds.kopkokobow.settings.domain.LicenseState.LicenseStatus;
import id.kopds.kopkokobow.settings.domain.LicenseState.RegisteredDevice;
import id.kopds.kopkokobow.settings.domain.UserRole;
import id.kopds.kopkokobow.shared.domain.DomainException;
import id.kopds.kopkokobow.telemetry.infrastructure.DeviceIdentityStore;
import id.kopds.kopkokobow.telemetry.infrastructure.DeviceIdentityStore.DeviceIdentity;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Verifies Ed25519-signed license documents hosted on GCS with remote org/device revocation,
 * DB-server-clock expiry checks, offline grace fail-closed enforcement, and device seat caps.
 */
@Service
public class LicenseService {

    private static final Logger log = LoggerFactory.getLogger(LicenseService.class);
    private static final String KEY_LICENSE = "license.key";
    private static final String KEY_CACHED_PAYLOAD = "license.cached_payload";
    private static final String KEY_LAST_VERIFIED = "license.last_verified_at";
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final JdbcClient jdbc;
    private final DeviceIdentityStore deviceIdentityStore;
    private final AuditLogService auditLogService;
    private final boolean enabled;
    private final String baseUrl;
    private final String publicKeyBase64;
    private final HttpClient httpClient;

    private final AtomicReference<LicenseState> cachedState = new AtomicReference<>(
            new LicenseState(LicenseStatus.VALID, "DEV", "Development", LocalDate.of(2099, 12, 31),
                    99, 1, 24, "", Instant.now(), false)
    );

    @Autowired
    public LicenseService(
            JdbcClient jdbc,
            DeviceIdentityStore deviceIdentityStore,
            AuditLogService auditLogService,
            @Value("${kopkokobow.license.enabled:true}") boolean enabled,
            @Value("${kopkokobow.license.base-url:}") String baseUrl,
            @Value("${kopkokobow.license.public-key:}") String publicKeyBase64
    ) {
        this.jdbc = jdbc;
        this.deviceIdentityStore = deviceIdentityStore;
        this.auditLogService = auditLogService;
        this.enabled = enabled;
        this.baseUrl = baseUrl == null ? "" : baseUrl.trim().replaceAll("/+$", "");
        this.publicKeyBase64 = publicKeyBase64 == null ? "" : publicKeyBase64.trim();
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    @PostConstruct
    public void init() {
        try {
            refreshNow();
        } catch (Exception ex) {
            log.warn("Pemeriksaan awal lisensi mengalami kendala: {}", ex.getMessage());
        }
    }

    @Scheduled(fixedDelayString = "#{${kopkokobow.license.refresh-minutes:15} * 60 * 1000}")
    public void scheduledRefresh() {
        if (!enabled) {
            return;
        }
        try {
            refreshNow();
        } catch (Exception ex) {
            log.warn("Penyegaran berkala lisensi gagal: {}", ex.getMessage());
        }
    }

    public boolean isEnforced() {
        return enabled;
    }

    public LicenseState currentState() {
        return cachedState.get();
    }

    public DeviceIdentity currentDevice() {
        return deviceIdentityStore.loadOrCreate();
    }

    public String currentLicenseKey() {
        return readSetting(KEY_LICENSE).orElse("");
    }

    public LicenseState refreshNow() {
        if (!enabled) {
            LicenseState devState = new LicenseState(
                    LicenseStatus.VALID, "DEV", "Mode Pengembangan",
                    LocalDate.of(2099, 12, 31), 99, 1, 24, "", Instant.now(), false
            );
            cachedState.set(devState);
            return devState;
        }

        String licenseKey = readSetting(KEY_LICENSE).map(String::trim).orElse("");
        if (licenseKey.isEmpty()) {
            LicenseState missing = new LicenseState(
                    LicenseStatus.MISSING_KEY, "-", "-", null, 0, countActiveDevices(), 0,
                    "Kunci lisensi belum diaktifkan. Masukkan kunci lisensi dari pengelola aplikasi.",
                    null, false
            );
            cachedState.set(missing);
            return missing;
        }

        Instant now = dbNow();
        String keyHash = sha256Hex(licenseKey);
        FetchResult fetch = fetchRemote(keyHash);

        if (fetch.statusCode == 200 && fetch.body != null && !fetch.body.isBlank()) {
            SignedLicensePayload payload = parseAndVerify(fetch.body);
            if (payload == null) {
                LicenseState invalid = new LicenseState(
                        LicenseStatus.INVALID_SIGNATURE, "-", "-", null, 0, countActiveDevices(), 0,
                        "Tanda tangan digital lisensi tidak valid atau file lisensi telah dimodifikasi.",
                        now, false
                );
                cachedState.set(invalid);
                return invalid;
            }
            saveSetting(KEY_CACHED_PAYLOAD, fetch.body, "Cache payload lisensi terverifikasi");
            saveSetting(KEY_LAST_VERIFIED, now.toString(), "Waktu verifikasi online lisensi terakhir");
            LicenseState evaluated = evaluatePayload(payload, now, false);
            cachedState.set(evaluated);
            return evaluated;
        }

        // Remote unreachable or 404 — fallback only within valid signed offline grace period
        String cachedRaw = readSetting(KEY_CACHED_PAYLOAD).orElse("");
        Instant lastVerified = readSetting(KEY_LAST_VERIFIED).map(LicenseService::parseInstantSafe).orElse(null);
        if (!cachedRaw.isEmpty() && lastVerified != null) {
            SignedLicensePayload cachedPayload = parseAndVerify(cachedRaw);
            if (cachedPayload != null && cachedPayload.offlineGraceHours > 0) {
                Duration elapsed = Duration.between(lastVerified, now);
                if (!elapsed.isNegative() && elapsed.compareTo(Duration.ofHours(cachedPayload.offlineGraceHours)) <= 0) {
                    LicenseState graced = evaluatePayload(cachedPayload, lastVerified, true);
                    cachedState.set(graced);
                    return graced;
                }
            }
        }

        String msg = fetch.statusCode == 404
                ? "Kunci lisensi tidak ditemukan di server lisensi."
                : "Tidak dapat menghubungi server lisensi dan masa tenggang offline telah habis.";
        LicenseState unreachable = new LicenseState(
                LicenseStatus.UNREACHABLE_EXPIRED, "-", "-", null, 0, countActiveDevices(), 0,
                msg, lastVerified, false
        );
        cachedState.set(unreachable);
        return unreachable;
    }

    @Transactional
    public LicenseState activateLicenseKey(String rawKey, String actor) {
        String trimmed = rawKey == null ? "" : rawKey.trim();
        if (trimmed.isEmpty()) {
            throw new DomainException("Kunci lisensi tidak boleh kosong.");
        }
        saveSetting(KEY_LICENSE, trimmed, "Kunci lisensi aktif Koperasi DHS");
        // Reset cached payload when switching keys so we verify the new key fresh
        jdbc.sql("DELETE FROM app_settings WHERE setting_key IN (:p, :v)")
                .param("p", KEY_CACHED_PAYLOAD)
                .param("v", KEY_LAST_VERIFIED)
                .update();
        LicenseState state = refreshNow();
        auditLogService.record(
                actor,
                "LICENSE_ACTIVATED",
                "LICENSE",
                state.licenseId(),
                "Aktivasi kunci lisensi -> status " + state.status().name()
        );
        return state;
    }

    public List<RegisteredDevice> listRegisteredDevices() {
        return jdbc.sql("""
                SELECT device_id, device_label, hostname, os_name, app_version, status, first_seen_at, last_seen_at
                FROM registered_devices
                ORDER BY first_seen_at ASC
                """)
                .query((rs, rowNum) -> new RegisteredDevice(
                        rs.getString("device_id"),
                        rs.getString("device_label"),
                        rs.getString("hostname"),
                        rs.getString("os_name"),
                        rs.getString("app_version"),
                        rs.getString("status"),
                        rs.getString("first_seen_at"),
                        rs.getString("last_seen_at")
                ))
                .list();
    }

    @Transactional
    public void setDeviceStatus(String deviceId, String newStatus, UserRole actorRole, String actor) {
        if (actorRole != UserRole.KETUA) {
            throw new DomainException("Hanya Ketua yang berwenang mengubah status perangkat terdaftar.");
        }
        if (!"ACTIVE".equals(newStatus) && !"REVOKED".equals(newStatus)) {
            throw new DomainException("Status perangkat tidak valid.");
        }
        jdbc.sql("UPDATE registered_devices SET status = :st WHERE device_id = :did")
                .param("st", newStatus)
                .param("did", deviceId)
                .update();
        auditLogService.record(actor, "DEVICE_STATUS_CHANGED", "LICENSE", deviceId, "Status perangkat -> " + newStatus);
        if (enabled) {
            refreshNow();
        }
    }

    private LicenseState evaluatePayload(SignedLicensePayload p, Instant verifiedAt, boolean usingOfflineGrace) {
        Instant dbNow = dbNow();
        LocalDate dbToday = LocalDate.ofInstant(dbNow, ZoneOffset.UTC);
        DeviceIdentity device = deviceIdentityStore.loadOrCreate();

        if (!"ACTIVE".equalsIgnoreCase(p.status)) {
            String msg = p.message.isBlank()
                    ? "Akses lisensi aplikasi telah dinonaktifkan oleh pengelola."
                    : p.message;
            return new LicenseState(
                    LicenseStatus.REVOKED, p.licenseId, p.organization, p.expiresAt,
                    p.maxDevices, countActiveDevices(), p.offlineGraceHours, msg, verifiedAt, usingOfflineGrace
            );
        }

        if (p.revokedDeviceIds.contains(device.deviceId())) {
            String msg = p.message.isBlank()
                    ? "Perangkat ini (" + device.deviceLabel() + ") telah dinonaktifkan dari lisensi."
                    : p.message;
            return new LicenseState(
                    LicenseStatus.DEVICE_REVOKED, p.licenseId, p.organization, p.expiresAt,
                    p.maxDevices, countActiveDevices(), p.offlineGraceHours, msg, verifiedAt, usingOfflineGrace
            );
        }

        if (dbToday.isAfter(p.expiresAt)) {
            return new LicenseState(
                    LicenseStatus.EXPIRED, p.licenseId, p.organization, p.expiresAt,
                    p.maxDevices, countActiveDevices(), p.offlineGraceHours,
                    "Masa berlaku lisensi berakhir pada " + p.expiresAt + ". Hubungi pengelola untuk perpanjangan.",
                    verifiedAt, usingOfflineGrace
            );
        }

        String dbDeviceStatus = upsertAndGetDeviceStatus(device, dbNow);
        int activeCount = countActiveDevices();
        if ("REVOKED".equalsIgnoreCase(dbDeviceStatus)) {
            return new LicenseState(
                    LicenseStatus.DEVICE_REVOKED, p.licenseId, p.organization, p.expiresAt,
                    p.maxDevices, activeCount, p.offlineGraceHours,
                    "Perangkat ini dinonaktifkan pada daftar perangkat terdaftar.",
                    verifiedAt, usingOfflineGrace
            );
        }

        if (activeCount > p.maxDevices) {
            return new LicenseState(
                    LicenseStatus.DEVICE_LIMIT_EXCEEDED, p.licenseId, p.organization, p.expiresAt,
                    p.maxDevices, activeCount, p.offlineGraceHours,
                    "Jumlah perangkat aktif (" + activeCount + ") melebihi batas lisensi (" + p.maxDevices + ").",
                    verifiedAt, usingOfflineGrace
            );
        }

        if (!dbToday.plusDays(14).isBefore(p.expiresAt)) {
            return new LicenseState(
                    LicenseStatus.EXPIRING_SOON, p.licenseId, p.organization, p.expiresAt,
                    p.maxDevices, activeCount, p.offlineGraceHours,
                    "Lisensi akan berakhir pada " + p.expiresAt + ". Segera lakukan perpanjangan.",
                    verifiedAt, usingOfflineGrace
            );
        }

        return new LicenseState(
                LicenseStatus.VALID, p.licenseId, p.organization, p.expiresAt,
                p.maxDevices, activeCount, p.offlineGraceHours, "", verifiedAt, usingOfflineGrace
        );
    }

    private String upsertAndGetDeviceStatus(DeviceIdentity d, Instant now) {
        Optional<String> existingStatus = jdbc.sql("SELECT status FROM registered_devices WHERE device_id = :did")
                .param("did", d.deviceId())
                .query(String.class)
                .optional();

        if (existingStatus.isPresent()) {
            jdbc.sql("""
                    UPDATE registered_devices
                    SET device_label = :lbl, hostname = :host, os_name = :os,
                        app_version = :ver, last_seen_at = :now
                    WHERE device_id = :did
                    """)
                    .param("lbl", d.deviceLabel())
                    .param("host", d.hostname())
                    .param("os", d.osName())
                    .param("ver", d.appVersion())
                    .param("now", now.toString())
                    .param("did", d.deviceId())
                    .update();
            return existingStatus.get();
        }

        jdbc.sql("""
                INSERT INTO registered_devices (device_id, device_label, hostname, os_name, app_version, status, first_seen_at, last_seen_at)
                VALUES (:did, :lbl, :host, :os, :ver, 'ACTIVE', :now, :now)
                """)
                .param("did", d.deviceId())
                .param("lbl", d.deviceLabel())
                .param("host", d.hostname())
                .param("os", d.osName())
                .param("ver", d.appVersion())
                .param("now", now.toString())
                .update();
        return "ACTIVE";
    }

    private int countActiveDevices() {
        try {
            Long c = jdbc.sql("SELECT COUNT(*) FROM registered_devices WHERE status = 'ACTIVE'")
                    .query(Long.class)
                    .single();
            return c == null ? 0 : c.intValue();
        } catch (Exception ex) {
            return 0;
        }
    }

    private FetchResult fetchRemote(String keyHash) {
        if (baseUrl.isEmpty()) {
            return new FetchResult(-1, null);
        }
        String url = baseUrl + "/" + keyHash + ".json";
        try {
            HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                    .header("Cache-Control", "no-cache")
                    .timeout(Duration.ofSeconds(6))
                    .GET()
                    .build();
            HttpResponse<String> res = httpClient.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            return new FetchResult(res.statusCode(), res.body());
        } catch (Exception ex) {
            log.warn("Gagal mengambil status lisensi dari {}: {}", url, ex.getMessage());
            return new FetchResult(-1, null);
        }
    }

    SignedLicensePayload parseAndVerify(String rawJson) {
        if (publicKeyBase64.isEmpty()) {
            log.warn("Public key lisensi belum dikonfigurasi.");
            return null;
        }
        try {
            JsonNode root = JSON.readTree(rawJson);
            String sigB64 = text(root, "signature");
            if (sigB64.isEmpty()) {
                return null;
            }
            String licenseId = text(root, "licenseId");
            String organization = text(root, "organization");
            String status = text(root, "status").toUpperCase();
            String expiresAtStr = text(root, "expiresAt");
            int maxDevices = root.path("maxDevices").asInt(0);
            int offlineGraceHours = root.path("offlineGraceHours").asInt(24);
            String message = text(root, "message");
            String issuedAt = text(root, "issuedAt");

            List<String> revokedIds = new ArrayList<>();
            JsonNode revokedNode = root.path("revokedDeviceIds");
            if (revokedNode.isArray()) {
                for (JsonNode n : revokedNode) {
                    String s = n.asText("").trim();
                    if (!s.isEmpty() && !revokedIds.contains(s)) {
                        revokedIds.add(s);
                    }
                }
            }
            Collections.sort(revokedIds);

            String canonical = canonicalPayload(
                    licenseId, organization, status, expiresAtStr,
                    maxDevices, revokedIds, offlineGraceHours, message, issuedAt
            );
            if (!verifyEd25519(canonical, sigB64, publicKeyBase64)) {
                return null;
            }
            return new SignedLicensePayload(
                    licenseId, organization, status, LocalDate.parse(expiresAtStr),
                    maxDevices, revokedIds, offlineGraceHours, message, issuedAt
            );
        } catch (Exception ex) {
            log.warn("Payload lisensi tidak valid: {}", ex.getMessage());
            return null;
        }
    }

    static String canonicalPayload(
            String licenseId,
            String organization,
            String status,
            String expiresAt,
            int maxDevices,
            List<String> sortedRevokedIds,
            int offlineGraceHours,
            String message,
            String issuedAt
    ) {
        ObjectNode node = JSON.createObjectNode();
        node.put("licenseId", licenseId);
        node.put("organization", organization);
        node.put("status", status);
        node.put("expiresAt", expiresAt);
        node.put("maxDevices", maxDevices);
        ArrayNode arr = node.putArray("revokedDeviceIds");
        for (String id : sortedRevokedIds) {
            arr.add(id);
        }
        node.put("offlineGraceHours", offlineGraceHours);
        node.put("message", message);
        node.put("issuedAt", issuedAt);
        return JSON.writeValueAsString(node);
    }

    static boolean verifyEd25519(String canonicalJson, String signatureBase64, String publicKeyBase64Spki) {
        try {
            byte[] pubDer = Base64.getDecoder().decode(publicKeyBase64Spki.trim());
            PublicKey pubKey = KeyFactory.getInstance("Ed25519").generatePublic(new X509EncodedKeySpec(pubDer));
            Signature sig = Signature.getInstance("Ed25519");
            sig.initVerify(pubKey);
            sig.update(canonicalJson.getBytes(StandardCharsets.UTF_8));
            return sig.verify(Base64.getDecoder().decode(signatureBase64.trim()));
        } catch (Exception ex) {
            return false;
        }
    }

    public static String sha256Hex(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] hash = md.digest(input.trim().getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (Exception ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }

    private Instant dbNow() {
        try {
            Timestamp ts = jdbc.sql("SELECT CURRENT_TIMESTAMP").query(Timestamp.class).single();
            if (ts != null) {
                return ts.toInstant();
            }
        } catch (Exception ignored) {
            // Fallback to local clock if SQL query fails
        }
        return Instant.now();
    }

    private Optional<String> readSetting(String key) {
        try {
            return jdbc.sql("SELECT setting_value FROM app_settings WHERE setting_key = :k")
                    .param("k", key)
                    .query(String.class)
                    .optional();
        } catch (Exception ex) {
            return Optional.empty();
        }
    }

    private void saveSetting(String key, String value, String description) {
        String now = Instant.now().toString();
        int updated = jdbc.sql("""
                UPDATE app_settings
                SET setting_value = :v, updated_at = :now
                WHERE setting_key = :k
                """)
                .param("k", key)
                .param("v", value)
                .param("now", now)
                .update();
        if (updated == 0) {
            jdbc.sql("""
                    INSERT INTO app_settings (setting_key, setting_value, category, description, updated_at)
                    VALUES (:k, :v, 'LICENSE', :d, :now)
                    """)
                    .param("k", key)
                    .param("v", value)
                    .param("d", description)
                    .param("now", now)
                    .update();
        }
    }

    private static String text(JsonNode node, String field) {
        JsonNode child = node.path(field);
        return child.isMissingNode() || child.isNull() ? "" : child.asText("");
    }

    private static Instant parseInstantSafe(String raw) {
        try {
            return Instant.parse(raw.trim());
        } catch (Exception ignored) {
            return null;
        }
    }

    private record FetchResult(int statusCode, String body) {}

    record SignedLicensePayload(
            String licenseId,
            String organization,
            String status,
            LocalDate expiresAt,
            int maxDevices,
            List<String> revokedDeviceIds,
            int offlineGraceHours,
            String message,
            String issuedAt
    ) {}
}
