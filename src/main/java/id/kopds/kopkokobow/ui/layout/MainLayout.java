package id.kopds.kopkokobow.ui.layout;

import com.vaadin.flow.component.applayout.AppLayout;
import com.vaadin.flow.component.applayout.DrawerToggle;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.H1;
import com.vaadin.flow.component.html.Image;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.component.orderedlayout.FlexComponent;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.Scroller;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.sidenav.SideNav;
import com.vaadin.flow.component.sidenav.SideNavItem;
import com.vaadin.flow.router.AfterNavigationEvent;
import com.vaadin.flow.router.AfterNavigationObserver;
import com.vaadin.flow.spring.security.AuthenticationContext;
import id.kopds.kopkokobow.settings.domain.AppUser;
import id.kopds.kopkokobow.settings.domain.UserRepository;
import id.kopds.kopkokobow.settings.domain.UserRole;
import id.kopds.kopkokobow.settings.infrastructure.DatabaseConfig.DatabaseInfo;
import id.kopds.kopkokobow.ui.laporan.PembukuanLaporanView;
import id.kopds.kopkokobow.ui.layout.MainLayout;
import id.kopds.kopkokobow.ui.pengaturan.PengaturanImportView;
import id.kopds.kopkokobow.ui.workspace.MejaKerjaView;
import jakarta.annotation.security.PermitAll;
import org.springframework.security.core.userdetails.UserDetails;

@PermitAll
public class MainLayout extends AppLayout implements AfterNavigationObserver {

    private final H1 pageTitle = new H1("Beranda");
    private final transient AuthenticationContext authContext;
    private final transient UserRepository userRepository;
    private final transient DatabaseInfo databaseInfo;

    public MainLayout(AuthenticationContext authContext, UserRepository userRepository, DatabaseInfo databaseInfo) {
        this.authContext = authContext;
        this.userRepository = userRepository;
        this.databaseInfo = databaseInfo;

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

        Span dbBadge = new Span(databaseInfo.providerLabel());
        dbBadge.addClassName("kop-badge-ok");

        HorizontalLayout right = new HorizontalLayout(fiscalBadge, dbBadge);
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

        addToNavbar(header);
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
        } else {
            nav.addItem(new SideNavItem("Meja Kerja", MejaKerjaView.class, VaadinIcon.WORKPLACE.create()));
            nav.addItem(new SideNavItem("Laporan & Buku", PembukuanLaporanView.class, VaadinIcon.FILE_TEXT_O.create()));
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
            case "pengaturan" -> "Pengaturan Koperasi, Import Excel & Backup";
            case "ringkasan" -> "Ringkasan • Koperasi Dana Hidup Sejahtera (DHS)";
            default -> monitorOnly
                    ? "Meja Kerja Sekretaris • Monitor & Laporan Koperasi DHS"
                    : "Meja Kerja Bendahara • Koperasi Dana Hidup Sejahtera (DHS)";
        };
        pageTitle.setText(title);
    }
}
