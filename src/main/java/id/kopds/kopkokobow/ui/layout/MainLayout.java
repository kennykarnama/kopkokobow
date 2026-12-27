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
import com.vaadin.flow.shared.Registration;
import com.vaadin.flow.spring.security.AuthenticationContext;
import id.kopds.kopkokobow.settings.domain.AppUser;
import id.kopds.kopkokobow.settings.domain.UserRepository;
import id.kopds.kopkokobow.settings.domain.UserRole;
import id.kopds.kopkokobow.settings.infrastructure.DatabaseHealthService;
import id.kopds.kopkokobow.settings.infrastructure.DatabaseHealthService.ConnectionState;
import id.kopds.kopkokobow.settings.infrastructure.DatabaseHealthService.HealthStatus;
import id.kopds.kopkokobow.ui.audit.AuditTrailView;
import id.kopds.kopkokobow.ui.laporan.PembukuanLaporanView;
import id.kopds.kopkokobow.ui.layout.MainLayout;
import id.kopds.kopkokobow.ui.pengaturan.PengaturanImportView;
import id.kopds.kopkokobow.ui.workspace.MejaKerjaView;
import jakarta.annotation.security.PermitAll;
import org.springframework.security.core.userdetails.UserDetails;

@PermitAll
public class MainLayout extends AppLayout implements AfterNavigationObserver {

    private final H1 pageTitle = new H1("Beranda");
    private final Div healthBadge = new Div();
    private final Span healthIconWrap = new Span();
    private final Span healthText = new Span();
    private final Div statusBanner = new Div();
    private final transient AuthenticationContext authContext;
    private final transient UserRepository userRepository;
    private final transient DatabaseHealthService databaseHealthService;

    private ConnectionState lastKnownState;
    private boolean slowBannerDismissed = false;
    private Registration pollRegistration;

    public MainLayout(
            AuthenticationContext authContext,
            UserRepository userRepository,
            DatabaseHealthService databaseHealthService
    ) {
        this.authContext = authContext;
        this.userRepository = userRepository;
        this.databaseHealthService = databaseHealthService;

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

        Div footer = new Div();
        footer.addClassName("kop-sidebar-footer");
        String userLabel = "Pengguna";
        String roleLabel = "";
        var maybeUser = authContext.getAuthenticatedUser(UserDetails.class);
        if (maybeUser.isPresent()) {
            String username = maybeUser.get().getUsername();
            AppUser appUser = userRepository.findByUsername(username).orElse(null);
            if (appUser != null) {
                userLabel = appUser.fullName();
                roleLabel = appUser.role().displayName();
            } else {
                userLabel = username;
            }
        }

        Div nameEl = new Div(userLabel);
        nameEl.getStyle().set("font-weight", "600").set("color", "var(--kop-text)");
        Div roleEl = new Div(roleLabel);
        roleEl.getStyle().set("font-size", "0.72rem").set("color", "var(--kop-muted)").set("margin-bottom", "0.55rem");

        Button logoutBtn = new Button("Keluar Akun", VaadinIcon.SIGN_OUT.create(), e -> authContext.logout());
        logoutBtn.addThemeVariants(ButtonVariant.LUMO_SMALL, ButtonVariant.LUMO_TERTIARY);
        logoutBtn.setWidthFull();
        footer.add(nameEl, roleEl, logoutBtn);

        VerticalLayout drawerContent = new VerticalLayout(brand, scroller, footer);
        drawerContent.setPadding(false);
        drawerContent.setSpacing(false);
        drawerContent.setSizeFull();
        drawerContent.getStyle().set("background", "#ffffff");
        drawerContent.expand(scroller);

        addToDrawer(drawerContent);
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
        pollRegistration = attachEvent.getUI().addPollListener(e -> refreshHealth(true, true));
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
            statusBanner.setVisible(false);
        }

        if (notifyRecovery && prev == ConnectionState.DISCONNECTED && cur == ConnectionState.CONNECTED) {
            Notification.show("Koneksi database kembali terhubung. Anda dapat melanjutkan penyimpanan.",
                    4500, Notification.Position.TOP_END)
                    .addThemeVariants(NotificationVariant.LUMO_SUCCESS);
        }
    }
}
