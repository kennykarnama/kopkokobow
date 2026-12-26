package id.kopds.kopkokobow;

import com.vaadin.flow.component.dependency.StyleSheet;
import com.vaadin.flow.component.page.AppShellConfigurator;
import com.vaadin.flow.server.AppShellSettings;
import com.vaadin.flow.theme.aura.Aura;
import id.kopds.kopkokobow.desktop.DesktopShellSupport;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.event.EventListener;

@SpringBootApplication
@StyleSheet(Aura.STYLESHEET)
@StyleSheet("styles.css")
public class KopkokobowApplication implements AppShellConfigurator {

    private static final Logger log = LoggerFactory.getLogger(KopkokobowApplication.class);

    private final ConfigurableApplicationContext applicationContext;

    @Value("${server.port:18080}")
    private int serverPort;

    @Value("${kopkokobow.desktop.auto-open:true}")
    private boolean autoOpenDesktop;

    public KopkokobowApplication(ConfigurableApplicationContext applicationContext) {
        this.applicationContext = applicationContext;
    }

    @Override
    public void configurePage(AppShellSettings settings) {
        settings.setPageTitle("Koperasi Dana Hidup Sejahtera (DHS)");
        settings.addFavIcon("icon", "images/koperasi-dhs-logo.png", "256x256");
    }

    public static void main(String[] args) {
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

    @EventListener(ApplicationReadyEvent.class)
    public void launchDesktopWindow() {
        String url = "http://127.0.0.1:" + serverPort;
        log.info("Koperasi Dana Hidup Sejahtera (DHS) siap digunakan di {}", url);
        if (!autoOpenDesktop) {
            return;
        }
        DesktopShellSupport.installSystemTray(url, () -> {
            int exitCode = SpringApplication.exit(applicationContext, () -> 0);
            System.exit(exitCode);
        });
        DesktopShellSupport.openAppWindow(url);
    }
}
