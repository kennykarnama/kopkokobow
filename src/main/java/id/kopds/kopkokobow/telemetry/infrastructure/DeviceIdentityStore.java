package id.kopds.kopkokobow.telemetry.infrastructure;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.info.BuildProperties;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import java.util.UUID;

/**
 * Manages persistent per-laptop OpenTelemetry resource identity (UUID + editable label)
 * stored locally at ~/.kopkokobow/device.properties.
 */
@Component
public class DeviceIdentityStore {

    private static final Logger log = LoggerFactory.getLogger(DeviceIdentityStore.class);

    private final Path configFile;
    private final String appVersion;
    private final String buildTime;

    @Autowired
    public DeviceIdentityStore(
            @Value("${kopkokobow.device-config-file:}") String customConfigFile,
            ObjectProvider<BuildProperties> buildPropertiesProvider
    ) {
        this(
                (customConfigFile == null || customConfigFile.isBlank())
                        ? defaultConfigFile()
                        : Path.of(customConfigFile.trim()),
                resolveAppVersion(buildPropertiesProvider.getIfAvailable()),
                resolveBuildTime(buildPropertiesProvider.getIfAvailable())
        );
    }

    public DeviceIdentityStore(Path configFile, String appVersion, String buildTime) {
        this.configFile = configFile;
        this.appVersion = (appVersion == null || appVersion.isBlank()) ? "0.1.0-SNAPSHOT" : appVersion;
        this.buildTime = (buildTime == null || buildTime.isBlank()) ? "-" : buildTime;
    }

    public static Path defaultConfigFile() {
        return Path.of(System.getProperty("user.home", ""), ".kopkokobow", "device.properties");
    }

    public synchronized DeviceIdentity loadOrCreate() {
        Properties props = new Properties();
        boolean dirty = false;
        if (Files.exists(configFile)) {
            try (InputStream in = Files.newInputStream(configFile)) {
                props.load(in);
            } catch (IOException ex) {
                log.warn("Gagal membaca identitas perangkat {}: {}", configFile, ex.getMessage());
            }
        }

        String id = props.getProperty("device.id", "").trim();
        if (id.isEmpty()) {
            id = UUID.randomUUID().toString();
            props.setProperty("device.id", id);
            dirty = true;
        }

        String hostname = resolveHostname();
        String label = props.getProperty("device.label", "").trim();
        if (label.isEmpty()) {
            label = hostname;
            props.setProperty("device.label", label);
            dirty = true;
        }

        if (dirty) {
            saveProperties(props);
        }

        return new DeviceIdentity(
                id,
                label,
                hostname,
                System.getProperty("os.name", "unknown"),
                System.getProperty("os.version", "unknown"),
                System.getProperty("java.version", "unknown"),
                appVersion,
                buildTime
        );
    }

    public synchronized DeviceIdentity updateLabel(String newLabel) {
        String clean = newLabel == null ? "" : newLabel.trim();
        if (clean.isEmpty()) {
            throw new IllegalArgumentException("Label laptop tidak boleh kosong.");
        }
        if (clean.length() > 64) {
            clean = clean.substring(0, 64);
        }
        Properties props = new Properties();
        if (Files.exists(configFile)) {
            try (InputStream in = Files.newInputStream(configFile)) {
                props.load(in);
            } catch (IOException ignored) {
                // recreate cleanly
            }
        }
        if (props.getProperty("device.id", "").isBlank()) {
            props.setProperty("device.id", UUID.randomUUID().toString());
        }
        props.setProperty("device.label", clean);
        saveProperties(props);
        return loadOrCreate();
    }

    public Path configFile() {
        return configFile;
    }

    private void saveProperties(Properties props) {
        try {
            Path parent = configFile.getParent();
            if (parent != null) Files.createDirectories(parent);
            try (OutputStream out = Files.newOutputStream(configFile)) {
                props.store(out, "Koperasi DHS Device Identity (OpenTelemetry Resource Attributes)");
            }
        } catch (IOException ex) {
            log.warn("Gagal menyimpan identitas perangkat ke {}: {}", configFile, ex.getMessage());
        }
    }

    private static String resolveHostname() {
        try {
            String host = InetAddress.getLocalHost().getHostName();
            if (host != null && !host.isBlank()) return host.trim();
        } catch (Exception ignored) {
            // fallback below
        }
        String envHost = System.getenv("COMPUTERNAME");
        if (envHost != null && !envHost.isBlank()) return envHost.trim();
        return "laptop-kopds";
    }

    private static String resolveAppVersion(BuildProperties bp) {
        return bp != null && bp.getVersion() != null ? bp.getVersion() : "0.1.0-SNAPSHOT";
    }

    private static String resolveBuildTime(BuildProperties bp) {
        return bp != null && bp.getTime() != null ? bp.getTime().toString() : "-";
    }

    public record DeviceIdentity(
            String deviceId,
            String deviceLabel,
            String hostname,
            String osName,
            String osVersion,
            String javaVersion,
            String appVersion,
            String buildTime
    ) {
        public String safeSlug() {
            return deviceLabel.toLowerCase().replaceAll("[^a-z0-9]+", "-").replaceAll("(^-|-$)", "");
        }
    }
}
