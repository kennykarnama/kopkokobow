package id.kopds.kopkokobow.settings.application;

import id.kopds.kopkokobow.accounting.application.AuditLogService;
import id.kopds.kopkokobow.settings.domain.UserRole;
import id.kopds.kopkokobow.settings.infrastructure.ActiveOnAnotherDeviceException;
import id.kopds.kopkokobow.shared.domain.DomainException;
import id.kopds.kopkokobow.telemetry.infrastructure.DeviceIdentityStore;
import id.kopds.kopkokobow.telemetry.infrastructure.DeviceIdentityStore.DeviceIdentity;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Coordinates single-device sign-on across multiple desktop PCs sharing the same database.
 */
@Service
public class SingleDeviceSessionService {

    public static final String SESSION_TOKEN_ATTR = "KOPDS_ACTIVE_SESSION_TOKEN";
    private static final long CACHE_TTL_MS = 10_000L;
    private static final long HEARTBEAT_INTERVAL_SEC = 30L;

    private static final Logger log = LoggerFactory.getLogger(SingleDeviceSessionService.class);
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final JdbcClient jdbc;
    private final DeviceIdentityStore deviceIdentityStore;
    private final AuditLogService auditLogService;
    private final boolean singleDeviceEnabled;
    private final long staleSeconds;

    private final ConcurrentHashMap<String, CachedCheck> checkCache = new ConcurrentHashMap<>();

    public SingleDeviceSessionService(
            JdbcClient jdbc,
            DeviceIdentityStore deviceIdentityStore,
            AuditLogService auditLogService,
            @Value("${kopkokobow.session.single-device-enabled:true}") boolean singleDeviceEnabled,
            @Value("${kopkokobow.session.stale-seconds:120}") long staleSeconds
    ) {
        this.jdbc = jdbc;
        this.deviceIdentityStore = deviceIdentityStore;
        this.auditLogService = auditLogService;
        this.singleDeviceEnabled = singleDeviceEnabled;
        this.staleSeconds = Math.max(15L, staleSeconds);
    }

    public boolean isEnabled() {
        return singleDeviceEnabled;
    }

    public long staleSeconds() {
        return staleSeconds;
    }

    public void checkCanLogin(String username) {
        if (!singleDeviceEnabled || username == null || username.isBlank()) {
            return;
        }
        DeviceIdentity current = deviceIdentityStore.loadOrCreate();
        Optional<ActiveSessionInfo> existingOpt = findByUsername(username);
        if (existingOpt.isEmpty()) {
            return;
        }
        ActiveSessionInfo existing = existingOpt.get();
        if (existing.deviceId().equals(current.deviceId())) {
            return;
        }
        Instant cutoff = Instant.now().minusSeconds(staleSeconds);
        if (existing.lastSeenAt().isAfter(cutoff)) {
            auditLogService.record(
                    username,
                    "LOGIN_BLOCKED_ACTIVE_DEVICE",
                    "SESSION",
                    existing.deviceId(),
                    "Ditolak: akun masih aktif di perangkat " + existing.deviceLabel()
            );
            throw new ActiveOnAnotherDeviceException(existing.deviceLabel());
        }
    }

    @Transactional
    public String registerLogin(String username) {
        String key = normalize(username);
        DeviceIdentity current = deviceIdentityStore.loadOrCreate();
        Instant now = Instant.now();

        Optional<ActiveSessionInfo> existingOpt = findByUsername(username);
        if (existingOpt.isPresent() && !existingOpt.get().deviceId().equals(current.deviceId())) {
            ActiveSessionInfo prev = existingOpt.get();
            auditLogService.record(
                    username,
                    "SESSION_REPLACED",
                    "SESSION",
                    prev.deviceId(),
                    "Sesi lama pada perangkat " + prev.deviceLabel() + " digantikan oleh " + current.deviceLabel()
            );
        }

        String token = generateToken();
        jdbc.sql("DELETE FROM user_active_sessions WHERE LOWER(username) = :u")
                .param("u", key)
                .update();
        jdbc.sql("""
                INSERT INTO user_active_sessions (username, session_token, device_id, device_label, logged_in_at, last_seen_at)
                VALUES (:u, :tok, :did, :dlabel, :loggedIn, :lastSeen)
                """)
                .param("u", key)
                .param("tok", token)
                .param("did", current.deviceId())
                .param("dlabel", current.deviceLabel())
                .param("loggedIn", now.toString())
                .param("lastSeen", now.toString())
                .update();

        checkCache.put(key, new CachedCheck(token, true, System.currentTimeMillis()));
        auditLogService.record(
                username,
                "LOGIN_SUCCESS",
                "SESSION",
                current.deviceId(),
                "Masuk dari perangkat " + current.deviceLabel()
        );
        return token;
    }

    public boolean verifyAndTouch(String username, String sessionToken, boolean forceDbCheck) {
        if (!singleDeviceEnabled) {
            return true;
        }
        if (username == null || username.isBlank() || sessionToken == null || sessionToken.isBlank()) {
            return false;
        }
        String key = normalize(username);
        long nowMs = System.currentTimeMillis();
        if (!forceDbCheck) {
            CachedCheck cached = checkCache.get(key);
            if (cached != null && cached.token.equals(sessionToken) && (nowMs - cached.checkedAtMs) < CACHE_TTL_MS) {
                return cached.valid;
            }
        }

        Optional<ActiveSessionInfo> opt = findByUsername(username);
        if (opt.isEmpty() || !sessionToken.equals(opt.get().sessionToken())) {
            checkCache.remove(key);
            return false;
        }

        ActiveSessionInfo row = opt.get();
        Instant now = Instant.now();
        if (row.lastSeenAt().isBefore(now.minusSeconds(HEARTBEAT_INTERVAL_SEC))) {
            jdbc.sql("UPDATE user_active_sessions SET last_seen_at = :now WHERE LOWER(username) = :u AND session_token = :tok")
                    .param("now", now.toString())
                    .param("u", key)
                    .param("tok", sessionToken)
                    .update();
        }
        checkCache.put(key, new CachedCheck(sessionToken, true, nowMs));
        return true;
    }

    @Transactional
    public void clearSessionIfMatching(String username, String sessionToken) {
        if (username == null || username.isBlank()) {
            return;
        }
        String key = normalize(username);
        int deleted;
        if (sessionToken == null || sessionToken.isBlank()) {
            deleted = 0;
        } else {
            deleted = jdbc.sql("DELETE FROM user_active_sessions WHERE LOWER(username) = :u AND session_token = :tok")
                    .param("u", key)
                    .param("tok", sessionToken)
                    .update();
        }
        if (deleted > 0) {
            checkCache.remove(key);
            DeviceIdentity current = deviceIdentityStore.loadOrCreate();
            auditLogService.record(
                    username,
                    "LOGOUT",
                    "SESSION",
                    current.deviceId(),
                    "Keluar dari perangkat " + current.deviceLabel()
            );
        }
    }

    /**
     * Strictly KETUA-only force logout to release a stuck or active session on another PC.
     */
    @Transactional
    public void forceLogout(String targetUsername, UserRole actorRole, String actorUsername) {
        if (actorRole != UserRole.KETUA) {
            throw new DomainException("Hanya Ketua yang berwenang memutus sesi perangkat lain.");
        }
        if (targetUsername == null || targetUsername.isBlank()) {
            throw new DomainException("Username target tidak boleh kosong.");
        }
        String key = normalize(targetUsername);
        Optional<ActiveSessionInfo> existing = findByUsername(targetUsername);
        jdbc.sql("DELETE FROM user_active_sessions WHERE LOWER(username) = :u")
                .param("u", key)
                .update();
        checkCache.remove(key);
        String detail = existing.map(s -> "Memutus sesi " + targetUsername + " pada perangkat " + s.deviceLabel())
                .orElse("Memutus sesi " + targetUsername);
        auditLogService.record(actorUsername, "SESSION_FORCE_LOGOUT", "SESSION", key, detail);
    }

    public Map<String, ActiveSessionInfo> listActiveSessions() {
        List<ActiveSessionInfo> rows = jdbc.sql("""
                SELECT username, session_token, device_id, device_label, logged_in_at, last_seen_at
                FROM user_active_sessions
                ORDER BY username ASC
                """)
                .query(this::mapRow)
                .list();
        Map<String, ActiveSessionInfo> out = new LinkedHashMap<>();
        for (ActiveSessionInfo row : rows) {
            out.put(normalize(row.username()), row);
        }
        return out;
    }

    public boolean isFresh(ActiveSessionInfo info) {
        return info != null && info.lastSeenAt().isAfter(Instant.now().minusSeconds(staleSeconds));
    }

    public Optional<ActiveSessionInfo> findByUsername(String username) {
        if (username == null || username.isBlank()) return Optional.empty();
        return jdbc.sql("""
                SELECT username, session_token, device_id, device_label, logged_in_at, last_seen_at
                FROM user_active_sessions
                WHERE LOWER(username) = :u
                """)
                .param("u", normalize(username))
                .query(this::mapRow)
                .optional();
    }

    @PreDestroy
    public void clearCurrentDeviceSessionsOnShutdown() {
        if (!singleDeviceEnabled) {
            return;
        }
        try {
            String deviceId = deviceIdentityStore.loadOrCreate().deviceId();
            int removed = jdbc.sql("DELETE FROM user_active_sessions WHERE device_id = :did")
                    .param("did", deviceId)
                    .update();
            if (removed > 0) {
                log.info("Membersihkan {} sesi aktif perangkat {} saat aplikasi ditutup.", removed, deviceId);
            }
            checkCache.clear();
        } catch (Exception ex) {
            log.debug("Tidak dapat membersihkan sesi perangkat saat shutdown: {}", ex.getMessage());
        }
    }

    private ActiveSessionInfo mapRow(java.sql.ResultSet rs, int rowNum) throws java.sql.SQLException {
        return new ActiveSessionInfo(
                rs.getString("username"),
                rs.getString("session_token"),
                rs.getString("device_id"),
                rs.getString("device_label"),
                parseInstant(rs.getString("logged_in_at")),
                parseInstant(rs.getString("last_seen_at"))
        );
    }

    private static Instant parseInstant(String raw) {
        if (raw == null || raw.isBlank()) return Instant.EPOCH;
        try {
            return Instant.parse(raw.trim());
        } catch (Exception ignored) {
            return Instant.EPOCH;
        }
    }

    private static String normalize(String username) {
        return username == null ? "" : username.trim().toLowerCase(Locale.ROOT);
    }

    private static String generateToken() {
        byte[] buf = new byte[32];
        SECURE_RANDOM.nextBytes(buf);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(buf);
    }

    public record ActiveSessionInfo(
            String username,
            String sessionToken,
            String deviceId,
            String deviceLabel,
            Instant loggedInAt,
            Instant lastSeenAt
    ) {}

    private record CachedCheck(String token, boolean valid, long checkedAtMs) {}
}
