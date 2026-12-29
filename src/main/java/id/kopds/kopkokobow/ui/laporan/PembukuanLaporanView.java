package id.kopds.kopkokobow.ui.laporan;

import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.checkbox.Checkbox;
import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.component.datepicker.DatePicker;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.grid.ColumnTextAlign;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.grid.GridVariant;
import com.vaadin.flow.component.html.Anchor;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.H3;
import com.vaadin.flow.component.html.Paragraph;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.notification.NotificationVariant;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.tabs.Tab;
import com.vaadin.flow.component.tabs.Tabs;
import com.vaadin.flow.component.textfield.IntegerField;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.data.value.ValueChangeMode;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import com.vaadin.flow.server.streams.DownloadHandler;
import com.vaadin.flow.spring.security.AuthenticationContext;
import id.kopds.kopkokobow.accounting.application.AccountingService;
import id.kopds.kopkokobow.accounting.application.AuditLogService;
import id.kopds.kopkokobow.accounting.application.TransactionAttachmentService;
import id.kopds.kopkokobow.accounting.application.AccountingService.AccountLine;
import id.kopds.kopkokobow.accounting.application.AccountingService.NeracaSnapshot;
import id.kopds.kopkokobow.accounting.application.AccountingService.PhuSnapshot;
import id.kopds.kopkokobow.accounting.domain.JournalEntry;
import id.kopds.kopkokobow.reporting.application.MonthlyHandoverBundleService;
import id.kopds.kopkokobow.reporting.application.PeriodGovernanceService;
import id.kopds.kopkokobow.reporting.application.ReportingQueryService;
import id.kopds.kopkokobow.reporting.application.ShuRatService;
import id.kopds.kopkokobow.reporting.application.ShuRatService.ShuCloseResult;
import id.kopds.kopkokobow.reporting.application.ShuRatService.YearEndProvisionPreview;
import id.kopds.kopkokobow.reporting.application.ShuRatService.YearEndProvisionResult;
import id.kopds.kopkokobow.reporting.domain.LaporanPosisiKeuanganSnapshot;
import id.kopds.kopkokobow.reporting.domain.LaporanPosisiKeuanganSnapshot.LpkRow;
import id.kopds.kopkokobow.reporting.domain.NeracaLajurReport;
import id.kopds.kopkokobow.reporting.domain.NeracaLajurReport.NeracaLajurRow;
import id.kopds.kopkokobow.reporting.domain.NominatifKomparadorRow;
import id.kopds.kopkokobow.reporting.domain.PeriodDriftStatus;
import id.kopds.kopkokobow.reporting.domain.PeriodSnapshotSummary;
import id.kopds.kopkokobow.reporting.domain.AccountLedgerItem;
import id.kopds.kopkokobow.reporting.domain.BuktiPenerimaanKasReport;
import id.kopds.kopkokobow.reporting.domain.BuktiPenerimaanKasRow;
import id.kopds.kopkokobow.reporting.domain.DaftarPeminjamReport;
import id.kopds.kopkokobow.reporting.domain.DaftarPeminjamRow;
import id.kopds.kopkokobow.reporting.domain.KomparadorAgreementData;
import id.kopds.kopkokobow.reporting.domain.KontrolIuranRow;
import id.kopds.kopkokobow.reporting.domain.MemberShuShare;
import id.kopds.kopkokobow.reporting.domain.MonthlyAttachmentItem;
import id.kopds.kopkokobow.reporting.domain.MonthlyBundleOptions;
import id.kopds.kopkokobow.reporting.domain.MonthlyBundlePreview;
import id.kopds.kopkokobow.reporting.domain.NominatifSimpananRow;
import id.kopds.kopkokobow.reporting.domain.NominatifUtangRow;
import id.kopds.kopkokobow.reporting.domain.ShuAllocationPlan;
import id.kopds.kopkokobow.reporting.domain.TabelarisRow;
import id.kopds.kopkokobow.reporting.infrastructure.PdfReportWriter;
import id.kopds.kopkokobow.reporting.infrastructure.PoiExcelReportWriter;
import id.kopds.kopkokobow.settings.domain.AppUser;
import id.kopds.kopkokobow.settings.domain.UserRepository;
import id.kopds.kopkokobow.settings.domain.UserRole;
import id.kopds.kopkokobow.shared.domain.DomainException;
import id.kopds.kopkokobow.shared.domain.Money;
import id.kopds.kopkokobow.ui.components.BundelBulananPanel;
import id.kopds.kopkokobow.ui.components.PaginationBar;
import id.kopds.kopkokobow.ui.kontrol.MonitorTransaksiPanel;
import id.kopds.kopkokobow.ui.layout.MainLayout;
import jakarta.annotation.security.PermitAll;
import org.springframework.security.core.userdetails.UserDetails;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;

@Route(value = "laporan", layout = MainLayout.class)
@PageTitle("Pembukuan & Laporan | Koperasi DHS")
@PermitAll
public class PembukuanLaporanView extends VerticalLayout {

    private static final String XLSX_MIME = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
    private static final String PDF_MIME = "application/pdf";
    private static final String[] MONTH_NAMES = {
            "Semua Bulan", "Januari", "Februari", "Maret", "April", "Mei", "Juni",
            "Juli", "Agustus", "September", "Oktober", "November", "Desember"
    };
    private static final String[] MONTH_SHORT = {"Jan", "Feb", "Mar", "Apr", "Mei", "Jun", "Jul", "Agu", "Sep", "Okt", "Nov", "Des"};

    private final transient AccountingService accountingService;
    private final transient AuditLogService auditLogService;
    private final transient TransactionAttachmentService attachmentService;
    private final transient MonthlyHandoverBundleService bundleService;
    private final transient PeriodGovernanceService governanceService;
    private final transient ReportingQueryService reportingService;
    private final transient ShuRatService shuRatService;
    private final transient PoiExcelReportWriter excelWriter;
    private final transient PdfReportWriter pdfWriter;
    private final transient UserRepository userRepository;
    private final transient AuthenticationContext authContext;

    private final ComboBox<Integer> yearCombo = new ComboBox<>("Tahun Buku");
    private final ComboBox<String> monthCombo = new ComboBox<>("Filter Bulan");

    private final Div subPillBar = new Div();
    private final Div panelPhuNeraca = new Div();
    private final Div panelBundel = new Div();
    private final Div panelTabelaris = new Div();
    private final Div panelSimpanan = new Div();
    private final Div panelUtang = new Div();
    private final Div panelKomparador = new Div();
    private final Div panelKontrol = new Div();
    private final Div panelShu = new Div();
    private final Div panelNeracaLajur = new Div();
    private final Div panelBuktiKas = new Div();
    private final Div panelDaftarPeminjam = new Div();
    private final Div panelMonitor = new Div();

    private Tab tabBulanan;
    private Tab tabNominatif;
    private Tab tabKeuangan;
    private Tabs tabs;

    private String bulananSub = "BUNDEL";
    private String nominatifSub = "SIMPANAN";
    private String keuanganSub = "PHU";
    private boolean tabelarisMasuk = true;
    private Integer tabelarisSnapshotVersion = null;

    public PembukuanLaporanView(
            AccountingService accountingService,
            AuditLogService auditLogService,
            TransactionAttachmentService attachmentService,
            MonthlyHandoverBundleService bundleService,
            PeriodGovernanceService governanceService,
            ReportingQueryService reportingService,
            ShuRatService shuRatService,
            PoiExcelReportWriter excelWriter,
            PdfReportWriter pdfWriter,
            UserRepository userRepository,
            AuthenticationContext authContext
    ) {
        this.accountingService = accountingService;
        this.auditLogService = auditLogService;
        this.attachmentService = attachmentService;
        this.bundleService = bundleService;
        this.governanceService = governanceService;
        this.reportingService = reportingService;
        this.shuRatService = shuRatService;
        this.excelWriter = excelWriter;
        this.pdfWriter = pdfWriter;
        this.userRepository = userRepository;
        this.authContext = authContext;

        addClassName("kop-page");
        setSpacing(true);
        setPadding(false);

        add(buildTopFilterBar());

        tabBulanan = new Tab(VaadinIcon.ARCHIVE.create(), new Span("Laporan Bulanan"));
        tabNominatif = new Tab(VaadinIcon.CLIPBOARD_TEXT.create(), new Span("Nominatif & Kontrol"));
        tabKeuangan = new Tab(VaadinIcon.SCALE.create(), new Span("Keuangan & RAT"));

        tabs = new Tabs(tabBulanan, tabNominatif, tabKeuangan);
        tabs.setWidthFull();
        tabs.addClassName("no-print");
        subPillBar.addClassNames("kop-pill-bar", "no-print");

        for (Div p : new Div[]{panelPhuNeraca, panelNeracaLajur, panelBundel, panelTabelaris, panelSimpanan, panelUtang, panelKomparador, panelKontrol, panelBuktiKas, panelDaftarPeminjam, panelMonitor, panelShu}) {
            p.setWidthFull();
            p.setVisible(false);
        }

        tabs.addSelectedChangeListener(e -> refreshActiveTab());

        add(tabs, subPillBar, panelPhuNeraca, panelNeracaLajur, panelBundel, panelTabelaris, panelSimpanan, panelUtang, panelKomparador, panelKontrol, panelBuktiKas, panelDaftarPeminjam, panelMonitor, panelShu);

        refreshActiveTab();
    }

    public void enableEmbeddedMode() {
        removeClassName("kop-page");
    }

    private Div buildTopFilterBar() {
        Div bar = new Div();
        bar.addClassName("kop-card");
        bar.addClassName("no-print");
        bar.setWidthFull();
        bar.getStyle().set("padding", "0.85rem 1.15rem");

        List<Integer> years = reportingService.listFiscalYears();
        yearCombo.setItems(years);
        yearCombo.setValue(years.contains(2026) ? 2026 : years.getFirst());
        yearCombo.setWidth("130px");
        yearCombo.addValueChangeListener(e -> refreshActiveTab());

        monthCombo.setItems(MONTH_NAMES);
        monthCombo.setValue("Semua Bulan");
        monthCombo.setWidth("175px");
        monthCombo.addValueChangeListener(e -> refreshActiveTab());

        HorizontalLayout row = new HorizontalLayout(yearCombo, monthCombo);
        row.setWidthFull();
        row.setSpacing(true);
        row.setAlignItems(Alignment.END);
        row.getStyle().set("flex-wrap", "wrap").set("row-gap", "0.5rem");
        bar.add(row);
        return bar;
    }

    private int selectedYear() {
        return yearCombo.getValue() == null ? 2026 : yearCombo.getValue();
    }

    private Integer selectedMonth() {
        String val = monthCombo.getValue();
        if (val == null || "Semua Bulan".equals(val)) return null;
        for (int i = 1; i < MONTH_NAMES.length; i++) {
            if (MONTH_NAMES[i].equals(val)) return i;
        }
        return null;
    }

    private void refreshActiveTab() {
        for (Div p : new Div[]{panelPhuNeraca, panelNeracaLajur, panelBundel, panelTabelaris, panelSimpanan, panelUtang, panelKomparador, panelKontrol, panelBuktiKas, panelDaftarPeminjam, panelMonitor, panelShu}) {
            p.setVisible(false);
        }
        subPillBar.removeAll();

        Tab sel = tabs.getSelectedTab();
        if (sel == tabBulanan) {
            addSubPill("Bundel Serah Terima", "BUNDEL", bulananSub, v -> { bulananSub = v; refreshActiveTab(); });
            addSubPill("Bukti Penerimaan Kas", "BPK", bulananSub, v -> { bulananSub = v; refreshActiveTab(); });
            addSubPill("Daftar Peminjam", "DP", bulananSub, v -> { bulananSub = v; refreshActiveTab(); });
            addSubPill("Tabelaris Kas", "TABELARIS", bulananSub, v -> { bulananSub = v; refreshActiveTab(); });
            switch (bulananSub) {
                case "BPK" -> { panelBuktiKas.setVisible(true); renderBuktiPenerimaanKas(); }
                case "DP" -> { panelDaftarPeminjam.setVisible(true); renderDaftarPeminjam(); }
                case "TABELARIS" -> { panelTabelaris.setVisible(true); renderTabelaris(); }
                default -> { panelBundel.setVisible(true); renderBundelBulanan(); }
            }
        } else if (sel == tabNominatif) {
            addSubPill("Nominatif Simpanan (1771-V)", "SIMPANAN", nominatifSub, v -> { nominatifSub = v; refreshActiveTab(); });
            addSubPill("Nominatif Utang", "UTANG", nominatifSub, v -> { nominatifSub = v; refreshActiveTab(); });
            addSubPill("Nominatif Pihak III", "KOMPARADOR", nominatifSub, v -> { nominatifSub = v; refreshActiveTab(); });
            addSubPill("Kontrol Iuran 12 Bln", "KONTROL", nominatifSub, v -> { nominatifSub = v; refreshActiveTab(); });
            addSubPill("Monitor Transaksi", "MONITOR", nominatifSub, v -> { nominatifSub = v; refreshActiveTab(); });
            switch (nominatifSub) {
                case "UTANG" -> { panelUtang.setVisible(true); renderNominatifUtang(); }
                case "KOMPARADOR" -> { panelKomparador.setVisible(true); renderNominatifKomparador(); }
                case "KONTROL" -> { panelKontrol.setVisible(true); renderKontrolIuran(); }
                case "MONITOR" -> { panelMonitor.setVisible(true); renderMonitorTransaksi(); }
                default -> { panelSimpanan.setVisible(true); renderNominatifSimpanan(); }
            }
        } else {
            addSubPill("PHU & Neraca", "PHU", keuanganSub, v -> { keuanganSub = v; refreshActiveTab(); });
            addSubPill("Neraca Lajur (10 Kolom)", "LAJUR", keuanganSub, v -> { keuanganSub = v; refreshActiveTab(); });
            addSubPill("SHU RAT & Tutup Buku", "SHU", keuanganSub, v -> { keuanganSub = v; refreshActiveTab(); });
            switch (keuanganSub) {
                case "LAJUR" -> { panelNeracaLajur.setVisible(true); renderNeracaLajur(); }
                case "SHU" -> { panelShu.setVisible(true); renderShuRat(); }
                default -> { panelPhuNeraca.setVisible(true); renderPhuNeraca(); }
            }
        }
    }

    private void addSubPill(String label, String key, String current, java.util.function.Consumer<String> onSelect) {
        Button b = new Button(label, e -> onSelect.accept(key));
        boolean active = key.equals(current);
        b.addThemeVariants(ButtonVariant.LUMO_SMALL, active ? ButtonVariant.LUMO_PRIMARY : ButtonVariant.LUMO_TERTIARY);
        b.getStyle().set("margin", "0");
        subPillBar.add(b);
    }

    private void renderBundelBulanan() {
        panelBundel.removeAll();
        Div card = new Div();
        card.addClassName("kop-card");
        card.setWidthFull();
        H3 title = new H3("Bundel Laporan Bulanan (Siap Cetak & Serah Terima)");
        title.getStyle().set("margin", "0 0 0.25rem 0");
        Paragraph sub = new Paragraph("Satu file PDF berisi Cover resmi, Bukti Penerimaan Kas, Daftar Peminjam, Tabelaris Kas Masuk/Keluar, Perjanjian Pihak Ketiga (jika ada), serta seluruh foto nota (1 foto per A4) & bukti PDF.");
        sub.getStyle().set("font-size", "0.82rem").set("color", "var(--kop-muted)").set("margin", "0 0 0.85rem 0");
        int fy = selectedYear();
        int m = selectedMonth() != null ? selectedMonth() : LocalDate.now().getMonthValue();
        card.add(title, sub, new BundelBulananPanel(
                bundleService, reportingService, governanceService, canClose(), currentActor(), fy, m));
        panelBundel.add(card);
    }

    private void renderMonitorTransaksi() {
        panelMonitor.removeAll();
        panelMonitor.add(new MonitorTransaksiPanel(
                reportingService, pdfWriter, excelWriter, attachmentService, governanceService, auditLogService,
                canEditAttachments(), currentActor()
        ));
    }

    private boolean canEditAttachments() {
        var maybe = authContext.getAuthenticatedUser(UserDetails.class);
        if (maybe.isEmpty()) return false;
        AppUser u = userRepository.findByUsername(maybe.get().getUsername()).orElse(null);
        return u != null && (u.role() == UserRole.BENDAHARA || u.role() == UserRole.KETUA || u.role() == UserRole.KASIR);
    }

    // ==================== TAB 1: PHU & NERACA ====================

    private void renderPhuNeraca() {
        panelPhuNeraca.removeAll();
        int fy = selectedYear();
        PhuSnapshot phu = accountingService.getPhuSnapshot(fy);
        NeracaSnapshot neraca = accountingService.getNeracaSnapshot(fy);
        LaporanPosisiKeuanganSnapshot lpk = reportingService.getLaporanPosisiKeuangan(fy);

        // Card 1: PHU (Laba Rugi)
        Div phuCard = new Div();
        phuCard.addClassName("kop-card");
        phuCard.setWidthFull();
        phuCard.getStyle().set("margin-bottom", "1rem");

        HorizontalLayout phuHdr = new HorizontalLayout();
        phuHdr.setWidthFull();
        phuHdr.setAlignItems(Alignment.CENTER);
        H3 phuTitle = new H3("PHU (Perhitungan Hasil Usaha / Laba Rugi) — TA " + fy);
        phuTitle.getStyle().set("margin", "0");
        Anchor dlPhu = excelDownloadLink(
                "Export Excel (PHU & Neraca)",
                "phu-neraca-" + fy + ".xlsx",
                () -> excelWriter.exportPhuNeraca(fy, phu, neraca, lpk)
        );
        Anchor dlPhuPdf = pdfDownloadLink(
                "Export PDF",
                "phu-neraca-" + fy + ".pdf",
                () -> pdfWriter.exportPhuNeraca(fy, phu, neraca, lpk)
        );
        HorizontalLayout phuBtns = new HorizontalLayout(dlPhuPdf, dlPhu);
        phuBtns.setSpacing(true);
        phuBtns.getStyle().set("flex-wrap", "wrap");
        phuHdr.add(phuTitle, phuBtns);
        phuHdr.expand(phuTitle);

        Div phuGridWrap = new Div();
        phuGridWrap.addClassName("kop-section-grid");
        phuGridWrap.getStyle().set("margin-top", "0.75rem");

        Grid<AccountLine> revGrid = createClickableAccountGrid(fy, phu.revenues(), "190px");
        Grid<AccountLine> expGrid = createClickableAccountGrid(fy, phu.expenses(), "190px");
        phuGridWrap.add(
                labeledGridBox("Pendapatan", revGrid, "Total Pendapatan", phu.totalPendapatan().formatRupiah()),
                labeledGridBox("Beban & Pajak", expGrid, "Total Beban", phu.totalBeban().formatRupiah())
        );

        Div shuStrip = totalLine("SHU Tahun Berjalan (" + fy + ")", phu.shuBersih().formatRupiah());
        shuStrip.getStyle().set("background", "var(--kop-primary-soft)").set("color", "var(--kop-primary)").set("margin-top", "0.65rem");
        phuCard.add(phuHdr, phuGridWrap, shuStrip);

        // Card 2: Neraca
        Div neracaCard = new Div();
        neracaCard.addClassName("kop-card");
        neracaCard.setWidthFull();
        neracaCard.getStyle().set("margin-bottom", "1rem");

        HorizontalLayout nHdr = new HorizontalLayout();
        nHdr.setWidthFull();
        nHdr.setAlignItems(Alignment.CENTER);
        H3 nTitle = new H3("Laporan Posisi Keuangan (Neraca Resmi I–VI) — TA " + fy);
        nTitle.getStyle().set("margin", "0");
        Span badge = new Span(lpk.balanced()
                ? "SEIMBANG • Selisih " + lpk.selisih().formatRupiah()
                : "TIDAK SEIMBANG • Selisih " + lpk.selisih().formatRupiah());
        badge.addClassName(lpk.balanced() ? "kop-badge-ok" : "kop-badge-err");
        nHdr.add(nTitle, badge);
        nHdr.expand(nTitle);

        Paragraph hint = new Paragraph("Format resmi perbandingan 2 tahun (" + lpk.currentLabel() + " vs " + lpk.priorLabel() + "). Klik baris akun untuk melihat buku besar (drill-down jurnal).");
        hint.getStyle().set("color", "var(--kop-muted)").set("font-size", "0.8rem").set("margin", "0.3rem 0 0.7rem 0");

        Div gridWrap = new Div();
        gridWrap.addClassName("kop-section-grid");

        gridWrap.add(
                labeledGridBox("Aktiva (I–III)", createLpkGrid(fy, lpk.aktivaRows(), lpk.currentLabel(), lpk.priorLabel(), "340px"),
                        "Jumlah Total Aktiva", lpk.totalAktiva().formatRupiah()),
                labeledGridBox("Pasiva (IV–VI: Kewajiban & Kekayaan Bersih)", createLpkGrid(fy, lpk.pasivaRows(), lpk.currentLabel(), lpk.priorLabel(), "480px"),
                        "Jumlah Total Pasiva", lpk.totalPasiva().formatRupiah())
        );
        Div memoLine = totalLine("Memo: Nilai Penyusutan Barang (" + lpk.nilaiPenyusutanMemo().formatRupiah() + ") • Total Aktiva/Pasiva + Penyusutan",
                lpk.totalAktivaDenganPenyusutan().formatRupiah());
        memoLine.getStyle().set("background", "var(--kop-primary-soft)").set("color", "var(--kop-primary)").set("margin-top", "0.55rem");
        neracaCard.add(nHdr, hint, gridWrap, memoLine);

        // Card 3: Daftar Jurnal Umum
        Div jCard = new Div();
        jCard.addClassName("kop-card");
        jCard.setWidthFull();
        H3 jTitle = new H3("Daftar Jurnal Umum — TA " + fy);
        jTitle.getStyle().set("margin", "0 0 0.65rem 0").set("font-size", "1rem");

        Grid<JournalEntry> jGrid = new Grid<>();
        jGrid.setWidthFull();
        jGrid.addThemeVariants(GridVariant.LUMO_COMPACT, GridVariant.LUMO_ROW_STRIPES, GridVariant.LUMO_NO_BORDER);
        jGrid.setHeight("260px");
        jGrid.addColumn(JournalEntry::voucherNo).setHeader("No. Bukti").setWidth("180px").setFlexGrow(0);
        jGrid.addColumn(j -> j.entryDate().toString()).setHeader("Tanggal").setWidth("105px").setFlexGrow(0);
        jGrid.addColumn(JournalEntry::journalType).setHeader("Tipe").setWidth("160px").setFlexGrow(0);
        jGrid.addColumn(JournalEntry::description).setHeader("Uraian").setFlexGrow(1);
        jGrid.addColumn(j -> j.totalDebit().formatRupiah()).setHeader("Debit = Kredit")
                .setTextAlign(ColumnTextAlign.END).setPartNameGenerator(j -> "tabular-nums").setWidth("160px").setFlexGrow(0);
        jGrid.addComponentColumn(j -> {
            Span s = new Span(j.status().name());
            s.addClassName("POSTED".equals(j.status().name()) ? "kop-badge-ok" : "kop-badge-warn");
            return s;
        }).setHeader("Status").setWidth("105px").setFlexGrow(0);

        List<JournalEntry> allJournals = accountingService.listJournals(fy);
        PaginationBar jPager = wireInMemoryPager(jGrid, allJournals);
        jCard.add(jTitle, jGrid, jPager);

        panelPhuNeraca.add(phuCard, neracaCard, jCard);
    }

    private Grid<LpkRow> createLpkGrid(int fy, List<LpkRow> rows, String curLabel, String prevLabel, String height) {
        Grid<LpkRow> g = new Grid<>();
        g.setWidthFull();
        g.addThemeVariants(GridVariant.LUMO_COMPACT, GridVariant.LUMO_ROW_STRIPES, GridVariant.LUMO_NO_BORDER);
        g.setHeight(height);
        g.addColumn(r -> r.no() == null ? "" : r.no()).setHeader("No").setWidth("48px").setFlexGrow(0).setTextAlign(ColumnTextAlign.CENTER);
        g.addComponentColumn(r -> {
            Span s = new Span(r.label());
            if (r.isHeader()) s.getStyle().set("font-weight", "800").set("color", "var(--kop-primary)");
            else if (r.isSubtotal()) s.getStyle().set("font-weight", "700");
            else if (r.isMemo()) s.getStyle().set("font-style", "italic").set("color", "var(--kop-muted)");
            return s;
        }).setHeader("Pos").setFlexGrow(1);
        g.addColumn(r -> (r.isHeader() || r.isMemo()) ? "" : (r.currentYear().isZero() ? "-" : r.currentYear().formatPlain()))
                .setHeader(curLabel).setTextAlign(ColumnTextAlign.END).setPartNameGenerator(r -> "tabular-nums").setWidth("125px").setFlexGrow(0);
        g.addColumn(r -> (r.isHeader() || r.isMemo()) ? "" : (r.priorYear().isZero() ? "-" : r.priorYear().formatPlain()))
                .setHeader(prevLabel).setTextAlign(ColumnTextAlign.END).setPartNameGenerator(r -> "tabular-nums").setWidth("125px").setFlexGrow(0);
        g.setItems(rows);
        g.addItemClickListener(e -> {
            LpkRow item = e.getItem();
            if (item != null && item.accountCode() != null && !item.accountCode().isBlank()) {
                openDrillDownDialog(fy, new AccountLine(item.accountCode(), item.label(), item.currentYear()));
            }
        });
        return g;
    }

    private Grid<AccountLine> createClickableAccountGrid(int fy, List<AccountLine> rows, String height) {
        Grid<AccountLine> g = new Grid<>();
        g.setWidthFull();
        g.addThemeVariants(GridVariant.LUMO_COMPACT, GridVariant.LUMO_ROW_STRIPES, GridVariant.LUMO_NO_BORDER);
        g.setHeight(height);
        g.addColumn(AccountLine::code).setHeader("Kode").setWidth("68px").setFlexGrow(0);
        g.addColumn(AccountLine::name).setHeader("Nama Akun").setFlexGrow(1);
        g.addColumn(l -> l.balance().formatRupiah()).setHeader("Saldo")
                .setTextAlign(ColumnTextAlign.END).setPartNameGenerator(l -> "tabular-nums").setWidth("150px").setFlexGrow(0);
        g.setItems(rows);
        g.addItemClickListener(e -> {
            if (e.getItem() != null) openDrillDownDialog(fy, e.getItem());
        });
        return g;
    }

    private void openDrillDownDialog(int fy, AccountLine acc) {
        Dialog d = new Dialog();
        d.setHeaderTitle("Buku Besar Akun " + acc.code() + " — " + acc.name() + " (TA " + fy + ")");
        d.setWidth("860px");
        d.setMaxWidth("96vw");

        List<AccountLedgerItem> items = reportingService.getAccountDrillDown(fy, acc.code());
        Grid<AccountLedgerItem> g = new Grid<>();
        g.setWidthFull();
        g.addThemeVariants(GridVariant.LUMO_COMPACT, GridVariant.LUMO_ROW_STRIPES, GridVariant.LUMO_NO_BORDER);
        g.setHeight("360px");
        g.addColumn(AccountLedgerItem::voucherNo).setHeader("No. Bukti").setWidth("165px").setFlexGrow(0);
        g.addColumn(i -> i.entryDate().toString()).setHeader("Tanggal").setWidth("100px").setFlexGrow(0);
        g.addColumn(AccountLedgerItem::journalType).setHeader("Tipe").setWidth("145px").setFlexGrow(0);
        g.addColumn(i -> i.memo() != null && !i.memo().isBlank() ? i.memo() : i.description()).setHeader("Keterangan").setFlexGrow(1);
        g.addColumn(i -> i.debit().isPositive() ? i.debit().formatPlain() : "").setHeader("Debit")
                .setTextAlign(ColumnTextAlign.END).setPartNameGenerator(i -> "tabular-nums").setWidth("115px").setFlexGrow(0);
        g.addColumn(i -> i.credit().isPositive() ? i.credit().formatPlain() : "").setHeader("Kredit")
                .setTextAlign(ColumnTextAlign.END).setPartNameGenerator(i -> "tabular-nums").setWidth("115px").setFlexGrow(0);
        g.setItems(items);

        Div foot = totalLine("Saldo Bersih Akun (" + items.size() + " mutasi)", acc.balance().formatRupiah());
        VerticalLayout body = new VerticalLayout(g, foot);
        body.setPadding(false);
        body.setSpacing(true);
        body.setWidthFull();
        d.add(body);
        d.getFooter().add(new Button("Tutup", e -> d.close()));
        d.open();
    }

    // ==================== TAB 2: TABELARIS KAS ====================

    private void renderTabelaris() {
        panelTabelaris.removeAll();
        int fy = selectedYear();
        Integer month = selectedMonth();

        Div card = new Div();
        card.addClassName("kop-card");
        card.setWidthFull();

        Button btnMasuk = new Button("Tabelaris Kas Masuk", e -> {
            tabelarisMasuk = true;
            renderTabelaris();
        });
        btnMasuk.addThemeVariants(tabelarisMasuk ? ButtonVariant.LUMO_PRIMARY : ButtonVariant.LUMO_TERTIARY);
        btnMasuk.getStyle().set("margin", "0");

        Button btnKeluar = new Button("Tabelaris Kas Keluar", e -> {
            tabelarisMasuk = false;
            renderTabelaris();
        });
        btnKeluar.addThemeVariants(!tabelarisMasuk ? ButtonVariant.LUMO_PRIMARY : ButtonVariant.LUMO_TERTIARY);
        btnKeluar.getStyle().set("margin", "0");

        PeriodDriftStatus drift = (month != null && month >= 1 && month <= 12)
                ? governanceService.inspectPeriodStatus(fy, month) : null;
        PeriodSnapshotSummary activeSnap = null;
        if (drift != null && tabelarisSnapshotVersion != null && tabelarisSnapshotVersion > 0) {
            activeSnap = governanceService.findVersion(fy, month, tabelarisSnapshotVersion).orElse(null);
        }

        List<TabelarisRow> rows = activeSnap != null
                ? governanceService.loadFrozenTabelaris(activeSnap.id(), tabelarisMasuk)
                : (tabelarisMasuk ? reportingService.getTabelarisKasMasuk(fy, month)
                                  : reportingService.getTabelarisKasKeluar(fy, month));
        ReportingQueryService.TabelarisTotals priorTotals = month == null
                ? ReportingQueryService.TabelarisTotals.ZERO
                : reportingService.getTabelarisPriorTotals(fy, month, tabelarisMasuk);

        String verTag = activeSnap != null ? "-v" + activeSnap.version() : "";
        String baseName = (tabelarisMasuk ? "tabelaris-kas-masuk-" : "tabelaris-kas-keluar-")
                + fy + (month == null ? "" : "-" + String.format("%02d", month)) + verTag;
        Anchor dl = excelDownloadLink(
                "Export Excel Tabelaris",
                baseName + ".xlsx",
                () -> excelWriter.exportTabelaris(fy, month, tabelarisMasuk, rows, priorTotals)
        );
        Anchor dlPdf = pdfDownloadLink(
                "Export PDF",
                baseName + ".pdf",
                () -> pdfWriter.exportTabelaris(fy, month, tabelarisMasuk, rows, priorTotals)
        );

        Div spacer = new Div();
        HorizontalLayout hdr = new HorizontalLayout(btnMasuk, btnKeluar);
        if (month != null && month >= 1 && month <= 12) {
            boolean isLocked = drift != null && drift.lock().isLocked();
            String effectiveNoKas = reportingService.getEffectiveNoKas(fy, month, tabelarisMasuk);
            String defaultNoKas = ReportingQueryService.defaultNoKas(month, tabelarisMasuk);
            TextField noKasField = new TextField();
            noKasField.setPrefixComponent(new Span(tabelarisMasuk ? "No. Kas M:" : "No. Kas K:"));
            noKasField.setValue(effectiveNoKas);
            noKasField.setPlaceholder(defaultNoKas);
            noKasField.setWidth("150px");
            noKasField.setTooltipText("Default: " + defaultNoKas + " (kosongkan lalu simpan untuk reset)");
            noKasField.getStyle().set("margin", "0");
            if (canEditNoKas() && !isLocked) {
                Button saveNoKasBtn = new Button("Simpan", e -> {
                    try {
                        reportingService.saveNoKasOverride(fy, month, tabelarisMasuk, noKasField.getValue());
                        String savedVal = reportingService.getEffectiveNoKas(fy, month, tabelarisMasuk);
                        Notification.show("No. Kas " + (tabelarisMasuk ? "(M)" : "(K)") + " " + MONTH_NAMES[month] + " " + fy
                                        + " disimpan: " + savedVal, 3000, Notification.Position.TOP_END)
                                .addThemeVariants(NotificationVariant.LUMO_SUCCESS);
                        renderTabelaris();
                    } catch (DomainException ex) {
                        Notification.show(ex.getMessage(), 4500, Notification.Position.TOP_CENTER)
                                .addThemeVariants(NotificationVariant.LUMO_ERROR);
                    }
                });
                saveNoKasBtn.addThemeVariants(ButtonVariant.LUMO_SMALL, ButtonVariant.LUMO_CONTRAST);
                saveNoKasBtn.getStyle().set("margin", "0");
                hdr.add(noKasField, saveNoKasBtn);
            } else {
                noKasField.setReadOnly(true);
                hdr.add(noKasField);
            }

            if (drift != null && !drift.allVersions().isEmpty()) {
                ComboBox<Integer> verCombo = new ComboBox<>();
                List<Integer> vers = new ArrayList<>();
                vers.add(0);
                for (PeriodSnapshotSummary s : drift.allVersions()) vers.add(s.version());
                verCombo.setItems(vers);
                verCombo.setItemLabelGenerator(v -> v == 0 ? "Live" : "Arsip v" + v);
                verCombo.setValue(activeSnap != null ? activeSnap.version() : 0);
                verCombo.setWidth("118px");
                verCombo.addValueChangeListener(e -> {
                    Integer val = e.getValue();
                    tabelarisSnapshotVersion = (val == null || val <= 0) ? null : val;
                    renderTabelaris();
                });
                hdr.add(verCombo);
            }
            if (drift != null && (drift.lock().isLocked() || drift.lock().isRevising())) {
                Span lockPill = new Span(drift.lock().isLocked()
                        ? "Terkunci v" + drift.lock().currentVersion()
                        : "Sedang Revisi (dari v" + drift.lock().currentVersion() + ")");
                lockPill.getStyle()
                        .set("font-size", "0.74rem").set("font-weight", "700")
                        .set("padding", "0.2rem 0.5rem").set("border-radius", "999px")
                        .set("background", drift.lock().isLocked() ? "#1e3a8a" : "#f59e0b")
                        .set("color", "#ffffff");
                hdr.add(lockPill);
            }
        }
        hdr.add(spacer, dlPdf, dl);
        hdr.setWidthFull();
        hdr.setAlignItems(Alignment.CENTER);
        hdr.expand(spacer);
        hdr.getStyle().set("margin-bottom", "0.75rem").set("flex-wrap", "wrap").set("gap", "0.5rem");

        Grid<TabelarisRow> g = new Grid<>();
        g.setWidthFull();
        g.addThemeVariants(GridVariant.LUMO_COMPACT, GridVariant.LUMO_ROW_STRIPES, GridVariant.LUMO_NO_BORDER);
        g.setHeight("430px");
        DateTimeFormatter tabDateFmt = DateTimeFormatter.ofPattern("dd/MM/yyyy");
        g.addColumn(r -> r.noUrut() == null ? "" : String.valueOf(r.noUrut()))
                .setHeader("No.").setTextAlign(ColumnTextAlign.CENTER).setWidth("52px").setFlexGrow(0).setFrozen(true);
        g.addComponentColumn(r -> {
            Span s = new Span(r.description());
            switch (r.rowKind()) {
                case MONTH_HEADER -> s.getStyle().set("font-weight", "800").set("color", "var(--kop-primary)").set("text-transform", "uppercase");
                case GROUP_HEADER -> s.getStyle().set("font-weight", "700");
                case SUB_HEADER -> {
                    String lowerSub = r.description() == null ? "" : r.description().toLowerCase(Locale.ROOT);
                    if ("atas nama:".equals(lowerSub)
                            || "pembayaran pokok pinjaman".equals(lowerSub)
                            || "pembayaran bunga pinjaman".equals(lowerSub)) {
                        s.getStyle().set("font-style", "italic").set("color", "var(--kop-muted)");
                    } else {
                        s.getStyle().set("font-weight", "600").set("padding-left", "10px");
                    }
                }
                case ITEM -> {
                    if (r.noUrut() == null) {
                        s.getStyle().set("padding-left", "18px");
                    }
                }
            }
            return s;
        }).setHeader("Uraian").setWidth("250px").setFlexGrow(1).setFrozen(true);
        g.addColumn(r -> r.isMonetary() && r.entryDate() != null ? r.entryDate().format(tabDateFmt) : "")
                .setHeader("Tanggal").setWidth("98px").setFlexGrow(0);
        g.addColumn(r -> r.isMonetary() ? r.cashAmount().formatPlain() : "")
                .setHeader(tabelarisMasuk ? "Kas Masuk" : "Kas Keluar")
                .setTextAlign(ColumnTextAlign.END).setPartNameGenerator(r -> "tabular-nums").setWidth("125px").setFlexGrow(0);
        g.addColumn(r -> r.isMonetary() ? r.voucherNo() : "")
                .setHeader(tabelarisMasuk ? "No. Kas (M)" : "No. Kas (K)").setWidth("108px").setFlexGrow(0);

        String[] codes = tabelarisMasuk ? PoiExcelReportWriter.MASUK_COLS : PoiExcelReportWriter.KELUAR_COLS;
        String[] labels = tabelarisMasuk ? PoiExcelReportWriter.MASUK_HEADERS : PoiExcelReportWriter.KELUAR_HEADERS;
        for (int i = 0; i < codes.length; i++) {
            String c = codes[i];
            g.addColumn(r -> {
                if (!r.isMonetary()) return "";
                Money m = r.amountFor(c);
                return m.isPositive() ? m.formatPlain() : "";
            }).setHeader(labels[i]).setTextAlign(ColumnTextAlign.END)
                    .setPartNameGenerator(r -> "tabular-nums").setWidth("108px").setFlexGrow(0);
        }

        PaginationBar pager = wireInMemoryPager(g, rows, 50);
        long sumCash = rows.stream().mapToLong(r -> r.cashAmount().rupiah()).sum();
        long itemCount = rows.stream().filter(TabelarisRow::isMonetary).count();
        card.add(hdr, g, pager);
        if (month != null && month >= 1 && month <= 12) {
            long priorCash = priorTotals.cashTotal().rupiah();
            Div cur = totalLine("Jumlah bulan ini (" + MONTH_NAMES[month] + " • " + itemCount + " baris)", Money.of(sumCash).formatRupiah());
            Div prev = totalLine("Jumlah bulan lalu", Money.of(priorCash).formatRupiah());
            Div ytd = totalLine(month == 12 ? "Jumlah Seluruhnya" : "Jumlah S/D Bulan " + MONTH_NAMES[month], Money.of(sumCash + priorCash).formatRupiah());
            ytd.getStyle().set("background", "var(--kop-primary-soft)").set("color", "var(--kop-primary)");
            card.add(cur, prev, ytd);
        } else {
            card.add(totalLine(
                    (tabelarisMasuk ? "Total Kas/Bank Masuk" : "Total Kas/Bank Keluar") + " (" + itemCount + " baris)",
                    Money.of(sumCash).formatRupiah()
            ));
        }
        panelTabelaris.add(card);
    }

    // ==================== TAB 3: NOMINATIF SIMPANAN (1771-V) ====================

    private void renderNominatifSimpanan() {
        panelSimpanan.removeAll();
        int fy = selectedYear();
        int prevFy = fy - 1;
        List<NominatifSimpananRow> allRows = reportingService.getNominatifSimpanan(fy);
        ReportingQueryService.UnallocatedDuesDrift drift = reportingService.getUnallocatedDuesDrift(fy);

        Div card = new Div();
        card.addClassName("kop-card");
        card.setWidthFull();

        TextField search = new TextField();
        search.setPlaceholder("Cari nama / no. anggota...");
        search.setPrefixComponent(VaadinIcon.SEARCH.create());
        search.setClearButtonVisible(true);
        search.setWidth("230px");
        search.setValueChangeMode(ValueChangeMode.EAGER);

        IntegerField startPageField = new IntegerField();
        startPageField.setPlaceholder("Hal. awal");
        startPageField.setValue(1);
        startPageField.setMin(1);
        startPageField.setStepButtonsVisible(true);
        startPageField.setWidth("125px");
        startPageField.setTooltipText("Nomor halaman awal untuk cetak PDF binder");

        Anchor dl = excelDownloadLink(
                "Export Excel 1771-V",
                "nominatif-simpanan-1771v-" + fy + ".xlsx",
                () -> excelWriter.exportNominatifSimpanan1771V(fy, allRows, drift)
        );
        Anchor dlPdf = pdfDownloadLink(
                "Export PDF",
                "nominatif-simpanan-1771v-" + fy + ".pdf",
                () -> pdfWriter.exportNominatifSimpanan1771V(fy, allRows, startPageField.getValue() == null ? 1 : startPageField.getValue(), drift)
        );
        Button openSeparateBtn = new Button("Kontrol Wajib & Hutang",
                VaadinIcon.CHECK_SQUARE_O.create(), e -> UI.getCurrent().navigate(""));
        openSeparateBtn.addThemeVariants(ButtonVariant.LUMO_PRIMARY, ButtonVariant.LUMO_SMALL);
        openSeparateBtn.getStyle().set("margin", "0");

        Div spacer = new Div();
        HorizontalLayout hdr = new HorizontalLayout(search, startPageField, openSeparateBtn, spacer, dlPdf, dl);
        hdr.setWidthFull();
        hdr.setAlignItems(Alignment.CENTER);
        hdr.expand(spacer);
        hdr.getStyle().set("margin-bottom", "0.75rem").set("flex-wrap", "wrap").set("gap", "0.5rem");

        Grid<NominatifSimpananRow> g = new Grid<>();
        g.setWidthFull();
        g.addThemeVariants(GridVariant.LUMO_COMPACT, GridVariant.LUMO_ROW_STRIPES, GridVariant.LUMO_NO_BORDER);
        g.setHeight("420px");
        g.addColumn(NominatifSimpananRow::noUrut).setHeader("URT").setWidth("56px").setFlexGrow(0).setFrozen(true);
        g.addColumn(r -> String.format("%03d", r.noAnggota())).setHeader("AGT").setWidth("66px").setFlexGrow(0).setFrozen(true);
        g.addColumn(NominatifSimpananRow::nama).setHeader("Nama Anggota").setWidth("200px").setFlexGrow(1).setFrozen(true);
        g.addColumn(r -> r.crpjak().formatPlain()).setHeader("CRPJAK").setTextAlign(ColumnTextAlign.END)
                .setPartNameGenerator(r -> "tabular-nums").setWidth("112px").setFlexGrow(0);
        g.addColumn(r -> r.pokok().formatPlain()).setHeader("Pokok").setTextAlign(ColumnTextAlign.END)
                .setPartNameGenerator(r -> "tabular-nums").setWidth("98px").setFlexGrow(0);
        g.addColumn(r -> r.wajib().formatPlain()).setHeader("Wajib").setTextAlign(ColumnTextAlign.END)
                .setPartNameGenerator(r -> "tabular-nums").setWidth("105px").setFlexGrow(0);
        g.addColumn(r -> r.swkPrev().formatPlain()).setHeader("SWK " + prevFy).setTextAlign(ColumnTextAlign.END)
                .setPartNameGenerator(r -> "tabular-nums").setWidth("102px").setFlexGrow(0);
        g.addColumn(r -> r.swkFy().formatPlain()).setHeader("SWK " + fy).setTextAlign(ColumnTextAlign.END)
                .setPartNameGenerator(r -> "tabular-nums").setWidth("98px").setFlexGrow(0);
        g.addColumn(r -> r.swk().formatPlain()).setHeader("SWK Total").setTextAlign(ColumnTextAlign.END)
                .setPartNameGenerator(r -> "tabular-nums").setWidth("105px").setFlexGrow(0);
        g.addColumn(r -> r.sukarelaPrev().formatPlain()).setHeader("Sukarela " + prevFy).setTextAlign(ColumnTextAlign.END)
                .setPartNameGenerator(r -> "tabular-nums").setWidth("112px").setFlexGrow(0);
        g.addColumn(r -> r.sukarelaFy().formatPlain()).setHeader("Sukarela " + fy).setTextAlign(ColumnTextAlign.END)
                .setPartNameGenerator(r -> "tabular-nums").setWidth("108px").setFlexGrow(0);
        g.addColumn(r -> r.sukarela().formatPlain()).setHeader("Sukarela Total").setTextAlign(ColumnTextAlign.END)
                .setPartNameGenerator(r -> "tabular-nums").setWidth("116px").setFlexGrow(0);
        g.addColumn(r -> r.total().formatRupiah()).setHeader("Jml Simpanan").setTextAlign(ColumnTextAlign.END)
                .setPartNameGenerator(r -> "tabular-nums").setWidth("136px").setFlexGrow(0);

        PaginationBar pager = wireFilterablePager(g, allRows, search, (r, q) ->
                r.nama().toLowerCase(Locale.ROOT).contains(q) || String.valueOf(r.noAnggota()).equals(q));

        long sumAll = allRows.stream().mapToLong(r -> r.total().rupiah()).sum();
        long sumCrpjak = allRows.stream().mapToLong(r -> r.crpjak().rupiah()).sum();
        Paragraph note = new Paragraph("Sesuai Lampiran Formulir 1771-V: Kolom Jumlah Simpanan = Pokok + Wajib + SWK Total + Sukarela Total (tidak termasuk CRPJAK). Total CRPJAK terpisah: "
                + Money.of(sumCrpjak).formatRupiah() + ".");
        note.getStyle().set("font-size", "0.78rem").set("color", "var(--kop-muted)").set("margin", "0.35rem 0 0 0");
        card.add(hdr, g, pager, totalLine("Jumlah Simpanan Seluruhnya (" + allRows.size() + " anggota aktif, excl. CRPJAK)", Money.of(sumAll).formatRupiah()), note);
        if (drift.hasDrift()) {
            long sumWajibSub = allRows.stream().mapToLong(r -> r.wajib().rupiah()).sum();
            Div driftBanner = new Div();
            driftBanner.getStyle()
                    .set("margin-top", "0.55rem")
                    .set("padding", "0.65rem 0.85rem")
                    .set("border-radius", "8px")
                    .set("background", "#fef3c7")
                    .set("border", "1px solid #f59e0b")
                    .set("color", "#92400e")
                    .set("font-size", "0.8rem");
            driftBanner.setText("Rekonsiliasi Buku Besar (selisih Kontrol vs Tabelaris / BKM-IUR-ADJ belum dialokasi ke anggota): "
                    + "Simpanan Wajib +" + drift.wajibDrift().formatRupiah()
                    + " (Total GL: " + Money.of(sumWajibSub + drift.wajibDrift().rupiah()).formatRupiah() + "), "
                    + "CRPJAK +" + drift.crpjakDrift().formatRupiah()
                    + " (Total GL: " + Money.of(sumCrpjak + drift.crpjakDrift().rupiah()).formatRupiah() + ").");
            card.add(driftBanner);
        }
        panelSimpanan.add(card);
    }

    // ==================== TAB 4: NOMINATIF UTANG ====================

    private void renderNominatifUtang() {
        panelUtang.removeAll();
        int fy = selectedYear();
        int prevFy = fy - 1;
        DateTimeFormatter dFmt = DateTimeFormatter.ofPattern("dd-MM-yyyy");
        List<NominatifUtangRow> allRows = reportingService.getNominatifUtang(fy);

        Div card = new Div();
        card.addClassName("kop-card");
        card.setWidthFull();

        TextField search = new TextField();
        search.setPlaceholder("Cari nama / No. PK / no. anggota...");
        search.setPrefixComponent(VaadinIcon.SEARCH.create());
        search.setClearButtonVisible(true);
        search.setWidth("235px");
        search.setValueChangeMode(ValueChangeMode.EAGER);

        ComboBox<String> sectionFilter = new ComboBox<>();
        sectionFilter.setItems("Semua", "Pinjaman Lama (" + prevFy + ")", "Pencairan Baru (" + fy + ")");
        sectionFilter.setValue("Semua");
        sectionFilter.setWidth("185px");

        IntegerField startPageField = new IntegerField();
        startPageField.setPlaceholder("Hal. awal");
        startPageField.setValue(1);
        startPageField.setMin(1);
        startPageField.setStepButtonsVisible(true);
        startPageField.setWidth("125px");
        startPageField.setTooltipText("Nomor halaman awal untuk cetak PDF binder");

        Anchor dl = excelDownloadLink(
                "Export Excel Nominatif Utang",
                "nominatif-utang-" + fy + ".xlsx",
                () -> excelWriter.exportNominatifUtang(fy, allRows)
        );
        Anchor dlPdf = pdfDownloadLink(
                "Export PDF",
                "nominatif-utang-" + fy + ".pdf",
                () -> pdfWriter.exportNominatifUtang(fy, allRows, startPageField.getValue() == null ? 1 : startPageField.getValue())
        );

        Div spacer = new Div();
        HorizontalLayout hdr = new HorizontalLayout(search, sectionFilter, startPageField, spacer, dlPdf, dl);
        hdr.setWidthFull();
        hdr.setAlignItems(Alignment.CENTER);
        hdr.expand(spacer);
        hdr.getStyle().set("margin-bottom", "0.75rem").set("flex-wrap", "wrap").set("gap", "0.5rem");

        Grid<NominatifUtangRow> g = new Grid<>();
        g.setWidthFull();
        g.addThemeVariants(GridVariant.LUMO_COMPACT, GridVariant.LUMO_ROW_STRIPES, GridVariant.LUMO_NO_BORDER);
        g.setHeight("420px");
        g.addColumn(NominatifUtangRow::noUrut).setHeader("Urt").setWidth("54px").setFlexGrow(0).setFrozen(true);
        g.addColumn(r -> String.format("%03d", r.noAnggota())).setHeader("Agt").setWidth("62px").setFlexGrow(0).setFrozen(true);
        g.addColumn(NominatifUtangRow::nama).setHeader("Nama Peminjam").setWidth("195px").setFlexGrow(1).setFrozen(true);
        g.addComponentColumn(r -> {
            Span pk = new Span(r.pkMarker());
            pk.setTitle("No. PK: " + (r.noPk() == null ? "-" : r.noPk()) + " • Status: " + r.status());
            if ("L".equals(r.pkMarker())) {
                pk.addClassName("kop-badge-ok");
            }
            return pk;
        }).setHeader("PK").setTextAlign(ColumnTextAlign.CENTER).setWidth("58px").setFlexGrow(0);
        g.addColumn(r -> r.pokokAwal().formatPlain()).setHeader("Pokok Awal").setTextAlign(ColumnTextAlign.END)
                .setPartNameGenerator(r -> "tabular-nums").setWidth("112px").setFlexGrow(0);
        g.addColumn(r -> r.tglRealisasi() == null ? "" : r.tglRealisasi().format(dFmt)).setHeader("Th. Realisasi").setWidth("102px").setFlexGrow(0);
        g.addColumn(r -> r.tenorBulan() + " X").setHeader("JK. Waktu").setTextAlign(ColumnTextAlign.CENTER).setWidth("82px").setFlexGrow(0);
        g.addColumn(r -> r.carryover() ? r.sisaPokokAwalTahun().formatPlain() : "").setHeader("Sisa Des " + prevFy).setTextAlign(ColumnTextAlign.END)
                .setPartNameGenerator(r -> "tabular-nums").setWidth("115px").setFlexGrow(0);
        g.addColumn(r -> r.bayarPokokTahunIni().isPositive() ? r.bayarPokokTahunIni().formatPlain() : "").setHeader("Byr Pokok").setTextAlign(ColumnTextAlign.END)
                .setPartNameGenerator(r -> "tabular-nums").setWidth("108px").setFlexGrow(0);
        g.addColumn(r -> r.bayarBungaTahunIni().isPositive() ? r.bayarBungaTahunIni().formatPlain() : "").setHeader("Byr Bunga").setTextAlign(ColumnTextAlign.END)
                .setPartNameGenerator(r -> "tabular-nums").setWidth("105px").setFlexGrow(0);
        g.addColumn(r -> r.bayarAtbTahunIni().isPositive() ? r.bayarAtbTahunIni().formatPlain() : "").setHeader("ATB").setTextAlign(ColumnTextAlign.END)
                .setPartNameGenerator(r -> "tabular-nums").setWidth("102px").setFlexGrow(0);
        g.addColumn(r -> r.sisaPokok().formatRupiah()).setHeader("Sisa Des " + fy).setTextAlign(ColumnTextAlign.END)
                .setPartNameGenerator(r -> "tabular-nums").setWidth("130px").setFlexGrow(0);

        PaginationBar[] ref = new PaginationBar[1];
        java.util.function.BiConsumer<Integer, Integer> load = (page, size) -> {
            String q = search.getValue() == null ? "" : search.getValue().trim().toLowerCase(Locale.ROOT);
            String sec = sectionFilter.getValue() == null ? "Semua" : sectionFilter.getValue();
            List<NominatifUtangRow> filtered = allRows.stream().filter(r -> {
                if (sec.startsWith("Pinjaman Lama") && !r.carryover()) return false;
                if (sec.startsWith("Pencairan Baru") && r.carryover()) return false;
                if (q.isEmpty()) return true;
                return r.nama().toLowerCase(Locale.ROOT).contains(q)
                        || (r.noPk() != null && r.noPk().toLowerCase(Locale.ROOT).contains(q))
                        || String.valueOf(r.noAnggota()).equals(q);
            }).toList();
            int from = Math.min((page - 1) * size, filtered.size());
            int to = Math.min(from + size, filtered.size());
            g.setItems(filtered.subList(from, to));
            ref[0].update(filtered.size());
        };
        PaginationBar pager = new PaginationBar(load);
        pager.addClassName("no-print");
        ref[0] = pager;
        search.addValueChangeListener(e -> load.accept(1, pager.getPageSize()));
        sectionFilter.addValueChangeListener(e -> load.accept(1, pager.getPageSize()));
        load.accept(1, pager.getPageSize());

        long newSisa = allRows.stream().filter(r -> !r.carryover()).mapToLong(r -> r.sisaPokok().rupiah()).sum();
        long carrySisa = allRows.stream().filter(NominatifUtangRow::carryover).mapToLong(r -> r.sisaPokok().rupiah()).sum();
        boolean hasCarryover = allRows.stream().anyMatch(NominatifUtangRow::carryover);
        card.add(hdr, g, pager);
        if (hasCarryover) {
            Div r1 = totalLine("Jumlah pencairan thn buku " + fy + " (sisa pokok)", Money.of(newSisa).formatRupiah());
            Div r2 = totalLine("Jumlah sisa hutang anggota tahun buku " + prevFy, Money.of(carrySisa).formatRupiah());
            Div r3 = totalLine("Jumlah seluruhnya Th " + prevFy + " + Th " + fy + " (" + allRows.size() + " PK)", Money.of(newSisa + carrySisa).formatRupiah());
            r3.getStyle().set("background", "var(--kop-primary-soft)").set("color", "var(--kop-primary)");
            card.add(r1, r2, r3);
        } else {
            Div rOnly = totalLine("Jumlah seluruhnya pencairan thn buku " + fy + " (" + allRows.size() + " PK)", Money.of(newSisa).formatRupiah());
            rOnly.getStyle().set("background", "var(--kop-primary-soft)").set("color", "var(--kop-primary)");
            card.add(rOnly);
        }
        panelUtang.add(card);
    }

    // ==================== TAB 5: KONTROL IURAN 12 BULAN ====================

    private void renderKontrolIuran() {
        panelKontrol.removeAll();
        int fy = selectedYear();
        List<KontrolIuranRow> allRows = reportingService.getKontrolIuranMatrix(fy);

        Div card = new Div();
        card.addClassName("kop-card");
        card.setWidthFull();

        TextField search = new TextField();
        search.setPlaceholder("Cari nama / no. anggota...");
        search.setPrefixComponent(VaadinIcon.SEARCH.create());
        search.setClearButtonVisible(true);
        search.setWidth("250px");
        search.setValueChangeMode(ValueChangeMode.EAGER);

        Anchor dl = excelDownloadLink(
                "Export Excel Kontrol Iuran",
                "kontrol-iuran-12bln-" + fy + ".xlsx",
                () -> excelWriter.exportKontrolIuran12Bulan(fy, allRows)
        );
        Anchor dlPdf = pdfDownloadLink(
                "Export PDF",
                "kontrol-iuran-12bln-" + fy + ".pdf",
                () -> pdfWriter.exportKontrolIuran12Bulan(fy, allRows)
        );
        Button openSeparateBtn = new Button("Buka Kontrol Wajib & Hutang (Penanda Tunggakan)",
                VaadinIcon.CHECK_SQUARE_O.create(), e -> UI.getCurrent().navigate(""));
        openSeparateBtn.addThemeVariants(ButtonVariant.LUMO_PRIMARY, ButtonVariant.LUMO_SMALL);
        openSeparateBtn.getStyle().set("margin", "0");

        Div spacer = new Div();
        HorizontalLayout hdr = new HorizontalLayout(search, openSeparateBtn, spacer, dlPdf, dl);
        hdr.setWidthFull();
        hdr.setAlignItems(Alignment.CENTER);
        hdr.expand(spacer);
        hdr.getStyle().set("margin-bottom", "0.75rem").set("flex-wrap", "wrap").set("gap", "0.5rem");

        Grid<KontrolIuranRow> g = new Grid<>();
        g.setWidthFull();
        g.addThemeVariants(GridVariant.LUMO_COMPACT, GridVariant.LUMO_ROW_STRIPES, GridVariant.LUMO_NO_BORDER);
        g.setHeight("430px");
        g.addColumn(r -> String.format("%03d", r.noAnggota())).setHeader("No.").setWidth("64px").setFlexGrow(0).setFrozen(true);
        g.addColumn(KontrolIuranRow::nama).setHeader("Nama Anggota").setWidth("185px").setFlexGrow(1).setFrozen(true);
        for (int m = 0; m < 12; m++) {
            int idx = m;
            g.addColumn(r -> {
                long v = r.monthlyTotals()[idx];
                return v > 0 ? Money.of(v).formatPlain() : "—";
            }).setHeader(MONTH_SHORT[m]).setTextAlign(ColumnTextAlign.END).setWidth("76px").setFlexGrow(0);
        }
        g.addColumn(r -> r.paidMonthsCount() + "/12").setHeader("Bln").setWidth("60px").setFlexGrow(0);
        g.addColumn(r -> r.totalSetahun().formatRupiah()).setHeader("Total").setTextAlign(ColumnTextAlign.END).setWidth("125px").setFlexGrow(0);

        PaginationBar pager = wireFilterablePager(g, allRows, search, (r, q) ->
                r.nama().toLowerCase(Locale.ROOT).contains(q) || String.valueOf(r.noAnggota()).equals(q));

        long sumAll = allRows.stream().mapToLong(r -> r.totalSetahun().rupiah()).sum();
        card.add(hdr, g, pager, totalLine("Total Iuran Wajib + APJAK TA " + fy, Money.of(sumAll).formatRupiah()));
        panelKontrol.add(card);
    }

    // ==================== TAB 6: BUKTI PENERIMAAN KAS (BULANAN) ====================

    private void renderBuktiPenerimaanKas() {
        panelBuktiKas.removeAll();
        int fy = selectedYear();
        Integer topMonth = selectedMonth();
        int activeMonth = topMonth != null ? topMonth : LocalDate.now().getMonthValue();

        Div card = new Div();
        card.addClassName("kop-card");
        card.setWidthFull();

        H3 heading = new H3("Bukti Penerimaan Uang Kas Bulanan — Format Buku Kas (15 Kolom)");
        heading.getStyle().set("margin", "0 0 0.25rem 0");
        Paragraph sub = new Paragraph(
                "Halaman 1 berisi kop lengkap + 15 baris; halaman berikutnya melanjutkan dengan baris Jumlah pindahan + 18 baris per lembar; halaman terakhir ditutup dengan Jumlah semuanya."
        );
        sub.getStyle().set("color", "var(--kop-muted)").set("font-size", "0.8rem").set("margin", "0 0 0.75rem 0");

        ComboBox<String> bulanCombo = new ComboBox<>("Bulan Laporan");
        bulanCombo.setItems(java.util.Arrays.copyOfRange(MONTH_NAMES, 1, MONTH_NAMES.length));
        bulanCombo.setValue(MONTH_NAMES[activeMonth]);
        bulanCombo.setWidth("150px");

        TextField noBuktiField = new TextField("No. Bukti");
        noBuktiField.setValue(reportingService.getEffectiveNoKas(fy, activeMonth, true)
                + " / Bend / " + BuktiPenerimaanKasReport.romanMonth(activeMonth) + " / " + fy);
        noBuktiField.setWidth("220px");

        LocalDate defaultPayDate = LocalDate.of(fy, activeMonth, Math.min(2, LocalDate.of(fy, activeMonth, 1).lengthOfMonth()));
        DatePicker tglBayarPicker = new DatePicker("Tanggal Pembayaran");
        tglBayarPicker.setValue(defaultPayDate);
        tglBayarPicker.setWidth("165px");

        DatePicker tglBukuPicker = new DatePicker("Tanggal Pembukuan");
        tglBukuPicker.setValue(defaultPayDate.plusDays(1));
        tglBukuPicker.setWidth("165px");

        Checkbox blankModeCb = new Checkbox("Mode Blangko Kosong (kolom 7–12 kosong untuk tulis tangan)");
        Div blankWrap = new Div(blankModeCb);
        blankWrap.getStyle().set("margin", "0.65rem 0 1rem 0");
        TextField extraNbField = new TextField("Catatan NB Tambahan (opsional)");
        extraNbField.setPlaceholder("Mis. NB tambahan di bawah tabel halaman terakhir...");
        extraNbField.setWidthFull();
        extraNbField.getStyle().set("margin-top", "0.35rem");

        HorizontalLayout formRow = new HorizontalLayout(bulanCombo, noBuktiField, tglBayarPicker, tglBukuPicker);
        formRow.setWidthFull();
        formRow.setAlignItems(Alignment.END);
        formRow.getStyle().set("flex-wrap", "wrap").set("row-gap", "0.5rem");

        Div contentWrap = new Div();
        contentWrap.setWidthFull();

        java.util.function.Supplier<Integer> resolveMonth = () -> {
            String v = bulanCombo.getValue();
            for (int i = 1; i < MONTH_NAMES.length; i++) {
                if (MONTH_NAMES[i].equals(v)) return i;
            }
            return activeMonth;
        };

        Runnable rebuildPreview = () -> {
            contentWrap.removeAll();
            int m = resolveMonth.get();
            List<BuktiPenerimaanKasRow> rows = reportingService.getBuktiPenerimaanKasBulanan(fy, m);
            boolean blankMode = Boolean.TRUE.equals(blankModeCb.getValue());

            java.util.function.Supplier<BuktiPenerimaanKasReport> buildReport = () -> new BuktiPenerimaanKasReport(
                    noBuktiField.getValue(), fy, m,
                    tglBayarPicker.getValue(), tglBukuPicker.getValue(),
                    extraNbField.getValue(), Boolean.TRUE.equals(blankModeCb.getValue()), rows
            );

            String baseFile = String.format("bukti-penerimaan-kas-%d-%02d", fy, m);
            Anchor dlPdf = pdfDownloadLink(
                    "Export PDF (Format Buku Kas)",
                    baseFile + ".pdf",
                    () -> pdfWriter.exportBuktiPenerimaanKas(buildReport.get())
            );
            Anchor dlXlsx = excelDownloadLink(
                    "Export Excel",
                    baseFile + ".xlsx",
                    () -> excelWriter.exportBuktiPenerimaanKas(buildReport.get())
            );

            TextField search = new TextField();
            search.setPlaceholder("Cari nama / no. anggota...");
            search.setPrefixComponent(VaadinIcon.SEARCH.create());
            search.setClearButtonVisible(true);
            search.setWidth("240px");
            search.setValueChangeMode(ValueChangeMode.EAGER);

            Div spacer = new Div();
            HorizontalLayout bar = new HorizontalLayout(search, spacer, dlPdf, dlXlsx);
            bar.setWidthFull();
            bar.setAlignItems(Alignment.CENTER);
            bar.expand(spacer);
            bar.getStyle().set("margin", "0.75rem 0").set("flex-wrap", "wrap").set("gap", "0.5rem");

            long sumPokokPinj = 0, sumSimpanan = 0, sumAngsuran = 0, sumBayar = 0, sumSisa = 0;
            for (BuktiPenerimaanKasRow r : rows) {
                if (r.hasLoan()) {
                    sumPokokPinj += r.pokokPinjaman().rupiah();
                    sumSisa += r.sisaPokokPinjaman().rupiah();
                }
                if (!blankMode) {
                    sumSimpanan += r.bayarPokokSimpanan().rupiah() + r.bayarWajib().rupiah() + r.bayarApjak().rupiah();
                    sumAngsuran += r.bayarAngsuranPokok().rupiah() + r.bayarAngsuranBunga().rupiah();
                    sumBayar += r.jumlahPembayaran().rupiah();
                }
            }
            int estPages = rows.size() <= 15 ? 1 : 1 + (int) Math.ceil((rows.size() - 15) / 18.0);
            Div miniGrid = new Div();
            miniGrid.addClassName("kop-mini-grid");
            miniGrid.add(
                    miniCard("Total Pokok Pinjaman (4)", Money.of(sumPokokPinj).formatRupiah()),
                    miniCard("Total Bayar Simpanan (7–9)", Money.of(sumSimpanan).formatRupiah()),
                    miniCard("Total Bayar Angsuran (10–11)", Money.of(sumAngsuran).formatRupiah()),
                    miniCard("Jumlah Pembayaran (12)", Money.of(sumBayar).formatRupiah()),
                    miniCard("Total Sisa Pokok (14)", Money.of(sumSisa).formatRupiah()),
                    miniCard("Estimasi Lembar PDF", estPages + " halaman (" + rows.size() + " baris)")
            );

            DateTimeFormatter dShort = DateTimeFormatter.ofPattern("dd-MMM-yy", Locale.ENGLISH);
            Grid<BuktiPenerimaanKasRow> g = new Grid<>();
            g.setWidthFull();
            g.addThemeVariants(GridVariant.LUMO_COMPACT, GridVariant.LUMO_ROW_STRIPES, GridVariant.LUMO_NO_BORDER);
            g.setHeight("430px");
            g.addColumn(r -> r.noUrut() == null ? "" : String.format("%02d", r.noUrut())).setHeader("Urt").setWidth("54px").setFlexGrow(0).setFrozen(true);
            g.addColumn(r -> r.noAnggota() == null ? "" : String.format("%02d", r.noAnggota())).setHeader("Aggt").setWidth("58px").setFlexGrow(0).setFrozen(true);
            g.addColumn(BuktiPenerimaanKasRow::nama).setHeader("Nama").setWidth("180px").setFlexGrow(1).setFrozen(true);
            g.addColumn(r -> r.hasLoan() ? r.pokokPinjaman().formatPlain() : "").setHeader("Pokok Pinj.").setTextAlign(ColumnTextAlign.END).setWidth("105px").setFlexGrow(0);
            g.addColumn(r -> r.hasLoan() && r.tglRealisasi() != null ? r.tglRealisasi().format(dShort) : "").setHeader("Tgl Realisasi").setWidth("96px").setFlexGrow(0);
            g.addColumn(r -> r.hasLoan() && r.jangkaWaktuBulan() != null ? r.jangkaWaktuBulan() + " X" : "").setHeader("Tenor").setWidth("64px").setFlexGrow(0);
            g.addColumn(r -> blankMode || !r.bayarPokokSimpanan().isPositive() ? "" : r.bayarPokokSimpanan().formatPlain()).setHeader("S.Pokok").setTextAlign(ColumnTextAlign.END).setWidth("92px").setFlexGrow(0);
            g.addColumn(r -> blankMode || !r.bayarWajib().isPositive() ? "" : r.bayarWajib().formatPlain()).setHeader("Wajib").setTextAlign(ColumnTextAlign.END).setWidth("92px").setFlexGrow(0);
            g.addColumn(r -> blankMode || !r.bayarApjak().isPositive() ? "" : r.bayarApjak().formatPlain()).setHeader("APJAK").setTextAlign(ColumnTextAlign.END).setWidth("92px").setFlexGrow(0);
            g.addColumn(r -> blankMode || !r.bayarAngsuranPokok().isPositive() ? "" : r.bayarAngsuranPokok().formatPlain()).setHeader("Angs.Pok").setTextAlign(ColumnTextAlign.END).setWidth("96px").setFlexGrow(0);
            g.addColumn(r -> blankMode || !r.bayarAngsuranBunga().isPositive() ? "" : r.bayarAngsuranBunga().formatPlain()).setHeader("Bunga").setTextAlign(ColumnTextAlign.END).setWidth("90px").setFlexGrow(0);
            g.addColumn(r -> blankMode || !r.jumlahPembayaran().isPositive() ? "" : r.jumlahPembayaran().formatPlain()).setHeader("Jumlah").setTextAlign(ColumnTextAlign.END).setWidth("102px").setFlexGrow(0);
            g.addColumn(r -> !r.hasLoan() || blankMode ? "" : (r.bayarAngsKe() != null && r.bayarAngsKe() > 0 ? r.bayarAngsKe() + " X" : "-")).setHeader("Ke").setWidth("58px").setFlexGrow(0);
            g.addColumn(r -> r.hasLoan() ? r.sisaPokokPinjaman().formatPlain() : "").setHeader("Sisa Pokok").setTextAlign(ColumnTextAlign.END).setWidth("105px").setFlexGrow(0);
            g.addColumn(r -> !r.hasLoan() || blankMode || r.sisaAngsKe() == null ? "" : r.sisaAngsKe() + " X").setHeader("Sisa").setWidth("60px").setFlexGrow(0);

            PaginationBar pager = wireFilterablePager(g, rows, search, (r, q) ->
                    r.nama().toLowerCase(Locale.ROOT).contains(q)
                            || (r.noAnggota() != null && String.valueOf(r.noAnggota()).equals(q))
                            || (r.noUrut() != null && String.valueOf(r.noUrut()).equals(q)));

            contentWrap.add(miniGrid, bar, g, pager);
        };

        bulanCombo.addValueChangeListener(e -> {
            int m = resolveMonth.get();
            noBuktiField.setValue(reportingService.getEffectiveNoKas(fy, m, true)
                    + " / Bend / " + BuktiPenerimaanKasReport.romanMonth(m) + " / " + fy);
            LocalDate pd = LocalDate.of(fy, m, Math.min(2, LocalDate.of(fy, m, 1).lengthOfMonth()));
            tglBayarPicker.setValue(pd);
            tglBukuPicker.setValue(pd.plusDays(1));
            rebuildPreview.run();
        });
        blankModeCb.addValueChangeListener(e -> rebuildPreview.run());

        rebuildPreview.run();
        card.add(heading, sub, formRow, extraNbField, blankWrap, contentWrap);
        panelBuktiKas.add(card);
    }

    // ==================== TAB 7: DAFTAR PEMINJAM (BULANAN) ====================

    private void renderDaftarPeminjam() {
        panelDaftarPeminjam.removeAll();
        int fy = selectedYear();
        Integer topMonth = selectedMonth();
        int activeMonth = topMonth != null ? topMonth : LocalDate.now().getMonthValue();

        Div card = new Div();
        card.addClassName("kop-card");
        card.setWidthFull();

        H3 heading = new H3("Daftar Pinjaman Uang Anggota — Bulanan (11 Kolom)");
        heading.getStyle().set("margin", "0 0 0.25rem 0");
        Paragraph sub = new Paragraph(
                "Rekap seluruh pinjaman yang direalisasikan pada bulan terpilih lengkap dengan potongan ADM Pinj (1%), SWK (1%), dan Asuransi Perlind P.U.K (1–6%), dilengkapi tanda tangan Bendahara."
        );
        sub.getStyle().set("color", "var(--kop-muted)").set("font-size", "0.8rem").set("margin", "0 0 0.75rem 0");

        ComboBox<String> bulanCombo = new ComboBox<>("Bulan Laporan");
        bulanCombo.setItems(java.util.Arrays.copyOfRange(MONTH_NAMES, 1, MONTH_NAMES.length));
        bulanCombo.setValue(MONTH_NAMES[activeMonth]);
        bulanCombo.setWidth("150px");

        TextField kotaField = new TextField("Kota TTD");
        kotaField.setValue("Sumbawa Besar");
        kotaField.setWidth("170px");

        DatePicker tglTtdPicker = new DatePicker("Tanggal TTD");
        tglTtdPicker.setValue(LocalDate.of(fy, activeMonth, Math.min(2, LocalDate.of(fy, activeMonth, 1).lengthOfMonth())));
        tglTtdPicker.setWidth("160px");

        TextField bendaharaField = new TextField("Nama Bendahara");
        bendaharaField.setValue("I Dewa Putu Ariyoga");
        bendaharaField.setWidth("200px");

        IntegerField startPageField = new IntegerField("Mulai dari Halaman");
        startPageField.setMin(1);
        startPageField.setValue(reportingService.estimateBuktiKasPages(fy, activeMonth) + 1);
        startPageField.setWidth("150px");

        Checkbox blankModeCb = new Checkbox("Mode Blangko Kosong (baris 1–15 kosong untuk tulis tangan)");
        Div blankWrap = new Div(blankModeCb);
        blankWrap.getStyle().set("margin", "0.65rem 0 1rem 0");

        HorizontalLayout formRow = new HorizontalLayout(bulanCombo, kotaField, tglTtdPicker, bendaharaField, startPageField);
        formRow.setWidthFull();
        formRow.setAlignItems(Alignment.END);
        formRow.getStyle().set("flex-wrap", "wrap").set("row-gap", "0.5rem");

        Div contentWrap = new Div();
        contentWrap.setWidthFull();

        Supplier<Integer> resolveMonth = () -> {
            String v = bulanCombo.getValue();
            for (int i = 1; i < MONTH_NAMES.length; i++) {
                if (MONTH_NAMES[i].equals(v)) return i;
            }
            return activeMonth;
        };

        Runnable rebuildPreview = () -> {
            contentWrap.removeAll();
            int m = resolveMonth.get();
            List<DaftarPeminjamRow> rows = reportingService.getDaftarPeminjamBulanan(fy, m);
            boolean blankMode = Boolean.TRUE.equals(blankModeCb.getValue());

            Supplier<DaftarPeminjamReport> buildReport = () -> new DaftarPeminjamReport(
                    fy, m, kotaField.getValue(), tglTtdPicker.getValue(),
                    bendaharaField.getValue(),
                    startPageField.getValue() == null ? 1 : Math.max(1, startPageField.getValue()),
                    Boolean.TRUE.equals(blankModeCb.getValue()),
                    rows
            );

            String baseFile = String.format("daftar-peminjam-%d-%02d", fy, m);
            Anchor dlPdf = pdfDownloadLink(
                    "Export PDF (Daftar Peminjam)",
                    baseFile + ".pdf",
                    () -> pdfWriter.exportDaftarPeminjam(buildReport.get())
            );
            Anchor dlXlsx = excelDownloadLink(
                    "Export Excel",
                    baseFile + ".xlsx",
                    () -> excelWriter.exportDaftarPeminjam(buildReport.get())
            );

            Div spacer = new Div();
            HorizontalLayout bar = new HorizontalLayout(spacer, dlPdf, dlXlsx);
            bar.setWidthFull();
            bar.setAlignItems(Alignment.CENTER);
            bar.expand(spacer);
            bar.getStyle().set("margin", "0.75rem 0").set("flex-wrap", "wrap").set("gap", "0.5rem");

            long sumPokok = 0, sumAdm = 0, sumSwk = 0, sumAsuransi = 0, sumTotal = 0;
            for (DaftarPeminjamRow r : rows) {
                sumPokok += r.pokokPinjaman().rupiah();
                sumAdm += r.potonganAdm().rupiah();
                sumSwk += r.potonganSwk().rupiah();
                sumAsuransi += r.potonganAsuransi().rupiah();
                sumTotal += r.jumlahPotongan().rupiah();
            }

            Div miniGrid = new Div();
            miniGrid.addClassName("kop-mini-grid");
            miniGrid.add(
                    miniCard("Jumlah Peminjam", rows.size() + " orang"),
                    miniCard("Total Pokok Pinjaman (4)", Money.of(sumPokok).formatRupiah()),
                    miniCard("Total ADM Pinj (7)", Money.of(sumAdm).formatRupiah()),
                    miniCard("Total SWK (8)", Money.of(sumSwk).formatRupiah()),
                    miniCard("Total Asuransi P.U.K (9)", Money.of(sumAsuransi).formatRupiah()),
                    miniCard("Total Potongan (11)", Money.of(sumTotal).formatRupiah())
            );

            DateTimeFormatter dDash = DateTimeFormatter.ofPattern("dd-MM-yyyy");
            Grid<DaftarPeminjamRow> g = new Grid<>();
            g.setWidthFull();
            g.addThemeVariants(GridVariant.LUMO_COMPACT, GridVariant.LUMO_ROW_STRIPES, GridVariant.LUMO_NO_BORDER);
            g.setHeight("360px");
            g.addColumn(DaftarPeminjamRow::noUrut).setHeader("Urt").setWidth("54px").setFlexGrow(0);
            g.addColumn(DaftarPeminjamRow::noAnggota).setHeader("Aggt").setWidth("64px").setFlexGrow(0);
            g.addColumn(DaftarPeminjamRow::namaPeminjam).setHeader("Nama Peminjam").setFlexGrow(1);
            g.addColumn(r -> r.pokokPinjaman().formatPlain()).setHeader("Pokok Pinjaman").setTextAlign(ColumnTextAlign.END).setWidth("120px").setFlexGrow(0);
            g.addColumn(r -> r.tglRealisasi() == null ? "" : r.tglRealisasi().format(dDash)).setHeader("Tgl Realisasi").setWidth("105px").setFlexGrow(0);
            g.addColumn(r -> r.tenorBulan() + " x").setHeader("Tenor").setWidth("68px").setFlexGrow(0);
            g.addColumn(r -> blankMode ? "" : (r.potonganAdm().isPositive() ? r.potonganAdm().formatPlain() : "-")).setHeader("ADM (1%)").setTextAlign(ColumnTextAlign.END).setWidth("100px").setFlexGrow(0);
            g.addColumn(r -> blankMode ? "" : (r.potonganSwk().isPositive() ? r.potonganSwk().formatPlain() : "-")).setHeader("SWK (1%)").setTextAlign(ColumnTextAlign.END).setWidth("100px").setFlexGrow(0);
            g.addColumn(r -> blankMode ? "" : (r.potonganAsuransi().isPositive() ? r.potonganAsuransi().formatPlain() : "-")).setHeader("Asuransi P.U.K").setTextAlign(ColumnTextAlign.END).setWidth("115px").setFlexGrow(0);
            g.addColumn(r -> blankMode ? "" : r.formattedPersen()).setHeader("Jml %").setTextAlign(ColumnTextAlign.CENTER).setWidth("72px").setFlexGrow(0);
            g.addColumn(r -> blankMode ? "" : (r.jumlahPotongan().isPositive() ? r.jumlahPotongan().formatRupiah() : "-")).setHeader("Total Potongan").setTextAlign(ColumnTextAlign.END).setWidth("130px").setFlexGrow(0);

            PaginationBar pager = wireInMemoryPager(g, rows);
            contentWrap.add(miniGrid, bar, g, pager);
        };

        bulanCombo.addValueChangeListener(e -> {
            int m = resolveMonth.get();
            tglTtdPicker.setValue(LocalDate.of(fy, m, Math.min(2, LocalDate.of(fy, m, 1).lengthOfMonth())));
            startPageField.setValue(reportingService.estimateBuktiKasPages(fy, m) + 1);
            rebuildPreview.run();
        });
        blankModeCb.addValueChangeListener(e -> rebuildPreview.run());

        rebuildPreview.run();
        card.add(heading, sub, formRow, blankWrap, contentWrap);
        panelDaftarPeminjam.add(card);
    }

    // ==================== TAB: NOMINATIF HUTANG PIHAK III (KOMPARADOR) ====================

    private void renderNominatifKomparador() {
        panelKomparador.removeAll();
        int fy = selectedYear();
        int prevFy = fy - 1;
        DateTimeFormatter dFmt = DateTimeFormatter.ofPattern("dd-MM-yyyy");
        List<NominatifKomparadorRow> allRows = reportingService.getNominatifKomparador(fy);

        Div card = new Div();
        card.addClassName("kop-card");
        card.setWidthFull();

        H3 heading = new H3("Daftar Nominatif Hutang Pihak III (Komparador) — TA " + fy);
        heading.getStyle().set("margin", "0 0 0.25rem 0");
        Paragraph sub = new Paragraph("Rekap posisi seluruh tranche pemodal pihak ketiga (carryover & pencairan baru) pada akhir tahun buku " + fy + ".");
        sub.getStyle().set("color", "var(--kop-muted)").set("font-size", "0.8rem").set("margin", "0 0 0.75rem 0");

        TextField search = new TextField();
        search.setPlaceholder("Cari nama pemodal / kode tranche...");
        search.setPrefixComponent(VaadinIcon.SEARCH.create());
        search.setClearButtonVisible(true);
        search.setWidth("245px");
        search.setValueChangeMode(ValueChangeMode.EAGER);

        ComboBox<String> secFilter = new ComboBox<>();
        secFilter.setItems("Semua", "Carryover (< " + fy + ")", "Baru (" + fy + ")");
        secFilter.setValue("Semua");
        secFilter.setWidth("170px");

        Anchor dl = excelDownloadLink(
                "Export Excel Pihak III",
                "nominatif-pihak-iii-" + fy + ".xlsx",
                () -> excelWriter.exportNominatifKomparador(fy, allRows)
        );
        Anchor dlPdf = pdfDownloadLink(
                "Export PDF",
                "nominatif-pihak-iii-" + fy + ".pdf",
                () -> pdfWriter.exportNominatifKomparador(fy, allRows)
        );

        Div spacer = new Div();
        HorizontalLayout hdr = new HorizontalLayout(search, secFilter, spacer, dlPdf, dl);
        hdr.setWidthFull();
        hdr.setAlignItems(Alignment.CENTER);
        hdr.expand(spacer);
        hdr.getStyle().set("margin-bottom", "0.75rem").set("flex-wrap", "wrap").set("gap", "0.5rem");

        long sumPokok = allRows.stream().mapToLong(r -> r.pokokAwal().rupiah()).sum();
        long sumSisaAwal = allRows.stream().mapToLong(r -> r.sisaAwalTahun().rupiah()).sum();
        long sumByrPokok = allRows.stream().mapToLong(r -> r.bayarPokokFy().rupiah()).sum();
        long sumByrBunga = allRows.stream().mapToLong(r -> r.bayarBungaFy().rupiah()).sum();
        long sumSisaAkhir = allRows.stream().mapToLong(r -> r.sisaPokokAkhir().rupiah()).sum();
        long activeCount = allRows.stream().filter(r -> "AKTIF".equals(r.status())).count();

        Div miniGrid = new Div();
        miniGrid.addClassName("kop-mini-grid");
        miniGrid.getStyle().set("margin-bottom", "0.75rem");
        miniGrid.add(
                miniCard("Total Tranche (" + activeCount + " aktif)", allRows.size() + " tranche"),
                miniCard("Total Pokok Awal", Money.of(sumPokok).formatRupiah()),
                miniCard("Sisa Des " + prevFy, Money.of(sumSisaAwal).formatRupiah()),
                miniCard("Bayar Pokok " + fy, Money.of(sumByrPokok).formatRupiah()),
                miniCard("Bayar Bunga " + fy + " (5101)", Money.of(sumByrBunga).formatRupiah()),
                miniCard("Sisa Des " + fy + " (2102)", Money.of(sumSisaAkhir).formatRupiah())
        );

        Grid<NominatifKomparadorRow> g = new Grid<>();
        g.setWidthFull();
        g.addThemeVariants(GridVariant.LUMO_COMPACT, GridVariant.LUMO_ROW_STRIPES, GridVariant.LUMO_NO_BORDER);
        g.setHeight("420px");
        g.addColumn(NominatifKomparadorRow::noUrut).setHeader("No").setWidth("50px").setFlexGrow(0).setFrozen(true);
        g.addColumn(NominatifKomparadorRow::kodeTranche).setHeader("Kode").setWidth("120px").setFlexGrow(0).setFrozen(true);
        g.addColumn(NominatifKomparadorRow::namaPemodal).setHeader("Nama Pemodal").setWidth("195px").setFlexGrow(1).setFrozen(true);
        g.addColumn(NominatifKomparadorRow::jenis).setHeader("Jenis").setWidth("92px").setFlexGrow(0);
        g.addColumn(r -> r.tglMulai() == null ? "-" : r.tglMulai().format(dFmt)).setHeader("Tgl Mulai").setWidth("100px").setFlexGrow(0);
        g.addColumn(r -> r.tenorBulan() + " bln").setHeader("Tenor").setWidth("70px").setFlexGrow(0);
        g.addColumn(r -> r.pokokAwal().formatPlain()).setHeader("Pokok Awal").setTextAlign(ColumnTextAlign.END).setWidth("112px").setFlexGrow(0);
        g.addColumn(r -> r.carryover() ? r.sisaAwalTahun().formatPlain() : "-").setHeader("Sisa " + prevFy).setTextAlign(ColumnTextAlign.END).setWidth("112px").setFlexGrow(0);
        g.addColumn(r -> r.bayarPokokFy().formatPlain()).setHeader("Byr Pokok").setTextAlign(ColumnTextAlign.END).setWidth("108px").setFlexGrow(0);
        g.addColumn(r -> r.bayarBungaFy().formatPlain()).setHeader("Byr Bunga").setTextAlign(ColumnTextAlign.END).setWidth("108px").setFlexGrow(0);
        g.addColumn(r -> r.angsuranKe() + "X").setHeader("Ke").setTextAlign(ColumnTextAlign.CENTER).setWidth("56px").setFlexGrow(0);
        g.addColumn(r -> r.sisaPokokAkhir().formatRupiah()).setHeader("Sisa " + fy).setTextAlign(ColumnTextAlign.END).setWidth("130px").setFlexGrow(0);
        g.addComponentColumn(r -> {
            Span b = new Span(r.status());
            b.addClassName("LUNAS".equals(r.status()) ? "kop-badge-ok" : "kop-badge-warn");
            return b;
        }).setHeader("Status").setWidth("82px").setFlexGrow(0);

        PaginationBar[] ref = new PaginationBar[1];
        java.util.function.BiConsumer<Integer, Integer> load = (page, size) -> {
            String q = search.getValue() == null ? "" : search.getValue().trim().toLowerCase(Locale.ROOT);
            String sec = secFilter.getValue() == null ? "Semua" : secFilter.getValue();
            List<NominatifKomparadorRow> filtered = allRows.stream().filter(r -> {
                if (sec.startsWith("Carryover") && !r.carryover()) return false;
                if (sec.startsWith("Baru") && r.carryover()) return false;
                if (q.isEmpty()) return true;
                return r.namaPemodal().toLowerCase(Locale.ROOT).contains(q)
                        || r.kodeTranche().toLowerCase(Locale.ROOT).contains(q);
            }).toList();
            int from = Math.min((page - 1) * size, filtered.size());
            int to = Math.min(from + size, filtered.size());
            g.setItems(filtered.subList(from, to));
            ref[0].update(filtered.size());
        };
        PaginationBar pager = new PaginationBar(load);
        pager.addClassName("no-print");
        ref[0] = pager;
        search.addValueChangeListener(e -> load.accept(1, pager.getPageSize()));
        secFilter.addValueChangeListener(e -> load.accept(1, pager.getPageSize()));
        load.accept(1, pager.getPageSize());

        card.add(heading, sub, miniGrid, hdr, g, pager);
        panelKomparador.add(card);
    }

    // ==================== TAB: NERACA LAJUR (10 KOLOM) ====================

    private void renderNeracaLajur() {
        panelNeracaLajur.removeAll();
        int fy = selectedYear();
        NeracaLajurReport nl = reportingService.getNeracaLajur(fy);

        Div card = new Div();
        card.addClassName("kop-card");
        card.setWidthFull();

        HorizontalLayout hdr = new HorizontalLayout();
        hdr.setWidthFull();
        hdr.setAlignItems(Alignment.CENTER);
        H3 title = new H3("Neraca Lajur (10 Kolom / Worksheet) — TA " + fy);
        title.getStyle().set("margin", "0");
        Span badge = new Span(nl.isAllBalanced() ? "SEMUA KOLOM SEIMBANG" : "ADA KOLOM TIDAK SEIMBANG");
        badge.addClassName(nl.isAllBalanced() ? "kop-badge-ok" : "kop-badge-err");
        Anchor dlPdf = pdfDownloadLink("Export PDF", "neraca-lajur-" + fy + ".pdf", () -> pdfWriter.exportNeracaLajur(nl));
        Anchor dlXlsx = excelDownloadLink("Export Excel", "neraca-lajur-" + fy + ".xlsx", () -> excelWriter.exportNeracaLajur(nl));
        HorizontalLayout right = new HorizontalLayout(badge, dlPdf, dlXlsx);
        right.setAlignItems(Alignment.CENTER);
        right.setSpacing(true);
        right.getStyle().set("flex-wrap", "wrap");
        hdr.add(title, right);
        hdr.expand(title);
        hdr.getStyle().set("margin-bottom", "0.75rem").set("flex-wrap", "wrap").set("gap", "0.5rem");

        Grid<NeracaLajurRow> g = new Grid<>();
        g.setWidthFull();
        g.addThemeVariants(GridVariant.LUMO_COMPACT, GridVariant.LUMO_ROW_STRIPES, GridVariant.LUMO_NO_BORDER);
        g.setHeight("480px");
        g.addColumn(NeracaLajurRow::accountCode).setHeader("Kode").setWidth("64px").setFlexGrow(0).setFrozen(true);
        g.addColumn(NeracaLajurRow::accountName).setHeader("Nama Perkiraan").setWidth("220px").setFlexGrow(1).setFrozen(true);
        addNlPairCols(g, "Lalu", NeracaLajurRow::laluD, NeracaLajurRow::laluK);
        addNlPairCols(g, "Mutasi", NeracaLajurRow::mutasiD, NeracaLajurRow::mutasiK);
        addNlPairCols(g, "Percobaan", NeracaLajurRow::percobaanD, NeracaLajurRow::percobaanK);
        addNlPairCols(g, "Sisa", NeracaLajurRow::sisaD, NeracaLajurRow::sisaK);
        addNlPairCols(g, "Penyes.", NeracaLajurRow::penyesuaianD, NeracaLajurRow::penyesuaianK);
        addNlPairCols(g, "Stlh Dises.", NeracaLajurRow::disesuaikanD, NeracaLajurRow::disesuaikanK);
        addNlPairCols(g, "R/L", NeracaLajurRow::rugiLabaD, NeracaLajurRow::rugiLabaK);
        addNlPairCols(g, "Akhir", NeracaLajurRow::akhirD, NeracaLajurRow::akhirK);
        g.setItems(nl.rows());

        Div shuLine = totalLine("SHU Bersih TA " + fy + " (R/L Kredit − R/L Debit)", nl.shuBersih().formatRupiah());
        shuLine.getStyle().set("background", "var(--kop-primary-soft)").set("color", "var(--kop-primary)");
        card.add(hdr, g, shuLine);
        panelNeracaLajur.add(card);
    }

    private void addNlPairCols(Grid<NeracaLajurRow> g, String label,
                               java.util.function.Function<NeracaLajurRow, Money> debitFn,
                               java.util.function.Function<NeracaLajurRow, Money> creditFn) {
        g.addColumn(r -> { Money m = debitFn.apply(r); return m.isZero() ? "" : m.formatPlain(); })
                .setHeader(label + " D").setTextAlign(ColumnTextAlign.END).setPartNameGenerator(r -> "tabular-nums").setWidth("102px").setFlexGrow(0);
        g.addColumn(r -> { Money m = creditFn.apply(r); return m.isZero() ? "" : m.formatPlain(); })
                .setHeader(label + " K").setTextAlign(ColumnTextAlign.END).setPartNameGenerator(r -> "tabular-nums").setWidth("102px").setFlexGrow(0);
    }

    // ==================== TAB 8: SHU RAT & TUTUP BUKU ====================

    private void renderShuRat() {
        panelShu.removeAll();
        int fy = selectedYear();
        YearEndProvisionPreview prov = shuRatService.previewYearEndProvisions(fy);
        ShuAllocationPlan plan = shuRatService.simulateShu(fy);

        // Pre-SHU Year-End Provisions Card
        Div provCard = new Div();
        provCard.addClassName("kop-card");
        provCard.setWidthFull();
        provCard.getStyle().set("margin-bottom", "1rem");

        HorizontalLayout pHdr = new HorizontalLayout();
        pHdr.setWidthFull();
        pHdr.setAlignItems(Alignment.CENTER);
        H3 pTitle = new H3("Provisi Akhir Tahun (Pra-SHU) — TA " + fy);
        pTitle.getStyle().set("margin", "0");
        Span pBadge = new Span(prov.alreadyPosted() ? "PROVISI SUDAH DIPOSTING"
                : prov.fiscalYearClosed() ? "TAHUN BUKU DITUTUP" : "BELUM DIPOSTING");
        pBadge.addClassName(prov.alreadyPosted() ? "kop-badge-ok" : "kop-badge-warn");
        pHdr.add(pTitle, pBadge);
        pHdr.expand(pTitle);

        Paragraph pNote = new Paragraph(
                "Dihitung sebelum SHU Bersih: PPh Final (" + String.format("%.2f%%", prov.pphFinalPersen())
                        + " × omzet bruto → Dr 5103 / Cr 2103) dan Penyisihan Insentif Pengurus & Pengawas ("
                        + String.format("%.2f%%", prov.insentifPpPersen()) + " × total kas masuk → Dr 5105 / Cr 2307)."
        );
        pNote.getStyle().set("color", "var(--kop-muted)").set("font-size", "0.82rem").set("margin", "0.35rem 0 0.75rem 0");

        Div pGrid = new Div();
        pGrid.addClassName("kop-mini-grid");
        pGrid.add(
                miniCard("Omzet Bruto (Dasar PPh)", prov.defaultPphBase().formatRupiah()),
                miniCard("PPh Final (" + String.format("%.2f%%", prov.pphFinalPersen()) + ")", prov.pphFinalAmount().formatRupiah()),
                miniCard("Kas Masuk (Dasar Insentif)", prov.defaultInsentifBase().formatRupiah()),
                miniCard("Insentif PP (" + String.format("%.2f%%", prov.insentifPpPersen()) + ")", prov.insentifPpAmount().formatRupiah()),
                miniCard("SHU Sebelum Provisi", prov.shuSebelumProvisi().formatRupiah()),
                miniCard("Estimasi SHU Setelah Provisi", prov.shuSetelahProvisi().formatRupiah())
        );

        Button postProvBtn = new Button("Posting Provisi Akhir Tahun", VaadinIcon.CALC_BOOK.create(),
                e -> openProvisionDialog(fy, prov));
        postProvBtn.addThemeVariants(ButtonVariant.LUMO_CONTRAST, ButtonVariant.LUMO_SMALL);
        postProvBtn.setEnabled(canClose() && !prov.alreadyPosted() && !prov.fiscalYearClosed());
        postProvBtn.getStyle().set("margin-top", "0.75rem");
        provCard.add(pHdr, pNote, pGrid, postProvBtn);

        Div summaryCard = new Div();
        summaryCard.addClassName("kop-card");
        summaryCard.setWidthFull();
        summaryCard.getStyle().set("margin-bottom", "1rem");

        HorizontalLayout hdr = new HorizontalLayout();
        hdr.setWidthFull();
        hdr.setAlignItems(Alignment.CENTER);
        H3 title = new H3("Simulasi & Kapitalisasi SHU RAT — TA " + fy);
        title.getStyle().set("margin", "0");

        String statusText = plan.fiscalYearClosed() ? "TAHUN BUKU DITUTUP"
                : plan.alreadyPosted() ? "SHU SUDAH DIKAPITALISASI"
                : plan.shuBersih().isPositive() ? "SIAP DIPOSTING (NON-TUNAI)" : "SHU BELUM POSITIF";
        Span statusBadge = new Span(statusText);
        statusBadge.addClassName(plan.fiscalYearClosed() || plan.alreadyPosted() ? "kop-badge-ok"
                : plan.shuBersih().isPositive() ? "kop-badge-ok" : "kop-badge-warn");
        Anchor dlShuPdf = pdfDownloadLink(
                "Export PDF SHU RAT",
                "shu-rat-" + fy + ".pdf",
                () -> pdfWriter.exportShuRat(plan)
        );
        HorizontalLayout hdrRight = new HorizontalLayout(statusBadge, dlShuPdf);
        hdrRight.setAlignItems(Alignment.CENTER);
        hdrRight.setSpacing(true);
        hdr.add(title, hdrRight);
        hdr.expand(title);

        Paragraph note = new Paragraph(
                "Kapitalisasi SHU RAT diposting secara NON-TUNAI (Dr 3301 SHU Tahun Berjalan / Cr 2101 Simpanan Sukarela Anggota & 7 Pos Dana Cadangan). "
                        + "Saldo Kas Tunai & Bank BRI tidak berubah dan Neraca tetap SEIMBANG (Selisih Rp 0)."
        );
        note.getStyle().set("color", "var(--kop-muted)").set("font-size", "0.82rem").set("margin", "0.35rem 0 0.75rem 0");

        Div miniGrid = new Div();
        miniGrid.addClassName("kop-mini-grid");
        miniGrid.add(
                miniCard("SHU Bersih", plan.shuBersih().formatRupiah()),
                miniCard("Jasa Modal (Anggota)", plan.jasaModal().formatRupiah()),
                miniCard("Jasa Anggota (Pinjaman)", plan.jasaAnggota().formatRupiah()),
                miniCard("Dana Cadangan (3201)", plan.danaCadangan().formatRupiah()),
                miniCard("Dana Pengurus (2301)", plan.danaPengurus().formatRupiah()),
                miniCard("Dana Karyawan (2302)", plan.danaKaryawan().formatRupiah()),
                miniCard("Dana Pendidikan (2303)", plan.danaPendidikan().formatRupiah()),
                miniCard("Dana Sosial (2304)", plan.danaSosial().formatRupiah()),
                miniCard("Dana Pemb. Daerah (2305)", plan.danaPembDaerah().formatRupiah()),
                miniCard("Peny. Insentif (2306)", plan.penyisihanInsentif().formatRupiah())
        );

        boolean canPost = canClose() && !plan.alreadyPosted() && !plan.fiscalYearClosed() && plan.shuBersih().isPositive();
        Button postShuBtn = new Button("Posting Kapitalisasi SHU RAT", VaadinIcon.CHECK_CIRCLE.create(),
                e -> openCloseYearDialog(fy, false, plan));
        postShuBtn.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        postShuBtn.setEnabled(canPost);

        Button closeYearBtn = new Button("Tutup Buku & Buka TA " + (fy + 1), VaadinIcon.LOCK.create(),
                e -> openCloseYearDialog(fy, true, plan));
        closeYearBtn.addThemeVariants(ButtonVariant.LUMO_SUCCESS, ButtonVariant.LUMO_PRIMARY);
        closeYearBtn.setEnabled(canPost);

        HorizontalLayout actions = new HorizontalLayout(postShuBtn, closeYearBtn);
        actions.getStyle().set("margin-top", "0.85rem").set("flex-wrap", "wrap");

        summaryCard.add(hdr, note, miniGrid, totalLine("Total Alokasi 9 Komponen SHU", plan.totalAllocated().formatRupiah()), actions);

        Div memberCard = new Div();
        memberCard.addClassName("kop-card");
        memberCard.setWidthFull();
        H3 mTitle = new H3("Rincian Jasa Modal & Jasa Anggota per Anggota");
        mTitle.getStyle().set("margin", "0 0 0.65rem 0").set("font-size", "0.98rem");

        Grid<MemberShuShare> g = new Grid<>();
        g.setWidthFull();
        g.addThemeVariants(GridVariant.LUMO_COMPACT, GridVariant.LUMO_ROW_STRIPES, GridVariant.LUMO_NO_BORDER);
        g.setHeight("360px");
        g.addColumn(r -> String.format("%03d", r.noAnggota())).setHeader("No. Agt").setWidth("76px").setFlexGrow(0);
        g.addColumn(MemberShuShare::nama).setHeader("Nama Anggota").setFlexGrow(1);
        g.addColumn(r -> r.modalBasis().formatPlain()).setHeader("Basis Simpanan").setTextAlign(ColumnTextAlign.END).setWidth("125px").setFlexGrow(0);
        g.addColumn(r -> r.jasaBasis().formatPlain()).setHeader("Basis Pinjaman").setTextAlign(ColumnTextAlign.END).setWidth("125px").setFlexGrow(0);
        g.addColumn(r -> r.jasaModal().formatPlain()).setHeader("Jasa Modal").setTextAlign(ColumnTextAlign.END).setWidth("115px").setFlexGrow(0);
        g.addColumn(r -> r.jasaAnggota().formatPlain()).setHeader("Jasa Anggota").setTextAlign(ColumnTextAlign.END).setWidth("115px").setFlexGrow(0);
        g.addColumn(r -> r.totalShare().formatRupiah()).setHeader("Masuk Sukarela").setTextAlign(ColumnTextAlign.END).setWidth("140px").setFlexGrow(0);

        PaginationBar pager = wireInMemoryPager(g, plan.memberShares());
        memberCard.add(mTitle, g, pager);

        panelShu.add(provCard, summaryCard, memberCard);
    }

    private void openProvisionDialog(int fy, YearEndProvisionPreview prov) {
        Dialog d = new Dialog();
        d.setHeaderTitle("Posting Provisi Akhir Tahun — TA " + fy);
        d.setWidth("480px");

        DatePicker postDate = new DatePicker("Tanggal Jurnal Provisi");
        postDate.setValue(LocalDate.of(fy, 12, 31));
        postDate.setWidthFull();

        com.vaadin.flow.component.textfield.NumberField pphBaseField = new com.vaadin.flow.component.textfield.NumberField(
                String.format("Dasar Omzet Bruto PPh Final (%.2f%%)", prov.pphFinalPersen()));
        pphBaseField.setValue((double) prov.defaultPphBase().rupiah());
        pphBaseField.setWidthFull();

        com.vaadin.flow.component.textfield.NumberField insBaseField = new com.vaadin.flow.component.textfield.NumberField(
                String.format("Dasar Kas Masuk Insentif PP (%.2f%%)", prov.insentifPpPersen()));
        insBaseField.setValue((double) prov.defaultInsentifBase().rupiah());
        insBaseField.setWidthFull();

        Paragraph previewLbl = new Paragraph();
        previewLbl.getStyle().set("font-size", "0.84rem").set("font-weight", "600");
        Runnable refreshPrev = () -> {
            long pb = pphBaseField.getValue() == null ? 0L : Math.round(pphBaseField.getValue());
            long ib = insBaseField.getValue() == null ? 0L : Math.round(insBaseField.getValue());
            long pphAmt = Math.round(pb * prov.pphFinalPersen() / 100.0);
            long insAmt = Math.round(ib * prov.insentifPpPersen() / 100.0);
            previewLbl.setText("Akan diposting: PPh Final " + Money.of(pphAmt).formatRupiah()
                    + " + Insentif PP " + Money.of(insAmt).formatRupiah()
                    + " → SHU Bersih " + prov.shuSebelumProvisi().minus(Money.of(pphAmt + insAmt)).formatRupiah());
        };
        pphBaseField.addValueChangeListener(e -> refreshPrev.run());
        insBaseField.addValueChangeListener(e -> refreshPrev.run());
        refreshPrev.run();

        d.add(new VerticalLayout(postDate, pphBaseField, insBaseField, previewLbl));

        Button cancel = new Button("Batal", e -> d.close());
        Button ok = new Button("Ya, Posting Provisi", e -> {
            try {
                Money pphBase = Money.of(pphBaseField.getValue() == null ? 0L : Math.round(pphBaseField.getValue()));
                Money insBase = Money.of(insBaseField.getValue() == null ? 0L : Math.round(insBaseField.getValue()));
                YearEndProvisionResult res = shuRatService.postYearEndProvisions(
                        fy, postDate.getValue(), pphBase, insBase, currentActor());
                d.close();
                Notification.show("Provisi " + res.voucherNo() + " tersimpan! PPh Final: " + res.pphFinal().formatRupiah()
                                + " • Insentif PP: " + res.insentifPp().formatRupiah(),
                        5500, Notification.Position.TOP_END)
                        .addThemeVariants(NotificationVariant.LUMO_SUCCESS);
                refreshActiveTab();
            } catch (DomainException ex) {
                Notification.show(ex.getMessage(), 6000, Notification.Position.TOP_CENTER)
                        .addThemeVariants(NotificationVariant.LUMO_ERROR);
            }
        });
        ok.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        d.getFooter().add(cancel, ok);
        d.open();
    }

    private void openCloseYearDialog(int fy, boolean rollForward, ShuAllocationPlan plan) {
        Dialog d = new Dialog();
        d.setHeaderTitle(rollForward
                ? "Tutup Buku TA " + fy + " & Buka TA " + (fy + 1)
                : "Posting Kapitalisasi SHU RAT TA " + fy);
        d.setWidth("460px");

        DatePicker postDate = new DatePicker("Tanggal Jurnal Penutupan");
        postDate.setValue(LocalDate.of(fy, 12, 31));
        postDate.setWidthFull();

        Paragraph p = new Paragraph(rollForward
                ? "Tindakan ini akan mengkapitalisasi SHU " + plan.shuBersih().formatRupiah()
                    + " ke Simpanan Sukarela & 7 Pos Dana (non-tunai), mengunci TA " + fy + " menjadi CLOSED, "
                    + "dan membuat jurnal Saldo Awal TA " + (fy + 1) + " secara otomatis."
                : "Tindakan ini akan memposting kapitalisasi SHU " + plan.shuBersih().formatRupiah()
                    + " secara non-tunai ke Simpanan Sukarela anggota dan 7 Pos Dana Cadangan.");
        p.getStyle().set("font-size", "0.84rem");

        d.add(new VerticalLayout(p, postDate));

        Button cancel = new Button("Batal", e -> d.close());
        Button ok = new Button(rollForward ? "Ya, Tutup Buku & Buka TA " + (fy + 1) : "Ya, Posting SHU RAT", e -> {
            try {
                ShuCloseResult res = shuRatService.postShuCapitalizationAndClose(
                        fy, postDate.getValue(), rollForward, currentActor()
                );
                d.close();
                Notification.show("SHU RAT " + res.shuVoucherNo() + " tersimpan untuk " + res.capitalizedMembers() + " anggota!"
                                + (res.openingVoucherNextYear() != null ? " Saldo Awal: " + res.openingVoucherNextYear() : ""),
                        5500, Notification.Position.TOP_END)
                        .addThemeVariants(NotificationVariant.LUMO_SUCCESS);
                List<Integer> years = reportingService.listFiscalYears();
                yearCombo.setItems(years);
                yearCombo.setValue(rollForward && years.contains(fy + 1) ? fy + 1 : fy);
                refreshActiveTab();
            } catch (DomainException ex) {
                Notification.show(ex.getMessage(), 6000, Notification.Position.TOP_CENTER)
                        .addThemeVariants(NotificationVariant.LUMO_ERROR);
            }
        });
        ok.addThemeVariants(rollForward ? ButtonVariant.LUMO_SUCCESS : ButtonVariant.LUMO_PRIMARY, ButtonVariant.LUMO_PRIMARY);
        d.getFooter().add(cancel, ok);
        d.open();
    }

    // ==================== HELPERS ====================

    private Anchor pdfDownloadLink(String buttonLabel, String fileName, Supplier<byte[]> bytesSupplier) {
        DownloadHandler handler = event -> {
            byte[] bytes = bytesSupplier.get();
            event.attachment(fileName);
            event.setContentType(PDF_MIME);
            event.setContentLength(bytes.length);
            event.getOutputStream().write(bytes);
        };
        Anchor a = new Anchor(handler, "");
        a.addClassName("no-print");
        Button b = new Button(buttonLabel, VaadinIcon.FILE_TEXT.create());
        b.addThemeVariants(ButtonVariant.LUMO_SMALL, ButtonVariant.LUMO_CONTRAST);
        b.getStyle().set("margin", "0");
        a.add(b);
        return a;
    }

    private Anchor excelDownloadLink(String buttonLabel, String fileName, Supplier<byte[]> bytesSupplier) {
        DownloadHandler handler = event -> {
            byte[] bytes = bytesSupplier.get();
            event.attachment(fileName);
            event.setContentType(XLSX_MIME);
            event.setContentLength(bytes.length);
            event.getOutputStream().write(bytes);
        };
        Anchor a = new Anchor(handler, "");
        a.addClassName("no-print");
        Button b = new Button(buttonLabel, VaadinIcon.DOWNLOAD.create());
        b.addThemeVariants(ButtonVariant.LUMO_SMALL, ButtonVariant.LUMO_PRIMARY);
        b.getStyle().set("margin", "0");
        a.add(b);
        return a;
    }

    private <T> PaginationBar wireInMemoryPager(Grid<T> grid, List<T> allItems) {
        return wireInMemoryPager(grid, allItems, 20);
    }

    private <T> PaginationBar wireInMemoryPager(Grid<T> grid, List<T> allItems, int defaultPageSize) {
        PaginationBar[] ref = new PaginationBar[1];
        java.util.function.BiConsumer<Integer, Integer> load = (page, size) -> {
            int from = Math.min((page - 1) * size, allItems.size());
            int to = Math.min(from + size, allItems.size());
            grid.setItems(allItems.subList(from, to));
            ref[0].update(allItems.size());
        };
        PaginationBar pager = new PaginationBar(load);
        pager.addClassName("no-print");
        pager.setPageSize(defaultPageSize);
        ref[0] = pager;
        load.accept(1, pager.getPageSize());
        return pager;
    }

    private <T> PaginationBar wireFilterablePager(
            Grid<T> grid, List<T> allItems, TextField search,
            java.util.function.BiPredicate<T, String> matcher
    ) {
        PaginationBar[] ref = new PaginationBar[1];
        java.util.function.BiConsumer<Integer, Integer> load = (page, size) -> {
            String q = search.getValue() == null ? "" : search.getValue().trim().toLowerCase(Locale.ROOT);
            List<T> filtered = q.isEmpty() ? allItems : allItems.stream().filter(item -> matcher.test(item, q)).toList();
            int from = Math.min((page - 1) * size, filtered.size());
            int to = Math.min(from + size, filtered.size());
            grid.setItems(filtered.subList(from, to));
            ref[0].update(filtered.size());
        };
        PaginationBar pager = new PaginationBar(load);
        pager.addClassName("no-print");
        ref[0] = pager;
        search.addValueChangeListener(e -> load.accept(1, pager.getPageSize()));
        load.accept(1, pager.getPageSize());
        return pager;
    }

    private Div labeledGridBox(String heading, Grid<?> grid, String totalLabel, String totalAmt) {
        Div wrap = new Div();
        wrap.setWidthFull();
        H3 h = new H3(heading);
        h.getStyle().set("font-size", "0.94rem").set("margin", "0 0 0.45rem 0");
        wrap.add(h, grid, totalLine(totalLabel, totalAmt));
        return wrap;
    }

    private Div miniCard(String label, String val) {
        Div mc = new Div();
        mc.addClassName("kop-mini-card");
        Div l = new Div(label);
        l.addClassName("kop-mini-label");
        Div v = new Div(val);
        v.addClassName("kop-mini-value");
        mc.add(l, v);
        return mc;
    }

    private Div totalLine(String label, String amount) {
        Div d = new Div();
        d.getStyle()
                .set("display", "flex")
                .set("justify-content", "space-between")
                .set("padding", "0.6rem 0.75rem")
                .set("margin-top", "0.4rem")
                .set("background", "#f8fafc")
                .set("border-radius", "8px")
                .set("font-weight", "700")
                .set("font-size", "0.86rem")
                .set("font-variant-numeric", "tabular-nums");
        d.add(new Span(label), new Span(amount));
        return d;
    }

    private boolean canClose() {
        var maybe = authContext.getAuthenticatedUser(UserDetails.class);
        if (maybe.isEmpty()) return false;
        AppUser u = userRepository.findByUsername(maybe.get().getUsername()).orElse(null);
        return u != null && (u.role() == UserRole.BENDAHARA || u.role() == UserRole.KETUA);
    }

    private boolean canEditNoKas() {
        var maybe = authContext.getAuthenticatedUser(UserDetails.class);
        if (maybe.isEmpty()) return false;
        AppUser u = userRepository.findByUsername(maybe.get().getUsername()).orElse(null);
        return u != null && (u.role() == UserRole.BENDAHARA || u.role() == UserRole.KETUA || u.role() == UserRole.SEKRETARIS);
    }

    private String currentActor() {
        return authContext.getAuthenticatedUser(UserDetails.class)
                .map(UserDetails::getUsername).orElse("system");
    }
}
