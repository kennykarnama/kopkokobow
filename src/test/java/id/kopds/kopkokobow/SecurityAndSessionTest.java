package id.kopds.kopkokobow;

import id.kopds.kopkokobow.accounting.application.AuditLogService;
import id.kopds.kopkokobow.settings.application.SingleDeviceSessionService;
import id.kopds.kopkokobow.settings.domain.UserRole;
import id.kopds.kopkokobow.settings.infrastructure.ActiveOnAnotherDeviceException;
import id.kopds.kopkokobow.settings.infrastructure.LoginAttemptGuard;
import id.kopds.kopkokobow.shared.domain.DomainException;
import id.kopds.kopkokobow.telemetry.infrastructure.DeviceIdentityStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
class SecurityAndSessionTest {

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private AuditLogService auditLogService;

    @TempDir
    Path tempDir;

    private SingleDeviceSessionService svcDeviceA;
    private SingleDeviceSessionService svcDeviceB;

    @BeforeEach
    void setUp() throws Exception {
        jdbc.sql("DELETE FROM user_active_sessions").update();
        jdbc.sql("DELETE FROM audit_logs WHERE entity_type = 'SESSION'").update();

        Path devAFile = tempDir.resolve("device-a.properties");
        Files.writeString(devAFile, "device.id=dev-a-uuid\ndevice.label=PC-Kasir-A\n");
        Path devBFile = tempDir.resolve("device-b.properties");
        Files.writeString(devBFile, "device.id=dev-b-uuid\ndevice.label=PC-Kasir-B\n");

        DeviceIdentityStore storeA = new DeviceIdentityStore(devAFile, "1.9.0", "test");
        DeviceIdentityStore storeB = new DeviceIdentityStore(devBFile, "1.9.0", "test");

        svcDeviceA = new SingleDeviceSessionService(jdbc, storeA, auditLogService, true, 120);
        svcDeviceB = new SingleDeviceSessionService(jdbc, storeB, auditLogService, true, 120);
    }

    @Test
    void loginAttemptGuardLocksAfterFiveFailuresAndResetsOnSuccess() {
        LoginAttemptGuard guard = new LoginAttemptGuard(5, Duration.ofMinutes(5));
        for (int i = 1; i <= 4; i++) {
            assertEquals(i, guard.recordFailure("bendahara"));
            assertFalse(guard.isLocked("bendahara"));
        }
        assertEquals(5, guard.recordFailure("bendahara"));
        assertTrue(guard.isLocked("BENDAHARA"));
        assertTrue(guard.remainingLockSeconds("bendahara") > 0);

        guard.recordSuccess("bendahara");
        assertFalse(guard.isLocked("bendahara"));
        assertEquals(1, guard.recordFailure("bendahara"));
    }

    @Test
    void singleDeviceBlocksSecondPcAllowsTakeoverAfterStaleAndRestrictsForceLogoutToKetua() {
        // 1. Device A signs in
        String tokenA = svcDeviceA.registerLogin("bendahara");
        assertNotNull(tokenA);
        assertTrue(svcDeviceA.verifyAndTouch("bendahara", tokenA, true));

        // 2. Device B is blocked while Device A session is fresh
        ActiveOnAnotherDeviceException blocked = assertThrows(
                ActiveOnAnotherDeviceException.class,
                () -> svcDeviceB.checkCanLogin("bendahara")
        );
        assertEquals("PC-Kasir-A", blocked.getActiveDeviceLabel());

        // 3. Same device (Device A) can re-login without being blocked
        assertDoesNotThrow(() -> svcDeviceA.checkCanLogin("bendahara"));

        // 4. Logout isolation: stale/wrong token cannot clear Device A's session
        svcDeviceB.clearSessionIfMatching("bendahara", "wrong-token");
        assertTrue(svcDeviceA.verifyAndTouch("bendahara", tokenA, true));

        // 5. Force logout is strictly KETUA-only (BENDAHARA and others MUST fail)
        assertThrows(DomainException.class, () -> svcDeviceB.forceLogout("bendahara", UserRole.BENDAHARA, "bendahara"));
        assertThrows(DomainException.class, () -> svcDeviceB.forceLogout("bendahara", UserRole.KASIR, "kasir"));
        assertThrows(DomainException.class, () -> svcDeviceB.forceLogout("bendahara", UserRole.SEKRETARIS, "sekretaris"));
        assertThrows(DomainException.class, () -> svcDeviceB.forceLogout("bendahara", UserRole.PENGAWAS, "pengawas"));
        assertTrue(svcDeviceA.verifyAndTouch("bendahara", tokenA, true));

        // 6. KETUA can force-logout Device A
        svcDeviceB.forceLogout("bendahara", UserRole.KETUA, "ketua");
        assertFalse(svcDeviceA.verifyAndTouch("bendahara", tokenA, true));

        // 7. Device B can now sign in cleanly
        assertDoesNotThrow(() -> svcDeviceB.checkCanLogin("bendahara"));
        String tokenB = svcDeviceB.registerLogin("bendahara");
        assertTrue(svcDeviceB.verifyAndTouch("bendahara", tokenB, true));

        // 8. Simulate crash (heartbeat older than staleSeconds=120) -> Device A can take over
        jdbc.sql("UPDATE user_active_sessions SET last_seen_at = :old WHERE LOWER(username) = 'bendahara'")
                .param("old", Instant.now().minusSeconds(300).toString())
                .update();
        assertDoesNotThrow(() -> svcDeviceA.checkCanLogin("bendahara"));
        String tokenA2 = svcDeviceA.registerLogin("bendahara");
        assertTrue(svcDeviceA.verifyAndTouch("bendahara", tokenA2, true));
        assertFalse(svcDeviceB.verifyAndTouch("bendahara", tokenB, true));

        // 9. Verify audit trail recorded key session events
        Long blockedCount = jdbc.sql("SELECT COUNT(*) FROM audit_logs WHERE action = 'LOGIN_BLOCKED_ACTIVE_DEVICE'")
                .query(Long.class).single();
        Long forcedCount = jdbc.sql("SELECT COUNT(*) FROM audit_logs WHERE action = 'SESSION_FORCE_LOGOUT'")
                .query(Long.class).single();
        assertTrue(blockedCount >= 1);
        assertTrue(forcedCount >= 1);
    }
}
