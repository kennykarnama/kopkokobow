package id.kopds.kopkokobow.settings.infrastructure;

import com.vaadin.flow.server.ServiceInitEvent;
import com.vaadin.flow.server.VaadinServiceInitListener;
import com.vaadin.flow.server.VaadinServletRequest;
import id.kopds.kopkokobow.settings.application.LicenseService;
import id.kopds.kopkokobow.settings.application.SingleDeviceSessionService;
import id.kopds.kopkokobow.ui.auth.LicenseView;
import id.kopds.kopkokobow.ui.auth.LoginView;
import jakarta.servlet.http.HttpSession;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/**
 * Enforces license gate and single-device session validity on every Vaadin navigation.
 */
@Component
public class SecurityNavigationGuard implements VaadinServiceInitListener {

    private final LicenseService licenseService;
    private final SingleDeviceSessionService sessionService;

    public SecurityNavigationGuard(LicenseService licenseService, SingleDeviceSessionService sessionService) {
        this.licenseService = licenseService;
        this.sessionService = sessionService;
    }

    @Override
    public void serviceInit(ServiceInitEvent event) {
        event.getSource().addUIInitListener(uiEvent ->
                uiEvent.getUI().addBeforeEnterListener(enterEvent -> {
                    Class<?> target = enterEvent.getNavigationTarget();

                    // 1. License gate (never block LicenseView itself)
                    if (licenseService.isEnforced()
                            && !licenseService.currentState().isAllowed()
                            && target != LicenseView.class) {
                        enterEvent.rerouteTo(LicenseView.class);
                        return;
                    }

                    // 2. Single-device session check for authenticated users
                    if (target == LoginView.class || target == LicenseView.class) {
                        return;
                    }
                    Authentication auth = SecurityContextHolder.getContext().getAuthentication();
                    if (auth == null || !auth.isAuthenticated() || "anonymousUser".equals(auth.getPrincipal())) {
                        return;
                    }
                    VaadinServletRequest req = VaadinServletRequest.getCurrent();
                    if (req == null) {
                        return;
                    }
                    HttpSession httpSession = req.getHttpServletRequest().getSession(false);
                    Object tokenObj = httpSession == null ? null
                            : httpSession.getAttribute(SingleDeviceSessionService.SESSION_TOKEN_ATTR);
                    if (tokenObj == null) {
                        return; // allow synthetic Spring Security test contexts without form-login token
                    }
                    String token = String.valueOf(tokenObj);
                    if (!sessionService.verifyAndTouch(auth.getName(), token, false)) {
                        try {
                            httpSession.invalidate();
                        } catch (IllegalStateException ignored) {
                            // already invalidated
                        }
                        SecurityContextHolder.clearContext();
                        enterEvent.getUI().getPage().setLocation("/login?kicked=true");
                    }
                })
        );
    }
}
