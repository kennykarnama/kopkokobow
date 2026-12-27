package id.kopds.kopkokobow.ui.layout;

import com.vaadin.flow.component.ReconnectDialogConfiguration;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.notification.NotificationVariant;
import com.vaadin.flow.server.DefaultErrorHandler;
import com.vaadin.flow.server.ServiceInitEvent;
import com.vaadin.flow.server.VaadinServiceInitListener;
import com.vaadin.flow.server.VaadinSession;
import id.kopds.kopkokobow.settings.infrastructure.DatabaseHealthService;
import id.kopds.kopkokobow.shared.domain.DomainException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Localizes Vaadin's built-in reconnection UI to plain Indonesian and converts
 * sudden DB connectivity errors into calm, non-destructive notifications.
 */
@Component
public class VaadinOfflineUxConfig implements VaadinServiceInitListener {

    private static final Logger log = LoggerFactory.getLogger(VaadinOfflineUxConfig.class);

    private final DatabaseHealthService databaseHealthService;

    public VaadinOfflineUxConfig(DatabaseHealthService databaseHealthService) {
        this.databaseHealthService = databaseHealthService;
    }

    @Override
    public void serviceInit(ServiceInitEvent event) {
        event.getSource().addUIInitListener(uiEvent -> {
            ReconnectDialogConfiguration cfg = uiEvent.getUI().getReconnectDialogConfiguration();
            cfg.setDialogText("Koneksi ke aplikasi lokal terputus. Sedang mencoba menyambung ulang...");
            cfg.setDialogTextGaveUp("Tidak dapat menyambung kembali ke aplikasi. Pastikan Koperasi DHS masih berjalan lalu muat ulang halaman.");
            cfg.setReconnectInterval(2000);
        });

        event.getSource().addSessionInitListener(sessionEvent -> {
            VaadinSession session = sessionEvent.getSession();
            DefaultErrorHandler fallback = new DefaultErrorHandler();
            session.setErrorHandler(errEvent -> {
                Throwable t = errEvent.getThrowable();
                if (DatabaseHealthService.isConnectivityError(t)) {
                    log.warn("Kesalahan koneksi database saat interaksi UI: {}", t == null ? "-" : t.getMessage());
                    databaseHealthService.checkHealth(true);
                    UI ui = UI.getCurrent();
                    if (ui != null) {
                        Notification n = Notification.show(
                                "Koneksi internet ke database sedang terputus. Data yang Anda ketik di layar tetap aman — periksa koneksi lalu coba simpan kembali.",
                                6000,
                                Notification.Position.TOP_CENTER
                        );
                        n.addThemeVariants(NotificationVariant.LUMO_ERROR);
                    }
                    return;
                }
                DomainException dom = findDomainException(t);
                if (dom != null) {
                    UI ui = UI.getCurrent();
                    if (ui != null) {
                        Notification n = Notification.show(dom.getMessage(), 5500, Notification.Position.TOP_CENTER);
                        n.addThemeVariants(NotificationVariant.LUMO_ERROR);
                    }
                    return;
                }
                fallback.error(errEvent);
            });
        });
    }

    private DomainException findDomainException(Throwable t) {
        Throwable cur = t;
        int depth = 0;
        while (cur != null && depth < 12) {
            if (cur instanceof DomainException de) return de;
            cur = cur.getCause();
            depth++;
        }
        return null;
    }
}
