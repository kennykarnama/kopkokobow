package id.kopds.kopkokobow;

import id.kopds.kopkokobow.settings.infrastructure.DatabaseHealthService;
import id.kopds.kopkokobow.settings.infrastructure.DatabaseHealthService.ConnectionState;
import id.kopds.kopkokobow.settings.infrastructure.DatabaseHealthService.HealthStatus;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import javax.sql.DataSource;
import java.io.PrintWriter;
import java.net.SocketTimeoutException;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
class DatabaseHealthServiceTest {

    @Autowired
    private DatabaseHealthService healthService;

    @Autowired
    private DataSource dataSource;

    @Test
    void reportsConnectedForHealthyDatabase() {
        HealthStatus status = healthService.checkHealth(true);
        assertEquals(ConnectionState.CONNECTED, status.state());
        assertTrue(status.connected());
        assertTrue(status.latencyMs() >= 0);
        assertNotNull(status.checkedAt());
        assertTrue(status.userMessage().contains("terhubung"));
        assertNull(status.technicalDetail());
    }

    @Test
    void reportsSlowStateWhenLatencyExceedsThreshold() {
        DatabaseHealthService strictService = new DatabaseHealthService(dataSource, 0L);
        HealthStatus status = strictService.checkHealth(true);
        assertEquals(ConnectionState.SLOW, status.state());
        assertTrue(status.connected());
        assertTrue(status.userMessage().contains("lambat"));
    }

    @Test
    void reportsDisconnectedWithPlainIndonesianMessageWhenDatabaseUnavailable() {
        DataSource failingDs = new DataSource() {
            @Override public Connection getConnection() throws SQLException { throw new SQLException("DB offline"); }
            @Override public Connection getConnection(String username, String password) throws SQLException { throw new SQLException("DB offline"); }
            @Override public PrintWriter getLogWriter() { return null; }
            @Override public void setLogWriter(PrintWriter out) {}
            @Override public void setLoginTimeout(int seconds) {}
            @Override public int getLoginTimeout() { return 0; }
            @Override public Logger getParentLogger() { return Logger.getGlobal(); }
            @Override public <T> T unwrap(Class<T> iface) throws SQLException { throw new SQLException("unsupported"); }
            @Override public boolean isWrapperFor(Class<?> iface) { return false; }
        };

        DatabaseHealthService failingService = new DatabaseHealthService(failingDs);
        HealthStatus status = failingService.checkHealth(true);
        assertEquals(ConnectionState.DISCONNECTED, status.state());
        assertFalse(status.connected());
        assertNotNull(status.checkedAt());
        assertTrue(status.userMessage().contains("Tidak dapat terhubung"));
        assertFalse(status.userMessage().contains("SQLException"));
        assertEquals("DB offline", status.technicalDetail());
    }

    @Test
    void detectsConnectivityErrorsAcrossCauseChain() {
        assertTrue(DatabaseHealthService.isConnectivityError(new RuntimeException("wrap", new SocketTimeoutException("read timed out"))));
        assertTrue(DatabaseHealthService.isConnectivityError(new RuntimeException("Connection is not available, request timed out")));
        assertFalse(DatabaseHealthService.isConnectivityError(new IllegalArgumentException("Nominal tidak valid")));
    }

    @Test
    void markDisconnectedOverridesCacheImmediately() {
        DatabaseHealthService svc = new DatabaseHealthService(dataSource);
        assertEquals(ConnectionState.CONNECTED, svc.checkHealth(true).state());
        svc.markDisconnected("Offline sementara", "Browser reported offline");
        HealthStatus cached = svc.checkHealth(false);
        assertEquals(ConnectionState.DISCONNECTED, cached.state());
        assertFalse(cached.connected());
        assertEquals("Offline sementara", cached.userMessage());
        assertEquals("Browser reported offline", cached.technicalDetail());
        svc.shutdown();
    }
}
