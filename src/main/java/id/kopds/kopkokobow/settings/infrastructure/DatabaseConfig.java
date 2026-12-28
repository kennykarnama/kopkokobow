package id.kopds.kopkokobow.settings.infrastructure;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.configuration.FluentConfiguration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import javax.sql.DataSource;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.util.Properties;
import java.util.Set;

@Configuration
public class DatabaseConfig {

    private static final Logger log = LoggerFactory.getLogger(DatabaseConfig.class);

    @Value("${kopkokobow.jdbc-url:}")
    private String rawJdbcUrl;

    public record DatabaseInfo(String providerLabel, String maskedUrl, boolean cockroachDb) {}

    @Bean
    public DatabaseInfo databaseInfo() {
        String effective = resolveJdbcUrl(rawJdbcUrl);
        boolean isCockroach = effective.toLowerCase().contains("cockroachlabs.cloud")
                || effective.toLowerCase().contains("26257");
        boolean isPostgres = effective.startsWith("jdbc:postgresql:");
        String schema = extractCurrentSchema(effective);
        String label = isCockroach ? "CockroachDB Cloud"
                : isPostgres ? "PostgreSQL"
                : effective.startsWith("jdbc:h2:") ? "H2 (Test)"
                : "Database";
        if (schema != null && !schema.equalsIgnoreCase("public")) {
            label = label + " (" + schema + ")";
        }
        return new DatabaseInfo(label, maskPassword(effective), isCockroach);
    }

    @Bean
    public DataSource dataSource(DatabaseInfo info) {
        String effectiveUrl = resolveJdbcUrl(rawJdbcUrl);
        log.info("Menghubungkan ke {} ({})", info.providerLabel(), info.maskedUrl());

        HikariConfig config = new HikariConfig();
        config.setJdbcUrl(effectiveUrl);
        config.setPoolName("kopkokobow-pool");
        if (effectiveUrl.startsWith("jdbc:postgresql:")) {
            config.setDriverClassName("org.postgresql.Driver");
            config.setMaximumPoolSize(5);
            config.setMinimumIdle(1);
            config.setConnectionTimeout(8_000);
            config.setValidationTimeout(3_000);
            config.addDataSourceProperty("connectTimeout", "4");
            config.addDataSourceProperty("socketTimeout", "15");
        } else if (effectiveUrl.startsWith("jdbc:h2:")) {
            config.setDriverClassName("org.h2.Driver");
            config.setMaximumPoolSize(4);
        }

        HikariDataSource ds = new HikariDataSource(config);

        FluentConfiguration flywayCfg = Flyway.configure()
                .dataSource(ds)
                .locations("classpath:db/migration");
        String schema = extractCurrentSchema(effectiveUrl);
        if (schema != null && !schema.isBlank()) {
            log.info("Menjalankan Flyway pada schema: {}", schema);
            flywayCfg.schemas(schema).defaultSchema(schema).createSchemas(true);
        }
        flywayCfg.load().migrate();

        return ds;
    }

    public static Path defaultConfigFile() {
        return Path.of(System.getProperty("user.home", ""), ".kopkokobow", "config.properties");
    }

    public static String readJdbcUrlFromConfigFile(Path configFile) {
        if (configFile == null || !Files.exists(configFile)) {
            return "";
        }
        Properties props = new Properties();
        try (InputStream in = Files.newInputStream(configFile)) {
            props.load(in);
            return props.getProperty("jdbc.url", "").trim();
        } catch (IOException ex) {
            log.warn("Gagal membaca {}: {}", configFile, ex.getMessage());
            return "";
        }
    }

    public static boolean hasConfiguredJdbcUrl() {
        String env = System.getenv("JDBC_DATABASE_URL");
        if (env != null && !env.isBlank()) return true;
        String prop = System.getProperty("kopkokobow.jdbc-url");
        if (prop != null && !prop.isBlank()) return true;
        return !readJdbcUrlFromConfigFile(defaultConfigFile()).isBlank();
    }

    public static void saveJdbcUrl(String jdbcUrl) throws IOException {
        saveJdbcUrl(defaultConfigFile(), jdbcUrl);
    }

    public static void saveJdbcUrl(Path configFile, String jdbcUrl) throws IOException {
        if (jdbcUrl == null || jdbcUrl.isBlank()) {
            throw new IllegalArgumentException("JDBC URL tidak boleh kosong.");
        }
        String trimmed = jdbcUrl.trim();
        if (!trimmed.toLowerCase().startsWith("jdbc:postgresql:")) {
            throw new IllegalArgumentException("JDBC URL harus diawali dengan jdbc:postgresql://");
        }
        Path parent = configFile.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Properties props = new Properties();
        props.setProperty("jdbc.url", trimmed);
        try (OutputStream out = Files.newOutputStream(configFile)) {
            props.store(out, "Koperasi Dana Hidup Sejahtera (DHS) database configuration");
        }
        try {
            Files.setPosixFilePermissions(configFile, Set.of(
                    PosixFilePermission.OWNER_READ,
                    PosixFilePermission.OWNER_WRITE
            ));
        } catch (UnsupportedOperationException | IOException ignored) {
            // Windows / non-POSIX filesystem
        }
    }

    public static String resolveJdbcUrl(String url) {
        return resolveJdbcUrl(url, defaultConfigFile());
    }

    public static String resolveJdbcUrl(String url, Path configFile) {
        String candidate = url;
        if (candidate == null || candidate.isBlank()) {
            String fromFile = readJdbcUrlFromConfigFile(configFile);
            if (!fromFile.isBlank()) {
                log.info("Membaca JDBC URL dari {}", configFile);
                candidate = fromFile;
            }
        }
        if (candidate == null || candidate.isBlank()) {
            throw new IllegalStateException(
                    "Environment variable JDBC_DATABASE_URL atau ~/.kopkokobow/config.properties (jdbc.url) belum diset. "
                            + "Contoh: export JDBC_DATABASE_URL=\"jdbc:postgresql://host:26257/kopdsdev?sslmode=verify-full&user=...&password=...\""
            );
        }
        String trimmed = candidate.trim();
        // On macOS/Linux/Windows where ~/.postgresql/root.crt (or %APPDATA%\postgresql\root.crt) doesn't exist,
        // use JVM system truststore for verify-full (Let's Encrypt)
        if (trimmed.startsWith("jdbc:postgresql:")
                && trimmed.contains("sslmode=verify-full")
                && !trimmed.contains("sslrootcert=")
                && !trimmed.contains("sslfactory=")) {
            Path rootCrt = Path.of(System.getProperty("user.home", ""), ".postgresql", "root.crt");
            boolean hasCert = Files.exists(rootCrt);
            if (!hasCert) {
                String appData = System.getenv("APPDATA");
                if (appData != null && !appData.isBlank()) {
                    hasCert = Files.exists(Path.of(appData, "postgresql", "root.crt"));
                }
            }
            if (!hasCert) {
                String sep = trimmed.contains("?") ? "&" : "?";
                trimmed = trimmed + sep + "sslfactory=org.postgresql.ssl.DefaultJavaSSLFactory";
            }
        }
        return trimmed;
    }

    public static String extractCurrentSchema(String url) {
        if (url == null || url.isBlank()) return null;
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("(?i)[?&]currentSchema=([A-Za-z0-9_]+)")
                .matcher(url);
        return m.find() ? m.group(1) : null;
    }

    static String maskPassword(String url) {
        if (url == null) return "";
        return url.replaceAll("(?i)(password=)[^&]+", "$1****");
    }
}
