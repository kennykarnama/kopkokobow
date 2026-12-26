package id.kopds.kopkokobow;

import id.kopds.kopkokobow.desktop.DesktopShellSupport;
import id.kopds.kopkokobow.settings.infrastructure.DatabaseConfig;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class DesktopConfigTest {

    @TempDir
    Path tempDir;

    @Test
    void saveAndReadJdbcUrlRoundTripPreservesQueryParams() throws Exception {
        Path cfg = tempDir.resolve(".kopkokobow").resolve("config.properties");
        String url = "jdbc:postgresql://host.example.com:26257/kopdsdev?sslmode=verify-full&user=kenny&password=p@ss=word&x=1";

        DatabaseConfig.saveJdbcUrl(cfg, url);

        assertEquals(url, DatabaseConfig.readJdbcUrlFromConfigFile(cfg));
    }

    @Test
    void saveJdbcUrlRejectsInvalidUrl() {
        Path cfg = tempDir.resolve("config.properties");
        assertThrows(IllegalArgumentException.class, () -> DatabaseConfig.saveJdbcUrl(cfg, ""));
        assertThrows(IllegalArgumentException.class, () -> DatabaseConfig.saveJdbcUrl(cfg, "jdbc:mysql://localhost/db"));
    }

    @Test
    void resolveJdbcUrlAppendsDefaultJavaSslFactoryWhenVerifyFullAndNoCert() throws Exception {
        Path cfg = tempDir.resolve("config.properties");
        String url = "jdbc:postgresql://no-cert.example.com:26257/kopdsdev?sslmode=verify-full&user=u&password=p";
        DatabaseConfig.saveJdbcUrl(cfg, url);

        String resolved = DatabaseConfig.resolveJdbcUrl("", cfg);
        assertTrue(resolved.contains("sslmode=verify-full"));
        // Only assert DefaultJavaSSLFactory if user's machine doesn't already have a root.crt
        Path unixCert = Path.of(System.getProperty("user.home", ""), ".postgresql", "root.crt");
        if (!java.nio.file.Files.exists(unixCert)) {
            assertTrue(resolved.contains("sslfactory=org.postgresql.ssl.DefaultJavaSSLFactory"));
        }
    }

    @Test
    void desktopModeAndPortHelpersRespectFlags() {
        assertFalse(DesktopShellSupport.isDesktopModeEnabled(new String[]{"--kopkokobow.desktop.auto-open=false"}));
        assertEquals(18080, DesktopShellSupport.resolveServerPort(new String[]{}));
        assertEquals(19090, DesktopShellSupport.resolveServerPort(new String[]{"--server.port=19090"}));
        assertEquals(18080, DesktopShellSupport.resolveServerPort(new String[]{"--server.port=notanumber"}));
    }

    @Test
    void extractCurrentSchemaParsesQueryParamCleanly() {
        assertEquals("dev_testing1", DatabaseConfig.extractCurrentSchema(
                "jdbc:postgresql://host:26257/kopdsdev?sslmode=verify-full&currentSchema=dev_testing1&user=kenny"));
        assertEquals("sim_2", DatabaseConfig.extractCurrentSchema(
                "jdbc:postgresql://host:26257/kopdsdev?currentSchema=sim_2"));
        assertNull(DatabaseConfig.extractCurrentSchema(
                "jdbc:postgresql://host:26257/kopdsdev?sslmode=verify-full&user=kenny"));
    }
}
