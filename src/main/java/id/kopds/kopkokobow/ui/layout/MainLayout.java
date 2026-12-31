package id.kopds.kopkokobow.ui.layout;

import com.vaadin.flow.component.AttachEvent;
import com.vaadin.flow.component.ClientCallable;
import com.vaadin.flow.component.DetachEvent;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.applayout.AppLayout;
import com.vaadin.flow.component.applayout.DrawerToggle;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.H1;
import com.vaadin.flow.component.html.Image;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.icon.Icon;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.notification.NotificationVariant;
import com.vaadin.flow.component.orderedlayout.FlexComponent;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.Scroller;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.sidenav.SideNav;
import com.vaadin.flow.component.sidenav.SideNavItem;
import com.vaadin.flow.router.AfterNavigationEvent;
import com.vaadin.flow.router.AfterNavigationObserver;
import com.vaadin.flow.server.VaadinServletRequest;
import com.vaadin.flow.shared.Registration;
import com.vaadin.flow.spring.security.AuthenticationContext;
import id.kopds.kopkokobow.settings.application.LicenseService;
import id.kopds.kopkokobow.settings.application.SingleDeviceSessionService;
import id.kopds.kopkokobow.settings.domain.AppUser;
import id.kopds.kopkokobow.settings.domain.LicenseState;
import id.kopds.kopkokobow.settings.domain.LicenseState.LicenseStatus;
import id.kopds.kopkokobow.settings.domain.UserRepository;
import id.kopds.kopkokobow.settings.domain.UserRole;
import id.kopds.kopkokobow.settings.infrastructure.DatabaseHealthService;
import id.kopds.kopkokobow.settings.infrastructure.DatabaseHealthService.ConnectionState;
import id.kopds.kopkokobow.settings.infrastructure.DatabaseHealthService.HealthStatus;
import id.kopds.kopkokobow.shared.application.ProfilePhotoService;
import id.kopds.kopkokobow.shared.domain.ProfilePhoto.OwnerType;
import id.kopds.kopkokobow.telemetry.infrastructure.OpenTelemetryConfig.OtelDomainMeters;
import id.kopds.kopkokobow.telemetry.infrastructure.TelemetrySanitizer;
import id.kopds.kopkokobow.ui.audit.AuditTrailView;
import id.kopds.kopkokobow.ui.auth.LicenseView;
import id.kopds.kopkokobow.ui.components.ProfileAvatar;
import id.kopds.kopkokobow.ui.components.ProfilePhotoDialog;
import id.kopds.kopkokobow.ui.laporan.PembukuanLaporanView;
import id.kopds.kopkokobow.ui.pengaturan.PengaturanImportView;
import id.kopds.kopkokobow.ui.workspace.MejaKerjaView;
import io.opentelemetry.api.trace.StatusCode;
import io.opentelemetry.api.trace.Tracer;
import io.opentelemetry.context.Scope;
import jakarta.annotation.security.PermitAll;
import jakarta.servlet.http.HttpSession;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.core.userdetails.UserDetails;

@PermitAll
public class MainLayout extends AppLayout implements AfterNavigationObserver {

    private static final Logger log = LoggerFactory.getLogger(MainLayout.class);

    private final H1 pageTitle = new H1("Beranda");
    private final Div healthBadge = new Div();
    private final Span healthIconWrap = new Span();
    private final Span healthText = new Span();
    private final Div statusBanner = new Div();
    private final transient AuthenticationContext authContext;
    private final transient UserRepository userRepository;
    private final transient ProfilePhotoService profilePhotoService;
    private final transient DatabaseHealthService databaseHealthService;
    private final transient SingleDeviceSessionService singleDeviceSessionService;
    private final transient LicenseService licenseService;
    private final transient ObjectProvider<Tracer> tracerProvider;
    private final transient ObjectProvider<OtelDomainMeters> metersProvider;
    private final Div userFooter = new Div();

    private ConnectionState lastKnownState;
    private boolean slowBannerDismissed = false;
    private Registration pollRegistration;

    public MainLayout(
            AuthenticationContext authContext,
            UserRepository userRepository,
            ProfilePhotoService profilePhotoService,
            DatabaseHealthService databaseHealthService,
            SingleDeviceSessionService singleDeviceSessionService,
            LicenseService licenseService,
            ObjectProvider<Tracer> tracerProvider,
            ObjectProvider<OtelDomainMeters> metersProvider
    ) {
        this.authContext = authContext;
        this.userRepository = userRepository;
        this.profilePhotoService = profilePhotoService;
        this.databaseHealthService = databaseHealthService;
        this.singleDeviceSessionService = singleDeviceSessionService;
        this.licenseService = licenseService;
        this.tracerProvider = tracerProvider;
        this.metersProvider = metersProvider;

        setPrimarySection(Section.DRAWER);
        createHeader();
        createDrawer();
    }

    private void createHeader() {
        DrawerToggle toggle = new DrawerToggle();
        pageTitle.getStyle()
                .set("font-size", "1.1rem")
                .set("font-weight", "700")
                .set("margin", "0")
                .set("color", "var(--kop-text)");

        Span fiscalBadge = new Span("Tahun Buku 2026");
        fiscalBadge.getStyle()
                .set("background", "var(--kop-primary-soft)")
                .set("color", "var(--kop-primary)")
                .set("padding", "0.25rem 0.65rem")
                .set("border-radius", "999px")
                .set("font-size", "0.75rem")
                .set("font-weight", "600");

        healthIconWrap.getStyle()
                .set("display", "inline-flex")
                .set("align-items", "center")
                .set("line-height", "1");
        healthBadge.add(healthIconWrap, healthText);
        healthBadge.getStyle().set("cursor", "pointer");
        healthBadge.addClickListener(e -> {
            healthText.setText("Memeriksa...");
            HealthStatus st = refreshHealth(true, false);
            Notification n = Notification.show(st.userMessage(), 4000, Notification.Position.TOP_END);
            NotificationVariant v = switch (st.state()) {
                case CONNECTED -> NotificationVariant.LUMO_SUCCESS;
                case SLOW -> NotificationVariant.LUMO_CONTRAST;
                case DISCONNECTED -> NotificationVariant.LUMO_ERROR;
            };
            n.addThemeVariants(v);
        });

        HorizontalLayout right = new HorizontalLayout(fiscalBadge, healthBadge);
        right.setAlignItems(FlexComponent.Alignment.CENTER);
        right.setSpacing(true);

        HorizontalLayout header = new HorizontalLayout(toggle, pageTitle, right);
        header.expand(pageTitle);
        header.setWidthFull();
        header.setAlignItems(FlexComponent.Alignment.CENTER);
        header.getStyle()
                .set("padding", "0.35rem 1rem")
                .set("background", "#ffffff")
                .set("border-bottom", "1px solid var(--kop-border)");

        statusBanner.setVisible(false);
        statusBanner.addClassName("no-print");

        VerticalLayout navbarWrap = new VerticalLayout(header, statusBanner);
        navbarWrap.setPadding(false);
        navbarWrap.setSpacing(false);
        navbarWrap.setWidthFull();

        refreshHealth(false, false);
        addToNavbar(navbarWrap);
    }

    private void createDrawer() {
        Div brand = new Div();
        brand.addClassName("kop-sidebar-brand");
        Image logo = new Image("images/koperasi-dhs-logo.png", "Logo Koperasi Dana Hidup Sejahtera (DHS)");
        logo.setWidth("42px");
        logo.setHeight("42px");
        logo.getStyle().set("object-fit", "contain").set("flex-shrink", "0");
        Div textWrap = new Div();
        Div title = new Div("Koperasi DHS");
        title.addClassName("kop-brand-title");
        Div sub = new Div("Dana Hidup Sejahtera");
        sub.addClassName("kop-brand-subtitle");
        textWrap.add(title, sub);
        brand.add(logo, textWrap);

        SideNav nav = new SideNav();
        nav.setLabel("Menu Utama");
        nav.getStyle().set("padding", "0.65rem 0.75rem");
        UserRole role = currentRole();
        boolean monitorOnly = (role == UserRole.SEKRETARIS || role == UserRole.PENGAWAS);
        if (monitorOnly) {
            nav.addItem(new SideNavItem("Meja Sekretaris", MejaKerjaView.class, VaadinIcon.DASHBOARD.create()));
            nav.addItem(new SideNavItem("Laporan & Buku", PembukuanLaporanView.class, VaadinIcon.FILE_TEXT_O.create()));
            nav.addItem(new SideNavItem("Audit Trail", AuditTrailView.class, VaadinIcon.SHIELD.create()));
        } else {
            nav.addItem(new SideNavItem("Meja Kerja", MejaKerjaView.class, VaadinIcon.WORKPLACE.create()));
            nav.addItem(new SideNavItem("Laporan & Buku", PembukuanLaporanView.class, VaadinIcon.FILE_TEXT_O.create()));
            nav.addItem(new SideNavItem("Audit Trail", AuditTrailView.class, VaadinIcon.SHIELD.create()));
            nav.addItem(new SideNavItem("Pengaturan", PengaturanImportView.class, VaadinIcon.COG.create()));
        }

        Scroller scroller = new Scroller(nav);
        scroller.setSizeFull();

        userFooter.addClassName("kop-sidebar-footer");
        refreshUserFooter();

        VerticalLayout drawerContent = new VerticalLayout(brand, scroller, userFooter);
        drawerContent.setPadding(false);
        drawerContent.setSpacing(false);
        drawerContent.setSizeFull();
        drawerContent.getStyle().set("background", "#ffffff");
        drawerContent.expand(scroller);

        addToDrawer(drawerContent);
    }

    public void refreshUserFooter() {
        userFooter.removeAll();
        String userLabel = "Pengguna";
        String roleLabel = "";
        AppUser currentUser = null;
        var maybeUser = authContext.getAuthenticatedUser(UserDetails.class);
        if (maybeUser.isPresent()) {
            String username = maybeUser.get().getUsername();
            currentUser = userRepository.findByUsername(username).orElse(null);
            if (currentUser != null) {
                userLabel = currentUser.fullName();
                roleLabel = currentUser.role().displayName();
            } else {
                userLabel = username;
            }
        }

        final AppUser editableUser = currentUser;
        ProfileAvatar avatar = editableUser != null
                ? ProfileAvatar.forUser(editableUser, 40)
                : ProfileAvatar.forPreview(userLabel, null, 40);
        if (editableUser != null) {
            avatar.getStyle().set("cursor", "pointer");
            avatar.getElement().setAttribute("title", "Klik untuk ubah foto profil");
            avatar.getElement().addEventListener("click", e -> openUserPhotoDialog(editableUser));
        }

        Div nameEl = new Div(userLabel);
        nameEl.getStyle().set("font-weight", "600").set("color", "var(--kop-text)").set("font-size", "0.86rem").set("line-height", "1.2");
        Div roleEl = new Div(roleLabel);
        roleEl.getStyle().set("font-size", "0.72rem").set("color", "var(--kop-muted)");

        Div meta = new Div(nameEl, roleEl);
        meta.getStyle().set("min-width", "0");

        HorizontalLayout userRow = new HorizontalLayout(avatar, meta);
        userRow.setAlignItems(FlexComponent.Alignment.CENTER);
        userRow.setWidthFull();
        userRow.setPadding(false);
        userRow.setSpacing(false);
        userRow.getStyle().set("gap", "0.6rem").set("margin-bottom", "0.55rem");
        userRow.expand(meta);

        userFooter.add(userRow);

        if (editableUser != null) {
            Button photoBtn = new Button("Foto Profil", VaadinIcon.CAMERA.create(), e -> openUserPhotoDialog(editableUser));
            photoBtn.addThemeVariants(ButtonVariant.LUMO_SMALL, ButtonVariant.LUMO_TERTIARY);
            photoBtn.setWidthFull();
            userFooter.add(photoBtn);
        }

        Button logoutBtn = new Button("Keluar Akun", VaadinIcon.SIGN_OUT.create(), e -> authContext.logout());
        logoutBtn.addThemeVariants(ButtonVariant.LUMO_SMALL, ButtonVariant.LUMO_TERTIARY);
        logoutBtn.setWidthFull();
        userFooter.add(logoutBtn);
    }

    private void openUserPhotoDialog(AppUser user) {
        new ProfilePhotoDialog(
                OwnerType.USER,
                user.id(),
                user.fullName(),
                user.avatarUrl(),
                profilePhotoService,
                user.username(),
                this::refreshUserFooter
        ).open();
    }

    private UserRole currentRole() {
        var maybeUser = authContext.getAuthenticatedUser(UserDetails.class);
        if (maybeUser.isEmpty()) return UserRole.KASIR;
        AppUser appUser = userRepository.findByUsername(maybeUser.get().getUsername()).orElse(null);
        return appUser == null ? UserRole.KASIR : appUser.role();
    }

    @Override
    public void afterNavigation(AfterNavigationEvent event) {
        String path = event.getLocation().getPath();
        UserRole role = currentRole();
        boolean monitorOnly = (role == UserRole.SEKRETARIS || role == UserRole.PENGAWAS);
        String title = switch (path) {
            case "anggota" -> "Manajemen Anggota Koperasi";
            case "loket" -> "Loket Harian (Rapel & Pinjaman)";
            case "pinjaman" -> "Pinjaman Anggota & Asuransi Pinjaman";
            case "kas" -> "Kas, Bank BRI & Modal Komparador";
            case "laporan" -> "Pembukuan & Laporan Keuangan";
            case "audit-trail" -> "Audit Trail & Riwayat Kunci Periode";
            case "pengaturan" -> "Pengaturan Koperasi, Import Excel & Backup";
            case "ringkasan" -> "Ringkasan • Koperasi Dana Hidup Sejahtera (DHS)";
            default -> monitorOnly
                    ? "Meja Kerja Sekretaris • Monitor & Laporan Koperasi DHS"
                    : "Meja Kerja Bendahara • Koperasi Dana Hidup Sejahtera (DHS)";
        };
        pageTitle.setText(title);
        refreshHealth(false, true);
    }

    @Override
    protected void onAttach(AttachEvent attachEvent) {
        super.onAttach(attachEvent);
        attachEvent.getUI().setPollInterval(15_000);
        pollRegistration = attachEvent.getUI().addPollListener(e -> {
            if (!checkLicenseAndSessionOnPoll(attachEvent.getUI())) {
                return;
            }
            refreshHealth(true, true);
        });
        getElement().executeJs(
                "const ci = document.querySelector('vaadin-connection-indicator');"
                        + "if (ci) {"
                        + "  ci.onlineText = '';"
                        + "  ci.offlineText = 'Koneksi lokal terputus';"
                        + "  ci.reconnectingText = 'Menyambung ulang...';"
                        + "}"
                        + "if (!window.__kopNetListenersAttached) {"
                        + "  window.__kopNetListenersAttached = true;"
                        + "  window.__kopOnOnline = () => { if ($0.$server) $0.$server.onBrowserNetworkChange(true); };"
                        + "  window.__kopOnOffline = () => { if ($0.$server) $0.$server.onBrowserNetworkChange(false); };"
                        + "  window.addEventListener('online', window.__kopOnOnline);"
                        + "  window.addEventListener('offline', window.__kopOnOffline);"
                        + "}"
                        + "if (!navigator.onLine && $0.$server) {"
                        + "  $0.$server.onBrowserNetworkChange(false);"
                        + "}"
                        + "if (!window.__kopdsOtelHooked) {"
                        + "  window.__kopdsOtelHooked = true;"
                        + "  window.__kopdsLastUiAction = null;"
                        + "  window.__kopdsJsErrCount = 0;"
                        + "  window.__kopdsJsErrWindowStart = Date.now();"
                        + "  const __cleanLbl = (el) => {"
                        + "    if (!el) return '';"
                        + "    const raw = (el.getAttribute && (el.getAttribute('aria-label') || el.getAttribute('title'))) || el.innerText || el.textContent || '';"
                        + "    return raw.replace(/\\s+/g, ' ').trim().slice(0, 64);"
                        + "  };"
                        + "  document.addEventListener('click', (ev) => {"
                        + "    const target = ev.target && ev.target.closest ? ev.target.closest('button, vaadin-button, vaadin-tab, vaadin-side-nav-item, a') : null;"
                        + "    if (!target) return;"
                        + "    const lbl = __cleanLbl(target);"
                        + "    if (lbl) window.__kopdsLastUiAction = { event: 'click', label: lbl, ts: Date.now() };"
                        + "  }, true);"
                        + "  const __origFetch = window.fetch;"
                        + "  if (__origFetch) {"
                        + "    window.fetch = function(input, init) {"
                        + "      try {"
                        + "        const url = typeof input === 'string' ? input : (input && input.url ? input.url : '');"
                        + "        if (url.indexOf('v-r=uidl') >= 0) {"
                        + "          init = init ? Object.assign({}, init) : {};"
                        + "          const h = new Headers(init.headers || {});"
                        + "          h.set('X-Kopds-Ui-Route', encodeURIComponent(window.location.pathname || '/'));"
                        + "          const act = window.__kopdsLastUiAction;"
                        + "          if (act && (Date.now() - act.ts) < 2500) {"
                        + "            h.set('X-Kopds-Ui-Action', encodeURIComponent(act.event + '|' + act.label));"
                        + "            window.__kopdsLastUiAction = null;"
                        + "          }"
                        + "          init.headers = h;"
                        + "        }"
                        + "      } catch (e) {}"
                        + "      return __origFetch.call(this, input, init);"
                        + "    };"
                        + "  }"
                        + "  const __origOpen = XMLHttpRequest.prototype.open;"
                        + "  const __origSend = XMLHttpRequest.prototype.send;"
                        + "  XMLHttpRequest.prototype.open = function(method, url) {"
                        + "    this.__kopdsIsUidl = (typeof url === 'string' && url.indexOf('v-r=uidl') >= 0);"
                        + "    return __origOpen.apply(this, arguments);"
                        + "  };"
                        + "  XMLHttpRequest.prototype.send = function() {"
                        + "    try {"
                        + "      if (this.__kopdsIsUidl) {"
                        + "        this.setRequestHeader('X-Kopds-Ui-Route', encodeURIComponent(window.location.pathname || '/'));"
                        + "        const act = window.__kopdsLastUiAction;"
                        + "        if (act && (Date.now() - act.ts) < 2500) {"
                        + "          this.setRequestHeader('X-Kopds-Ui-Action', encodeURIComponent(act.event + '|' + act.label));"
                        + "          window.__kopdsLastUiAction = null;"
                        + "        }"
                        + "      }"
                        + "    } catch (e) {}"
                        + "    return __origSend.apply(this, arguments);"
                        + "  };"
                        + "  const __sendJsErr = (msg, src, line) => {"
                        + "    const now = Date.now();"
                        + "    if (now - window.__kopdsJsErrWindowStart > 60000) { window.__kopdsJsErrWindowStart = now; window.__kopdsJsErrCount = 0; }"
                        + "    if (window.__kopdsJsErrCount >= 10) return;"
                        + "    window.__kopdsJsErrCount++;"
                        + "    if ($0.$server) $0.$server.reportClientJsError(String(msg || ''), String(src || ''), Number(line || 0), String(window.location.pathname || '/'));"
                        + "  };"
                        + "  window.addEventListener('error', (ev) => __sendJsErr(ev.message, ev.filename, ev.lineno));"
                        + "  window.addEventListener('unhandledrejection', (ev) => __sendJsErr(ev.reason && ev.reason.message ? ev.reason.message : ev.reason, 'promise', 0));"
                        + "}",
                getElement()
        );
    }

    @Override
    protected void onDetach(DetachEvent detachEvent) {
        if (pollRegistration != null) {
            pollRegistration.remove();
            pollRegistration = null;
        }
        if (detachEvent.getUI() != null) {
            detachEvent.getUI().setPollInterval(-1);
        }
        getElement().executeJs(
                "if (window.__kopOnOnline) window.removeEventListener('online', window.__kopOnOnline);"
                        + "if (window.__kopOnOffline) window.removeEventListener('offline', window.__kopOnOffline);"
                        + "window.__kopNetListenersAttached = false;"
        );
        super.onDetach(detachEvent);
    }

    @ClientCallable
    public void reportClientJsError(String message, String source, int line, String route) {
        String safeMsg = TelemetrySanitizer.sanitize(message, 500);
        String safeSrc = TelemetrySanitizer.sanitize(source, 200);
        String safeRoute = (route == null || route.isBlank()) ? "/" : TelemetrySanitizer.sanitize(route, 100);
        log.error("Kesalahan JavaScript di browser (route={}, {}:{}): {}", safeRoute, safeSrc, line, safeMsg);
        OtelDomainMeters meters = metersProvider.getIfAvailable();
        if (meters != null) meters.recordUiError("js_error", safeRoute);
        Tracer tracer = tracerProvider.getIfAvailable();
        if (tracer != null) {
            io.opentelemetry.api.trace.Span span = tracer.spanBuilder("ui.js_error [" + safeRoute + "]").startSpan();
            try (Scope ignored = span.makeCurrent()) {
                span.setAttribute("ui.event", "js_error");
                span.setAttribute("ui.route", safeRoute);
                span.setAttribute("kopds.js.source", safeSrc);
                span.setAttribute("kopds.js.line", line);
                span.setStatus(StatusCode.ERROR, safeMsg);
            } finally {
                span.end();
            }
        }
    }

    @ClientCallable
    public void onBrowserNetworkChange(boolean online) {
        if (!online) {
            HealthStatus offline = databaseHealthService.markDisconnected(
                    "Koneksi internet perangkat terputus. Periksa Wi-Fi atau hotspot Anda, lalu klik Coba Lagi.",
                    "Browser reported offline"
            );
            applyHealthUi(offline, true);
        } else {
            refreshHealth(true, true);
        }
    }

    private HealthStatus refreshHealth(boolean force, boolean notifyRecovery) {
        HealthStatus st = databaseHealthService.checkHealth(force);
        applyHealthUi(st, notifyRecovery);
        return st;
    }

    private void applyHealthUi(HealthStatus st, boolean notifyRecovery) {
        ConnectionState prev = this.lastKnownState;
        ConnectionState cur = st.state();
        this.lastKnownState = cur;

        if (cur == ConnectionState.CONNECTED || cur == ConnectionState.DISCONNECTED) {
            slowBannerDismissed = false;
        }

        healthIconWrap.removeAll();
        Icon badgeIcon;
        switch (cur) {
            case CONNECTED -> {
                healthBadge.setClassName("kop-badge-ok");
                badgeIcon = VaadinIcon.CHECK_CIRCLE.create();
                healthText.setText("Terhubung");
                healthBadge.getElement().setAttribute(
                        "title",
                        "Database terhubung (" + st.latencyMs() + " ms) — Klik untuk cek ulang"
                );
            }
            case SLOW -> {
                healthBadge.setClassName("kop-badge-warn");
                badgeIcon = VaadinIcon.CLOCK.create();
                healthText.setText("Lambat");
                healthBadge.getElement().setAttribute(
                        "title",
                        st.userMessage() + " — Klik untuk cek ulang"
                );
            }
            default -> {
                healthBadge.setClassName("kop-badge-err");
                badgeIcon = VaadinIcon.EXCLAMATION_CIRCLE.create();
                healthText.setText("Terputus");
                healthBadge.getElement().setAttribute(
                        "title",
                        st.userMessage() + " — Klik untuk cek ulang"
                );
            }
        }
        badgeIcon.setSize("13px");
        healthIconWrap.add(badgeIcon);

        // Non-blocking top status banner
        statusBanner.removeAll();
        if (cur == ConnectionState.DISCONNECTED) {
            statusBanner.setClassName("kop-offline-banner offline no-print");
            Icon warnIc = VaadinIcon.WARNING.create();
            warnIc.setSize("16px");
            warnIc.getStyle().set("flex-shrink", "0");
            Span msg = new Span("Koneksi internet ke database sedang terputus. Data yang sedang Anda isi di layar tetap aman — periksa Wi-Fi/hotspot lalu klik Coba Lagi.");
            HorizontalLayout left = new HorizontalLayout(warnIc, msg);
            left.setAlignItems(FlexComponent.Alignment.CENTER);
            left.setSpacing(true);

            Button retryBtn = new Button("Coba Lagi", VaadinIcon.REFRESH.create(), e -> {
                HealthStatus refreshed = refreshHealth(true, true);
                if (refreshed.state() == ConnectionState.DISCONNECTED) {
                    Notification.show(refreshed.userMessage(), 4000, Notification.Position.TOP_END)
                            .addThemeVariants(NotificationVariant.LUMO_ERROR);
                }
            });
            retryBtn.addThemeVariants(ButtonVariant.LUMO_SMALL, ButtonVariant.LUMO_ERROR);
            retryBtn.getStyle().set("margin", "0").set("flex-shrink", "0");

            statusBanner.add(left, retryBtn);
            statusBanner.setVisible(true);
        } else if (cur == ConnectionState.SLOW && !slowBannerDismissed) {
            statusBanner.setClassName("kop-offline-banner slow no-print");
            Icon clkIc = VaadinIcon.CLOCK.create();
            clkIc.setSize("15px");
            clkIc.getStyle().set("flex-shrink", "0");
            Span msg = new Span("Koneksi database sedang lambat (" + DatabaseHealthService.formatLatency(st.latencyMs())
                    + "). Mohon tunggu sejenak saat menyimpan transaksi.");
            HorizontalLayout left = new HorizontalLayout(clkIc, msg);
            left.setAlignItems(FlexComponent.Alignment.CENTER);
            left.setSpacing(true);

            Button dismissBtn = new Button(VaadinIcon.CLOSE_SMALL.create(), e -> {
                slowBannerDismissed = true;
                statusBanner.setVisible(false);
            });
            dismissBtn.addThemeVariants(ButtonVariant.LUMO_SMALL, ButtonVariant.LUMO_TERTIARY_INLINE);
            dismissBtn.getStyle().set("margin", "0").set("color", "#92400e");

            statusBanner.add(left, dismissBtn);
            statusBanner.setVisible(true);
        } else {
            LicenseState lic = licenseService.currentState();
            if (licenseService.isEnforced() && lic.status() == LicenseStatus.EXPIRING_SOON) {
                statusBanner.setClassName("kop-offline-banner slow no-print");
                Icon clkIc = VaadinIcon.KEY.create();
                clkIc.setSize("15px");
                clkIc.getStyle().set("flex-shrink", "0");
                Span msg = new Span("Peringatan lisensi: masa berlaku berakhir pada " + lic.expiresAt()
                        + ". Hubungi pengelola aplikasi untuk perpanjangan.");
                HorizontalLayout left = new HorizontalLayout(clkIc, msg);
                left.setAlignItems(FlexComponent.Alignment.CENTER);
                left.setSpacing(true);
                statusBanner.add(left);
                statusBanner.setVisible(true);
            } else {
                statusBanner.setVisible(false);
            }
        }

        if (notifyRecovery && prev == ConnectionState.DISCONNECTED && cur == ConnectionState.CONNECTED) {
            Notification.show("Koneksi database kembali terhubung. Anda dapat melanjutkan penyimpanan.",
                    4500, Notification.Position.TOP_END)
                    .addThemeVariants(NotificationVariant.LUMO_SUCCESS);
        }
    }

    private boolean checkLicenseAndSessionOnPoll(UI ui) {
        if (licenseService.isEnforced() && !licenseService.currentState().isAllowed()) {
            ui.navigate(LicenseView.class);
            return false;
        }
        var maybeUser = authContext.getAuthenticatedUser(UserDetails.class);
        if (maybeUser.isEmpty()) {
            return true;
        }
        VaadinServletRequest req = VaadinServletRequest.getCurrent();
        if (req == null) {
            return true;
        }
        HttpSession session = req.getHttpServletRequest().getSession(false);
        Object tok = session == null ? null : session.getAttribute(SingleDeviceSessionService.SESSION_TOKEN_ATTR);
        if (tok == null) {
            return true;
        }
        if (!singleDeviceSessionService.verifyAndTouch(maybeUser.get().getUsername(), String.valueOf(tok), false)) {
            try {
                session.invalidate();
            } catch (IllegalStateException ignored) {
                // already invalidated
            }
            ui.getPage().setLocation("/login?kicked=true");
            return false;
        }
        return true;
    }
}
