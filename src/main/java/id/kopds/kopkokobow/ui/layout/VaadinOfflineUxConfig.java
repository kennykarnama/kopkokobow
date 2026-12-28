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
import id.kopds.kopkokobow.telemetry.application.TelemetryContext;
import id.kopds.kopkokobow.telemetry.infrastructure.OpenTelemetryConfig.OtelDomainMeters;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.Tracer;
import io.opentelemetry.context.Scope;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/**
 * Localizes Vaadin's built-in reconnection UI to plain Indonesian, records navigation
 * and error telemetry into OpenTelemetry, and converts sudden DB connectivity errors
 * into calm, non-destructive notifications.
 */
@Component
public class VaadinOfflineUxConfig implements VaadinServiceInitListener {

    private static final Logger log = LoggerFactory.getLogger(VaadinOfflineUxConfig.class);

    private final DatabaseHealthService databaseHealthService;
    private final ObjectProvider<Tracer> tracerProvider;
    private final ObjectProvider<OtelDomainMeters> metersProvider;

    public VaadinOfflineUxConfig(
            DatabaseHealthService databaseHealthService,
            ObjectProvider<Tracer> tracerProvider,
            ObjectProvider<OtelDomainMeters> metersProvider
    ) {
        this.databaseHealthService = databaseHealthService;
        this.tracerProvider = tracerProvider;
        this.metersProvider = metersProvider;
    }

    @Override
    public void serviceInit(ServiceInitEvent event) {
        event.getSource().addUIInitListener(uiEvent -> {
            UI ui = uiEvent.getUI();
            ReconnectDialogConfiguration cfg = ui.getReconnectDialogConfiguration();
            cfg.setDialogText("Koneksi ke aplikasi lokal terputus. Sedang mencoba menyambung ulang...");
            cfg.setDialogTextGaveUp("Tidak dapat menyambung kembali ke aplikasi. Pastikan Koperasi DHS masih berjalan lalu muat ulang halaman.");
            cfg.setReconnectInterval(2000);

            ui.addAfterNavigationListener(navEvent -> {
                Tracer tracer = tracerProvider.getIfAvailable();
                if (tracer == null) return;
                String path = navEvent.getLocation().getPath();
                String route = (path == null || path.isBlank()) ? "/" : "/" + path;
                Span span = tracer.spanBuilder("ui.navigate " + route).startSpan();
                try (Scope ignored = span.makeCurrent()) {
                    span.setAttribute("ui.event", "navigate");
                    span.setAttribute("ui.route", route);
                    Authentication auth = SecurityContextHolder.getContext().getAuthentication();
                    if (auth != null && auth.isAuthenticated() && !"anonymousUser".equals(auth.getPrincipal())) {
                        span.setAttribute("enduser.id", auth.getName());
                    }
                } finally {
                    span.end();
                }
            });
        });

        event.getSource().addSessionInitListener(sessionEvent -> {
            VaadinSession session = sessionEvent.getSession();
            DefaultErrorHandler fallback = new DefaultErrorHandler();
            session.setErrorHandler(errEvent -> {
                Throwable t = errEvent.getThrowable();
                String route = currentRoute();
                OtelDomainMeters meters = metersProvider.getIfAvailable();

                if (DatabaseHealthService.isConnectivityError(t)) {
                    log.warn("Kesalahan koneksi database saat interaksi UI (route={}): {}", route, t == null ? "-" : t.getMessage());
                    TelemetryContext.recordError(t, "db_connectivity");
                    if (meters != null) meters.recordUiError("db_connectivity", route);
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
                    TelemetryContext.tag("kopds.error.category", "domain_validation");
                    TelemetryContext.tag("kopds.error.message", dom.getMessage());
                    if (meters != null) meters.recordUiError("domain_validation", route);
                    UI ui = UI.getCurrent();
                    if (ui != null) {
                        Notification n = Notification.show(dom.getMessage(), 5500, Notification.Position.TOP_CENTER);
                        n.addThemeVariants(NotificationVariant.LUMO_ERROR);
                    }
                    return;
                }
                log.error("Kesalahan UI tak terduga (route={}): {}", route, t == null ? "-" : t.getMessage(), t);
                TelemetryContext.recordError(t, "unhandled_ui_error");
                if (meters != null) meters.recordUiError("unhandled", route);
                fallback.error(errEvent);
            });
        });
    }

    private String currentRoute() {
        try {
            UI ui = UI.getCurrent();
            if (ui != null && ui.getInternals() != null && ui.getInternals().getActiveViewLocation() != null) {
                String p = ui.getInternals().getActiveViewLocation().getPath();
                return (p == null || p.isBlank()) ? "/" : "/" + p;
            }
        } catch (Exception ignored) {
            // ignore
        }
        return "/";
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
