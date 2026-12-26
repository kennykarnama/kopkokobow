package id.kopds.kopkokobow.ui.workspace;

import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.H3;
import com.vaadin.flow.component.html.Paragraph;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.tabs.Tab;
import com.vaadin.flow.component.tabs.Tabs;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import com.vaadin.flow.spring.security.AuthenticationContext;
import id.kopds.kopkokobow.accounting.application.AccountingService;
import id.kopds.kopkokobow.funding.application.KomparadorService;
import id.kopds.kopkokobow.lending.application.LendingService;
import id.kopds.kopkokobow.membership.application.LoketCollectionService;
import id.kopds.kopkokobow.membership.application.MembershipService;
import id.kopds.kopkokobow.reporting.application.DashboardSummaryQueryService;
import id.kopds.kopkokobow.reporting.application.DashboardSummaryQueryService.DashboardKpi;
import id.kopds.kopkokobow.reporting.application.ReportingQueryService;
import id.kopds.kopkokobow.reporting.application.ReportingQueryService.UnpaidCounts;
import id.kopds.kopkokobow.reporting.application.ShuRatService;
import id.kopds.kopkokobow.reporting.infrastructure.PdfReportWriter;
import id.kopds.kopkokobow.reporting.infrastructure.PoiExcelReportWriter;
import id.kopds.kopkokobow.reporting.infrastructure.ThermalPrinterService;
import id.kopds.kopkokobow.settings.application.PolicySettingsService;
import id.kopds.kopkokobow.settings.domain.AppUser;
import id.kopds.kopkokobow.settings.domain.UserRepository;
import id.kopds.kopkokobow.settings.domain.UserRole;
import id.kopds.kopkokobow.treasury.application.TreasuryService;
import id.kopds.kopkokobow.ui.anggota.AnggotaView;
import id.kopds.kopkokobow.ui.kas.KasKomparadorView;
import id.kopds.kopkokobow.ui.kontrol.KontrolHutangPanel;
import id.kopds.kopkokobow.ui.kontrol.KontrolWajibPanel;
import id.kopds.kopkokobow.ui.kontrol.MonitorTransaksiPanel;
import id.kopds.kopkokobow.ui.laporan.PembukuanLaporanView;
import id.kopds.kopkokobow.ui.layout.MainLayout;
import id.kopds.kopkokobow.ui.loket.LoketAnggotaView;
import id.kopds.kopkokobow.ui.pengaturan.PengaturanImportView;
import id.kopds.kopkokobow.ui.pinjaman.PinjamanView;
import jakarta.annotation.security.PermitAll;
import org.springframework.security.core.userdetails.UserDetails;

import java.time.LocalDate;

/**
 * Role-adaptive unified single-page workspace:
 * - Bendahara / Kasir / Ketua: 6 operational tabs (Loket, Kontrol Wajib, Kontrol Hutang, Pinjaman, Anggota, Pihak Ketiga & Kas).
 * - Sekretaris / Pengawas: 4 monitoring & reporting tabs (Monitor Transaksi, Kontrol Wajib, Kontrol Hutang, Laporan & Cetak).
 */
@Route(value = "", layout = MainLayout.class)
@PageTitle("Meja Kerja | Koperasi DHS")
@PermitAll
public class MejaKerjaView extends VerticalLayout {

    private static final int FISCAL_YEAR = 2026;
    private static final String[] MONTHS_FULL = {
            "Januari", "Februari", "Maret", "April", "Mei", "Juni",
            "Juli", "Agustus", "September", "Oktober", "November", "Desember"
    };

    private final transient DashboardSummaryQueryService summaryService;
    private final transient ReportingQueryService reportingService;
    private final transient PolicySettingsService policyService;
    private final transient MembershipService membershipService;
    private final transient LoketCollectionService loketService;
    private final transient LendingService lendingService;
    private final transient KomparadorService komparadorService;
    private final transient TreasuryService treasuryService;
    private final transient AccountingService accountingService;
    private final transient ShuRatService shuRatService;
    private final transient ThermalPrinterService thermalPrinterService;
    private final transient PdfReportWriter pdfWriter;
    private final transient PoiExcelReportWriter excelWriter;
    private final transient UserRepository userRepository;
    private final transient AuthenticationContext authContext;

    private final boolean monitorOnly;
    private final int refMonth;

    // Live Top Summary Elements (single slim row so main workspace starts high)
    private final Div kasChip = new Div();
    private final Span kpiKasVal = new Span("Rp 0");
    private final Div wajibChip = new Div();
    private final Span kpiWajibVal = new Span("0 Belum");
    private final Div hutangChip = new Div();
    private final Span kpiHutangVal = new Span("0 Belum");
    private final Div neracaChip = new Div();
    private final Span kpiNeracaVal = new Span("✓ Seimbang");

    private final Span wajibTabBadge = new Span();
    private final Span hutangTabBadge = new Span();

    private final Tabs tabs = new Tabs();
    private final Div tabBody = new Div();

    // Tabs & lazy-mounted panels
    private Tab tabLoket, tabWajib, tabHutang, tabPinjaman, tabAnggota, tabKas, tabMonitor, tabLaporan;
    private LoketAnggotaView loketView;
    private KontrolWajibPanel wajibPanel;
    private KontrolHutangPanel hutangPanel;
    private PinjamanView pinjamanView;
    private AnggotaView anggotaView;
    private KasKomparadorView kasView;
    private MonitorTransaksiPanel monitorPanel;
    private PembukuanLaporanView laporanView;

    public MejaKerjaView(
            DashboardSummaryQueryService summaryService,
            ReportingQueryService reportingService,
            PolicySettingsService policyService,
            MembershipService membershipService,
            LoketCollectionService loketService,
            LendingService lendingService,
            KomparadorService komparadorService,
            TreasuryService treasuryService,
            AccountingService accountingService,
            ShuRatService shuRatService,
            ThermalPrinterService thermalPrinterService,
            PdfReportWriter pdfWriter,
            PoiExcelReportWriter excelWriter,
            UserRepository userRepository,
            AuthenticationContext authContext
    ) {
        this.summaryService = summaryService;
        this.reportingService = reportingService;
        this.policyService = policyService;
        this.membershipService = membershipService;
        this.loketService = loketService;
        this.lendingService = lendingService;
        this.komparadorService = komparadorService;
        this.treasuryService = treasuryService;
        this.accountingService = accountingService;
        this.shuRatService = shuRatService;
        this.thermalPrinterService = thermalPrinterService;
        this.pdfWriter = pdfWriter;
        this.excelWriter = excelWriter;
        this.userRepository = userRepository;
        this.authContext = authContext;

        UserRole role = currentRole();
        this.monitorOnly = (role == UserRole.SEKRETARIS || role == UserRole.PENGAWAS);
        this.refMonth = (FISCAL_YEAR == LocalDate.now().getYear()) ? LocalDate.now().getMonthValue() : 12;

        addClassName("kop-page");
        setSpacing(true);
        setPadding(false);

        DashboardKpi kpi = summaryService.getKpi(FISCAL_YEAR);
        if (!monitorOnly && kpi.activeMembers() == 0) {
            add(buildEmptyDbBanner());
        }

        add(buildTopKpiStrip());

        tabs.setWidthFull();
        tabs.addClassName("no-print");
        tabBody.setWidthFull();

        wajibTabBadge.addClassName("kop-tab-badge-err");
        hutangTabBadge.addClassName("kop-tab-badge-err");

        if (monitorOnly) {
            setupSekretarisTabs();
        } else {
            setupBendaharaTabs();
        }

        tabs.addSelectedChangeListener(e -> showTab(e.getSelectedTab(), false));

        add(tabs, tabBody);
        refreshKpisAndBadges();
        showTab(tabs.getSelectedTab(), false);
    }

    private Div buildEmptyDbBanner() {
        Div banner = new Div();
        banner.addClassName("kop-banner-cta");
        Div text = new Div();
        H3 h = new H3("Database masih kosong — Siap Import Data Excel 2026");
        h.getStyle().set("margin", "0 0 0.25rem 0").set("color", "var(--kop-primary)");
        Paragraph p = new Paragraph("Buka menu Pengaturan untuk memuat anggota, saldo simpanan, pinjaman aktif, dan Komparador dari file Excel asli.");
        p.getStyle().set("margin", "0").set("font-size", "0.85rem").set("color", "#1e40af");
        text.add(h, p);
        Button goBtn = new Button("Buka Import Excel", VaadinIcon.UPLOAD.create(),
                e -> getUI().ifPresent(ui -> ui.navigate(PengaturanImportView.class)));
        goBtn.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        banner.add(text, goBtn);
        return banner;
    }

    private Div buildTopKpiStrip() {
        String monthLabel = MONTHS_FULL[refMonth - 1];

        Div bar = new Div();
        bar.addClassName("kop-summary-bar");

        // 1. Kas & Bank BRI
        kasChip.addClassName("kop-summary-chip");
        Span kLbl = new Span("Kas & Bank BRI:");
        kLbl.addClassName("kop-summary-chip-label");
        kpiKasVal.addClassName("kop-summary-chip-val");
        kasChip.add(kLbl, kpiKasVal);

        // 2. Kontrol Wajib unpaid shortcut chip
        wajibChip.addClassNames("kop-summary-chip", "kop-kpi-clickable");
        Span wLbl = new Span("Wajib " + monthLabel + ":");
        wLbl.addClassName("kop-summary-chip-label");
        kpiWajibVal.addClassName("kop-summary-chip-val");
        wajibChip.add(wLbl, kpiWajibVal);
        wajibChip.getElement().setAttribute("title", "Klik untuk melihat anggota yang belum bayar Simpanan Wajib");
        wajibChip.addClickListener(e -> {
            tabs.setSelectedTab(tabWajib);
            showTab(tabWajib, true);
        });

        // 3. Kontrol Hutang unpaid shortcut chip
        hutangChip.addClassNames("kop-summary-chip", "kop-kpi-clickable");
        Span hLbl = new Span("Hutang " + monthLabel + ":");
        hLbl.addClassName("kop-summary-chip-label");
        kpiHutangVal.addClassName("kop-summary-chip-val");
        hutangChip.add(hLbl, kpiHutangVal);
        hutangChip.getElement().setAttribute("title", "Klik untuk melihat peminjam yang belum bayar angsuran");
        hutangChip.addClickListener(e -> {
            tabs.setSelectedTab(tabHutang);
            showTab(tabHutang, true);
        });

        // 4. Neraca status chip (pushed right on wide screens)
        neracaChip.addClassName("kop-summary-chip");
        neracaChip.getStyle().set("margin-left", "auto");
        Span nLbl = new Span("Neraca:");
        nLbl.addClassName("kop-summary-chip-label");
        kpiNeracaVal.addClassName("kop-summary-chip-val");
        neracaChip.add(nLbl, kpiNeracaVal);

        bar.add(kasChip, wajibChip, hutangChip, neracaChip);
        return bar;
    }

    private void setupBendaharaTabs() {
        tabLoket = new Tab(VaadinIcon.MONEY_DEPOSIT.create(), new Span("Loket Bayar"));
        tabWajib = new Tab(VaadinIcon.CHECK_SQUARE_O.create(), new Span("Kontrol Wajib"), wajibTabBadge);
        tabHutang = new Tab(VaadinIcon.CALENDAR_CLOCK.create(), new Span("Kontrol Hutang"), hutangTabBadge);
        tabPinjaman = new Tab(VaadinIcon.HANDSHAKE.create(), new Span("Pinjaman"));
        tabAnggota = new Tab(VaadinIcon.USER_CARD.create(), new Span("Anggota"));
        tabKas = new Tab(VaadinIcon.WALLET.create(), new Span("Pihak Ketiga & Kas"));

        tabs.add(tabLoket, tabWajib, tabHutang, tabPinjaman, tabAnggota, tabKas);
        tabs.setSelectedTab(tabLoket);
    }

    private void setupSekretarisTabs() {
        tabMonitor = new Tab(VaadinIcon.EYE.create(), new Span("Monitor Transaksi"));
        tabWajib = new Tab(VaadinIcon.CHECK_SQUARE_O.create(), new Span("Kontrol Wajib"), wajibTabBadge);
        tabHutang = new Tab(VaadinIcon.CALENDAR_CLOCK.create(), new Span("Kontrol Hutang"), hutangTabBadge);
        tabLaporan = new Tab(VaadinIcon.FILE_TEXT_O.create(), new Span("Laporan & Cetak"));

        tabs.add(tabMonitor, tabWajib, tabHutang, tabLaporan);
        tabs.setSelectedTab(tabMonitor);
    }

    private void showTab(Tab selected, boolean filterUnpaid) {
        tabBody.removeAll();
        if (selected == null) return;

        if (selected == tabLoket) {
            if (loketView == null) {
                loketView = new LoketAnggotaView(
                        membershipService, loketService, thermalPrinterService, pdfWriter, authContext
                );
                loketView.enableEmbeddedMode(this::refreshKpisAndBadges);
            }
            tabBody.add(loketView);
        } else if (selected == tabWajib) {
            if (wajibPanel == null) {
                wajibPanel = new KontrolWajibPanel(
                        reportingService, policyService, pdfWriter, excelWriter,
                        monitorOnly,
                        monitorOnly ? null : this::jumpToLoketMember,
                        this::refreshKpisAndBadges
                );
            } else {
                wajibPanel.refresh();
            }
            if (filterUnpaid) {
                wajibPanel.filterToUnpaidRefMonth();
            }
            tabBody.add(wajibPanel);
        } else if (selected == tabHutang) {
            if (hutangPanel == null) {
                hutangPanel = new KontrolHutangPanel(
                        reportingService, pdfWriter, excelWriter,
                        monitorOnly,
                        monitorOnly ? null : this::jumpToLoketMember,
                        this::refreshKpisAndBadges
                );
            } else {
                hutangPanel.refresh();
            }
            if (filterUnpaid) {
                hutangPanel.filterToUnpaidRefMonth();
            }
            tabBody.add(hutangPanel);
        } else if (selected == tabPinjaman) {
            if (pinjamanView == null) {
                pinjamanView = new PinjamanView(
                        lendingService, membershipService, policyService,
                        thermalPrinterService, pdfWriter, userRepository, authContext
                );
                pinjamanView.enableEmbeddedMode(this::jumpToLoketMember, this::refreshKpisAndBadges);
            }
            tabBody.add(pinjamanView);
        } else if (selected == tabAnggota) {
            if (anggotaView == null) {
                anggotaView = new AnggotaView(membershipService, policyService, authContext);
                anggotaView.enableEmbeddedMode(
                        this::jumpToLoketMember,
                        this::jumpToPinjamanMember,
                        this::refreshKpisAndBadges
                );
            }
            tabBody.add(anggotaView);
        } else if (selected == tabKas) {
            if (kasView == null) {
                kasView = new KasKomparadorView(
                        komparadorService, treasuryService, policyService, userRepository, authContext, pdfWriter
                );
                kasView.enableEmbeddedMode(this::refreshKpisAndBadges);
            } else {
                kasView.refreshData();
            }
            tabBody.add(kasView);
        } else if (selected == tabMonitor) {
            if (monitorPanel == null) {
                monitorPanel = new MonitorTransaksiPanel(reportingService, pdfWriter, excelWriter);
            } else {
                monitorPanel.refresh();
            }
            tabBody.add(monitorPanel);
        } else if (selected == tabLaporan) {
            if (laporanView == null) {
                laporanView = new PembukuanLaporanView(
                        accountingService, reportingService, shuRatService,
                        excelWriter, pdfWriter, userRepository, authContext
                );
                laporanView.enableEmbeddedMode();
            }
            tabBody.add(laporanView);
        }
    }

    private void jumpToLoketMember(int noAnggota) {
        tabs.setSelectedTab(tabLoket);
        showTab(tabLoket, false);
        if (loketView != null) {
            loketView.selectMemberByNo(noAnggota);
        }
    }

    private void jumpToPinjamanMember(int noAnggota) {
        tabs.setSelectedTab(tabPinjaman);
        showTab(tabPinjaman, false);
        if (pinjamanView != null) {
            pinjamanView.selectMemberByNo(noAnggota);
        }
    }

    private void refreshKpisAndBadges() {
        DashboardKpi kpi = summaryService.getKpi(FISCAL_YEAR);
        kpiKasVal.setText(kpi.totalKasBank().formatRupiah());
        kasChip.getElement().setAttribute("title",
                "Kas Tunai: " + kpi.kasTunai().formatRupiah() + " • Bank BRI: " + kpi.bankBri().formatRupiah());

        kpiNeracaVal.setText(kpi.neracaBalanced() ? "✓ Seimbang" : "Selisih " + kpi.neracaSelisih().formatRupiah());
        kpiNeracaVal.getStyle().set("color", kpi.neracaBalanced() ? "#15803d" : "#b91c1c");
        neracaChip.setClassName(kpi.neracaBalanced()
                ? "kop-summary-chip kop-summary-chip-ok"
                : "kop-summary-chip kop-summary-chip-alert");
        neracaChip.getStyle().set("margin-left", "auto");

        UnpaidCounts uc = reportingService.getUnpaidCounts(FISCAL_YEAR, refMonth);

        // Wajib chip & tab badge
        int wUnpaid = uc.wajibUnpaidRefMonth();
        kpiWajibVal.setText(wUnpaid > 0 ? wUnpaid + " belum" : "✓ Semua lunas");
        kpiWajibVal.getStyle().set("color", wUnpaid > 0 ? "#b91c1c" : "#15803d");
        wajibChip.setClassName(wUnpaid > 0
                ? "kop-summary-chip kop-summary-chip-alert kop-kpi-clickable"
                : "kop-summary-chip kop-summary-chip-ok kop-kpi-clickable");
        wajibTabBadge.setText(String.valueOf(wUnpaid));
        wajibTabBadge.setVisible(wUnpaid > 0);

        // Hutang chip & tab badge
        int hUnpaid = uc.hutangUnpaidRefMonth();
        kpiHutangVal.setText(hUnpaid > 0 ? hUnpaid + " belum" : "✓ Semua lancar");
        kpiHutangVal.getStyle().set("color", hUnpaid > 0 ? "#b91c1c" : "#15803d");
        hutangChip.setClassName(hUnpaid > 0
                ? "kop-summary-chip kop-summary-chip-alert kop-kpi-clickable"
                : "kop-summary-chip kop-summary-chip-ok kop-kpi-clickable");
        hutangTabBadge.setText(String.valueOf(hUnpaid));
        hutangTabBadge.setVisible(hUnpaid > 0);
    }

    private UserRole currentRole() {
        var maybe = authContext.getAuthenticatedUser(UserDetails.class);
        if (maybe.isEmpty()) return UserRole.KASIR;
        AppUser u = userRepository.findByUsername(maybe.get().getUsername()).orElse(null);
        return u == null ? UserRole.KASIR : u.role();
    }
}
