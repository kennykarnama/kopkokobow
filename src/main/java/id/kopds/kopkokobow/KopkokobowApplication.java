package id.kopds.kopkokobow;

import com.vaadin.flow.component.dependency.StyleSheet;
import com.vaadin.flow.component.page.AppShellConfigurator;
import com.vaadin.flow.server.AppShellSettings;
import com.vaadin.flow.theme.aura.Aura;
import id.kopds.kopkokobow.desktop.DesktopShellSupport;
import id.kopds.kopkokobow.telemetry.application.TelemetryBundleService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.EnableScheduling;

import java.io.IOException;
import java.util.concurrent.atomic.AtomicBoolean;

@SpringBootApplication
@EnableScheduling
@StyleSheet(Aura.STYLESHEET)
@StyleSheet("styles.css")
public class KopkokobowApplication implements AppShellConfigurator {

    private static final Logger log = LoggerFactory.getLogger(KopkokobowApplication.class);
    private static final AtomicBoolean PARENT_WATCHDOG_STARTED = new AtomicBoolean(false);
    private static volatile boolean parentWatchdogRequested = false;

    private final ConfigurableApplicationContext applicationContext;
    private final ObjectProvider<TelemetryBundleService> telemetryBundleServiceProvider;

    @Value("${server.port:18080}")
    private int serverPort;

    @Value("${kopkokobow.desktop.auto-open:true}")
    private boolean autoOpenDesktop;

    public KopkokobowApplication(
            ConfigurableApplicationContext applicationContext,
            ObjectProvider<TelemetryBundleService> telemetryBundleServiceProvider
    ) {
        this.applicationContext = applicationContext;
        this.telemetryBundleServiceProvider = telemetryBundleServiceProvider;
    }

    @Override
    public void configurePage(AppShellSettings settings) {
        settings.setPageTitle("Koperasi Dana Hidup Sejahtera (DHS)");
        settings.addFavIcon("icon", "images/koperasi-dhs-logo.png", "256x256");
    }

    public static void main(String[] args) {
        Thread.setDefaultUncaughtExceptionHandler((thread, throwable) ->
                log.error("Kesalahan JVM tidak tertangani pada thread '{}': {}", thread.getName(), throwable.getMessage(), throwable)
        );
        parentWatchdogRequested = isParentWatchdogEnabled(args);
        boolean desktopMode = DesktopShellSupport.isDesktopModeEnabled(args);
        int port = DesktopShellSupport.resolveServerPort(args);
        if (desktopMode) {
            System.setProperty("java.awt.headless", "false");
            String url = "http://127.0.0.1:" + port;
            if (DesktopShellSupport.isServerAlreadyRunning(port)) {
                log.info("Koperasi DHS sudah berjalan di {}, membuka jendela aplikasi...", url);
                DesktopShellSupport.openAppWindow(url);
                return;
            }
            if (!DesktopShellSupport.ensureDatabaseConfiguredOrPrompt()) {
                log.info("Pengaturan awal database dibatalkan oleh pengguna.");
                return;
            }
            new SpringApplicationBuilder(KopkokobowApplication.class)
                    .headless(false)
                    .run(args);
        } else {
            SpringApplication.run(KopkokobowApplication.class, args);
        }
    }

    public static boolean isParentWatchdogEnabled(String[] args) {
        if (Boolean.parseBoolean(System.getProperty("kopkokobow.desktop.parent-watchdog"))) {
            return true;
        }
        if ("true".equalsIgnoreCase(System.getenv("KOPKOKOBOW_PARENT_WATCHDOG"))) {
            return true;
        }
        if (args != null) {
            for (String arg : args) {
                if ("--kopkokobow.desktop.parent-watchdog=true".equalsIgnoreCase(arg)) {
                    return true;
                }
            }
        }
        return false;
    }

    private void startParentWatchdogIfEnabled() {
        boolean envEnabled = parentWatchdogRequested
                || Boolean.parseBoolean(applicationContext.getEnvironment().getProperty("kopkokobow.desktop.parent-watchdog", "false"))
                || "true".equalsIgnoreCase(System.getenv("KOPKOKOBOW_PARENT_WATCHDOG"));
        if (!envEnabled || !PARENT_WATCHDOG_STARTED.compareAndSet(false, true)) {
            return;
        }
        Thread watchdog = new Thread(() -> {
            try {
                byte[] buf = new byte[64];
                while (System.in.read(buf) != -1) {
                    // Drain any keep-alive bytes until parent closes stdin
                }
                log.info("Host desktop menutup stdin (EOF). Menghentikan Koperasi DHS dengan aman...");
            } catch (IOException ex) {
                log.info("Koneksi stdin host desktop terputus ({}). Menghentikan Koperasi DHS dengan aman...", ex.getMessage());
            }
            int exitCode = SpringApplication.exit(applicationContext, () -> 0);
            System.exit(exitCode);
        }, "electron-parent-watchdog");
        watchdog.setDaemon(true);
        watchdog.start();
        log.info("Parent process watchdog aktif (menunggu EOF pada stdin).");
    }

    @EventListener(ApplicationReadyEvent.class)
    public void launchDesktopWindow() {
        String url = "http://127.0.0.1:" + serverPort;
        log.info("Koperasi Dana Hidup Sejahtera (DHS) siap digunakan di {}", url);
        startParentWatchdogIfEnabled();
        if (!autoOpenDesktop) {
            return;
        }
        DesktopShellSupport.installSystemTray(
                url,
                () -> {
                    try {
                        TelemetryBundleService svc = telemetryBundleServiceProvider.getIfAvailable();
                        if (svc != null) {
                            var saved = svc.saveDiagnosticBundleToDesktop("system-tray");
                            DesktopShellSupport.openFolder(saved.getParent());
                        }
                    } catch (Exception ex) {
                        log.warn("Gagal menyimpan paket telemetri dari system tray: {}", ex.getMessage());
                    }
                },
                () -> {
                    TelemetryBundleService svc = telemetryBundleServiceProvider.getIfAvailable();
                    if (svc != null) {
                        DesktopShellSupport.openFolder(svc.logDir());
                    }
                },
                () -> {
                    int exitCode = SpringApplication.exit(applicationContext, () -> 0);
                    System.exit(exitCode);
                }
        );
        DesktopShellSupport.openAppWindow(url);
    }
}
