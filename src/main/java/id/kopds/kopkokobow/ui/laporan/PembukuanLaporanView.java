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
import id.kopds.kopkokobow.accounting.application.AccountingService.AccountLine;
import id.kopds.kopkokobow.accounting.application.AccountingService.NeracaSnapshot;
import id.kopds.kopkokobow.accounting.application.AccountingService.PhuSnapshot;
import id.kopds.kopkokobow.accounting.domain.JournalEntry;
import id.kopds.kopkokobow.reporting.application.ReportingQueryService;
import id.kopds.kopkokobow.reporting.application.ShuRatService;
import id.kopds.kopkokobow.reporting.application.ShuRatService.ShuCloseResult;
import id.kopds.kopkokobow.reporting.domain.AccountLedgerItem;
import id.kopds.kopkokobow.reporting.domain.BuktiPenerimaanKasReport;
import id.kopds.kopkokobow.reporting.domain.BuktiPenerimaanKasRow;
import id.kopds.kopkokobow.reporting.domain.DaftarPeminjamReport;
import id.kopds.kopkokobow.reporting.domain.DaftarPeminjamRow;
import id.kopds.kopkokobow.reporting.domain.KontrolIuranRow;
import id.kopds.kopkokobow.reporting.domain.MemberShuShare;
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
    private final transient ReportingQueryService reportingService;
    private final transient ShuRatService shuRatService;
    private final transient PoiExcelReportWriter excelWriter;
    private final transient PdfReportWriter pdfWriter;
    private final transient UserRepository userRepository;
    private final transient AuthenticationContext authContext;

    private final ComboBox<Integer> yearCombo = new ComboBox<>("Tahun Buku");
    private final ComboBox<String> monthCombo = new ComboBox<>("Filter Bulan (Tabelaris)");

    private final Div panelPhuNeraca = new Div();
    private final Div panelTabelaris = new Div();
    private final Div panelSimpanan = new Div();
    private final Div panelUtang = new Div();
    private final Div panelKontrol = new Div();
    private final Div panelShu = new Div();
    private final Div panelBuktiKas = new Div();
    private final Div panelDaftarPeminjam = new Div();
    private final Div panelMonitor = new Div();

    private Tab tabPhu;
    private Tab tabTabelaris;
    private Tab tabSimpanan;
    private Tab tabUtang;
    private Tab tabKontrol;
    private Tab tabShu;
    private Tab tabBuktiKas;
    private Tab tabDaftarPeminjam;
    private Tab tabMonitor;
    private Tabs tabs;

    private boolean tabelarisMasuk = true;

    public PembukuanLaporanView(
            AccountingService accountingService,
            ReportingQueryService reportingService,
            ShuRatService shuRatService,
            PoiExcelReportWriter excelWriter,
            PdfReportWriter pdfWriter,
            UserRepository userRepository,
            AuthenticationContext authContext
    ) {
        this.accountingService = accountingService;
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

        tabPhu = new Tab(VaadinIcon.SCALE.create(), new Span("PHU & Neraca"));
        tabTabelaris = new Tab(VaadinIcon.TABLE.create(), new Span("Tabelaris Kas"));
        tabSimpanan = new Tab(VaadinIcon.PIGGY_BANK.create(), new Span("Nominatif Simpanan (1771-V)"));
        tabUtang = new Tab(VaadinIcon.CLIPBOARD_TEXT.create(), new Span("Nominatif Utang"));
        tabKontrol = new Tab(VaadinIcon.CALENDAR.create(), new Span("Kontrol Iuran 12 Bln"));
        tabBuktiKas = new Tab(VaadinIcon.CLIPBOARD_CHECK.create(), new Span("Bukti Penerimaan Kas"));
        tabDaftarPeminjam = new Tab(VaadinIcon.LIST_OL.create(), new Span("Daftar Peminjam"));
        tabMonitor = new Tab(VaadinIcon.EYE.create(), new Span("Monitor Transaksi"));
        tabShu = new Tab(VaadinIcon.TROPHY.create(), new Span("SHU RAT & Tutup Buku"));

        tabs = new Tabs(tabPhu, tabTabelaris, tabSimpanan, tabUtang, tabKontrol, tabBuktiKas, tabDaftarPeminjam, tabMonitor, tabShu);
        tabs.setWidthFull();
        tabs.addClassName("no-print");

        for (Div p : new Div[]{panelPhuNeraca, panelTabelaris, panelSimpanan, panelUtang, panelKontrol, panelBuktiKas, panelDaftarPeminjam, panelMonitor, panelShu}) {
            p.setWidthFull();
            p.setVisible(false);
        }
        panelPhuNeraca.setVisible(true);

        tabs.addSelectedChangeListener(e -> refreshActiveTab());

        add(tabs, panelPhuNeraca, panelTabelaris, panelSimpanan, panelUtang, panelKontrol, panelBuktiKas, panelDaftarPeminjam, panelMonitor, panelShu);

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

        Button printBtn = new Button("Cetak Laporan", VaadinIcon.PRINT.create(),
                e -> UI.getCurrent().getPage().executeJs("window.print();"));
        printBtn.getStyle().set("margin", "0");

        Div spacer = new Div();
        HorizontalLayout row = new HorizontalLayout(yearCombo, monthCombo, spacer, printBtn);
        row.setWidthFull();
        row.setSpacing(true);
        row.setAlignItems(Alignment.END);
        row.expand(spacer);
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
        Tab sel = tabs.getSelectedTab();
        panelPhuNeraca.setVisible(sel == tabPhu);
        panelTabelaris.setVisible(sel == tabTabelaris);
        panelSimpanan.setVisible(sel == tabSimpanan);
        panelUtang.setVisible(sel == tabUtang);
        panelKontrol.setVisible(sel == tabKontrol);
        panelBuktiKas.setVisible(sel == tabBuktiKas);
        panelDaftarPeminjam.setVisible(sel == tabDaftarPeminjam);
        panelMonitor.setVisible(sel == tabMonitor);
        panelShu.setVisible(sel == tabShu);

        if (sel == tabPhu) renderPhuNeraca();
        else if (sel == tabTabelaris) renderTabelaris();
        else if (sel == tabSimpanan) renderNominatifSimpanan();
        else if (sel == tabUtang) renderNominatifUtang();
        else if (sel == tabKontrol) renderKontrolIuran();
        else if (sel == tabBuktiKas) renderBuktiPenerimaanKas();
        else if (sel == tabDaftarPeminjam) renderDaftarPeminjam();
        else if (sel == tabMonitor) renderMonitorTransaksi();
        else if (sel == tabShu) renderShuRat();
    }

    private void renderMonitorTransaksi() {
        panelMonitor.removeAll();
        panelMonitor.add(new MonitorTransaksiPanel(reportingService, pdfWriter, excelWriter));
    }

    // ==================== TAB 1: PHU & NERACA ====================

    private void renderPhuNeraca() {
        panelPhuNeraca.removeAll();
        int fy = selectedYear();
        PhuSnapshot phu = accountingService.getPhuSnapshot(fy);
        NeracaSnapshot neraca = accountingService.getNeracaSnapshot(fy);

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
                () -> excelWriter.exportPhuNeraca(fy, phu, neraca)
        );
        Anchor dlPhuPdf = pdfDownloadLink(
                "Export PDF",
                "phu-neraca-" + fy + ".pdf",
                () -> pdfWriter.exportPhuNeraca(fy, phu, neraca)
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
        H3 nTitle = new H3("Neraca Posisi Keuangan — TA " + fy);
        nTitle.getStyle().set("margin", "0");
        Span badge = new Span(neraca.isBalanced()
                ? "SEIMBANG • Selisih " + neraca.selisih().formatRupiah()
                : "TIDAK SEIMBANG • Selisih " + neraca.selisih().formatRupiah());
        badge.addClassName(neraca.isBalanced() ? "kop-badge-ok" : "kop-badge-err");
        nHdr.add(nTitle, badge);
        nHdr.expand(nTitle);

        Paragraph hint = new Paragraph("Klik baris akun mana saja untuk melihat buku besar (drill-down jurnal) akun tersebut.");
        hint.getStyle().set("color", "var(--kop-muted)").set("font-size", "0.8rem").set("margin", "0.3rem 0 0.7rem 0");

        Div gridWrap = new Div();
        gridWrap.addClassName("kop-section-grid");
        var pasivaList = new ArrayList<AccountLine>();
        pasivaList.addAll(neraca.liabilitiesAndReserves());
        pasivaList.addAll(neraca.equities());

        gridWrap.add(
                labeledGridBox("Aktiva", createClickableAccountGrid(fy, neraca.assets(), "300px"), "Total Aktiva", neraca.totalAktiva().formatRupiah()),
                labeledGridBox("Pasiva (Kewajiban, Cadangan & Ekuitas)", createClickableAccountGrid(fy, pasivaList, "300px"), "Total Pasiva", neraca.totalPasiva().formatRupiah())
        );
        neracaCard.add(nHdr, hint, gridWrap);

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

        List<TabelarisRow> rows = tabelarisMasuk
                ? reportingService.getTabelarisKasMasuk(fy, month)
                : reportingService.getTabelarisKasKeluar(fy, month);

        String baseName = (tabelarisMasuk ? "tabelaris-kas-masuk-" : "tabelaris-kas-keluar-")
                + fy + (month == null ? "" : "-" + String.format("%02d", month));
        Anchor dl = excelDownloadLink(
                "Export Excel Tabelaris",
                baseName + ".xlsx",
                () -> excelWriter.exportTabelaris(fy, month, tabelarisMasuk, rows)
        );
        Anchor dlPdf = pdfDownloadLink(
                "Export PDF",
                baseName + ".pdf",
                () -> pdfWriter.exportTabelaris(fy, month, tabelarisMasuk, rows)
        );

        Div spacer = new Div();
        HorizontalLayout hdr = new HorizontalLayout(btnMasuk, btnKeluar, spacer, dlPdf, dl);
        hdr.setWidthFull();
        hdr.setAlignItems(Alignment.CENTER);
        hdr.expand(spacer);
        hdr.getStyle().set("margin-bottom", "0.75rem").set("flex-wrap", "wrap").set("gap", "0.5rem");

        Grid<TabelarisRow> g = new Grid<>();
        g.setWidthFull();
        g.addThemeVariants(GridVariant.LUMO_COMPACT, GridVariant.LUMO_ROW_STRIPES, GridVariant.LUMO_NO_BORDER);
        g.setHeight("430px");
        g.addColumn(TabelarisRow::voucherNo).setHeader("No. Bukti").setWidth("160px").setFlexGrow(0).setFrozen(true);
        g.addColumn(r -> r.entryDate().toString()).setHeader("Tanggal").setWidth("98px").setFlexGrow(0);
        g.addColumn(TabelarisRow::description).setHeader("Uraian").setWidth("220px").setFlexGrow(1);
        g.addColumn(r -> r.cashAmount().formatPlain()).setHeader(tabelarisMasuk ? "Kas/Bank Masuk" : "Kas/Bank Keluar")
                .setTextAlign(ColumnTextAlign.END).setPartNameGenerator(r -> "tabular-nums").setWidth("125px").setFlexGrow(0);

        String[] codes = tabelarisMasuk ? PoiExcelReportWriter.MASUK_COLS : PoiExcelReportWriter.KELUAR_COLS;
        String[] labels = tabelarisMasuk ? PoiExcelReportWriter.MASUK_HEADERS : PoiExcelReportWriter.KELUAR_HEADERS;
        for (int i = 0; i < codes.length; i++) {
            String c = codes[i];
            g.addColumn(r -> {
                Money m = r.amountFor(c);
                return m.isPositive() ? m.formatPlain() : "";
            }).setHeader(labels[i]).setTextAlign(ColumnTextAlign.END)
                    .setPartNameGenerator(r -> "tabular-nums").setWidth("102px").setFlexGrow(0);
        }

        PaginationBar pager = wireInMemoryPager(g, rows);
        long sumCash = rows.stream().mapToLong(r -> r.cashAmount().rupiah()).sum();
        card.add(hdr, g, pager, totalLine(
                (tabelarisMasuk ? "Total Kas/Bank Masuk" : "Total Kas/Bank Keluar") + " (" + rows.size() + " transaksi)",
                Money.of(sumCash).formatRupiah()
        ));
        panelTabelaris.add(card);
    }

    // ==================== TAB 3: NOMINATIF SIMPANAN (1771-V) ====================

    private void renderNominatifSimpanan() {
        panelSimpanan.removeAll();
        int fy = selectedYear();
        List<NominatifSimpananRow> allRows = reportingService.getNominatifSimpanan();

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
                "Export Excel 1771-V",
                "nominatif-simpanan-1771v-" + fy + ".xlsx",
                () -> excelWriter.exportNominatifSimpanan1771V(fy, allRows)
        );
        Anchor dlPdf = pdfDownloadLink(
                "Export PDF",
                "nominatif-simpanan-1771v-" + fy + ".pdf",
                () -> pdfWriter.exportNominatifSimpanan1771V(fy, allRows)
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

        Grid<NominatifSimpananRow> g = new Grid<>();
        g.setWidthFull();
        g.addThemeVariants(GridVariant.LUMO_COMPACT, GridVariant.LUMO_ROW_STRIPES, GridVariant.LUMO_NO_BORDER);
        g.setHeight("420px");
        g.addColumn(NominatifSimpananRow::noUrut).setHeader("Urut").setWidth("62px").setFlexGrow(0);
        g.addColumn(r -> String.format("%03d", r.noAnggota())).setHeader("No. Agt").setWidth("76px").setFlexGrow(0);
        g.addColumn(NominatifSimpananRow::nama).setHeader("Nama Anggota").setFlexGrow(1);
        g.addColumn(r -> r.pokok().formatPlain()).setHeader("Pokok").setTextAlign(ColumnTextAlign.END).setWidth("105px").setFlexGrow(0);
        g.addColumn(r -> r.wajib().formatPlain()).setHeader("Wajib").setTextAlign(ColumnTextAlign.END).setWidth("110px").setFlexGrow(0);
        g.addColumn(r -> r.swk().formatPlain()).setHeader("SWK").setTextAlign(ColumnTextAlign.END).setWidth("110px").setFlexGrow(0);
        g.addColumn(r -> r.sukarela().formatPlain()).setHeader("Sukarela").setTextAlign(ColumnTextAlign.END).setWidth("115px").setFlexGrow(0);
        g.addColumn(r -> r.crpjak().formatPlain()).setHeader("CRPJAK/DAUK").setTextAlign(ColumnTextAlign.END).setWidth("115px").setFlexGrow(0);
        g.addColumn(r -> r.total().formatRupiah()).setHeader("Total").setTextAlign(ColumnTextAlign.END).setWidth("140px").setFlexGrow(0);

        PaginationBar pager = wireFilterablePager(g, allRows, search, (r, q) ->
                r.nama().toLowerCase(Locale.ROOT).contains(q) || String.valueOf(r.noAnggota()).equals(q));

        long sumAll = allRows.stream().mapToLong(r -> r.total().rupiah()).sum();
        card.add(hdr, g, pager, totalLine("Total Seluruh Simpanan (" + allRows.size() + " anggota aktif)", Money.of(sumAll).formatRupiah()));
        panelSimpanan.add(card);
    }

    // ==================== TAB 4: NOMINATIF UTANG ====================

    private void renderNominatifUtang() {
        panelUtang.removeAll();
        int fy = selectedYear();
        List<NominatifUtangRow> allRows = reportingService.getNominatifUtang(fy);

        Div card = new Div();
        card.addClassName("kop-card");
        card.setWidthFull();

        TextField search = new TextField();
        search.setPlaceholder("Cari nama / No. PK / no. anggota...");
        search.setPrefixComponent(VaadinIcon.SEARCH.create());
        search.setClearButtonVisible(true);
        search.setWidth("260px");
        search.setValueChangeMode(ValueChangeMode.EAGER);

        Anchor dl = excelDownloadLink(
                "Export Excel Nominatif Utang",
                "nominatif-utang-" + fy + ".xlsx",
                () -> excelWriter.exportNominatifUtang(fy, allRows)
        );
        Anchor dlPdf = pdfDownloadLink(
                "Export PDF",
                "nominatif-utang-" + fy + ".pdf",
                () -> pdfWriter.exportNominatifUtang(fy, allRows)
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

        Grid<NominatifUtangRow> g = new Grid<>();
        g.setWidthFull();
        g.addThemeVariants(GridVariant.LUMO_COMPACT, GridVariant.LUMO_ROW_STRIPES, GridVariant.LUMO_NO_BORDER);
        g.setHeight("420px");
        g.addColumn(NominatifUtangRow::noPk).setHeader("No. PK").setWidth("130px").setFlexGrow(0);
        g.addColumn(r -> String.format("%03d", r.noAnggota())).setHeader("No. Agt").setWidth("75px").setFlexGrow(0);
        g.addColumn(NominatifUtangRow::nama).setHeader("Nama Peminjam").setFlexGrow(1);
        g.addColumn(r -> r.tenorBulan() + "X").setHeader("Tenor").setWidth("65px").setFlexGrow(0);
        g.addColumn(r -> r.pokokAwal().formatPlain()).setHeader("Pokok Awal").setTextAlign(ColumnTextAlign.END).setWidth("115px").setFlexGrow(0);
        g.addColumn(r -> r.bayarPokokTahunIni().formatPlain()).setHeader("Byr Pokok").setTextAlign(ColumnTextAlign.END).setWidth("110px").setFlexGrow(0);
        g.addColumn(r -> r.bayarBungaTahunIni().formatPlain()).setHeader("Byr Bunga").setTextAlign(ColumnTextAlign.END).setWidth("110px").setFlexGrow(0);
        g.addColumn(r -> r.sisaPokok().formatRupiah()).setHeader("Sisa Pokok").setTextAlign(ColumnTextAlign.END).setWidth("135px").setFlexGrow(0);
        g.addComponentColumn(r -> {
            Span b = new Span(r.status());
            b.addClassName("BERJALAN".equals(r.status()) ? "kop-badge-ok" : "kop-badge-warn");
            return b;
        }).setHeader("Status").setWidth("95px").setFlexGrow(0);

        PaginationBar pager = wireFilterablePager(g, allRows, search, (r, q) ->
                r.nama().toLowerCase(Locale.ROOT).contains(q)
                        || r.noPk().toLowerCase(Locale.ROOT).contains(q)
                        || String.valueOf(r.noAnggota()).equals(q));

        long sumSisa = allRows.stream().mapToLong(r -> r.sisaPokok().rupiah()).sum();
        card.add(hdr, g, pager, totalLine("Total Sisa Pokok Pinjaman (" + allRows.size() + " PK)", Money.of(sumSisa).formatRupiah()));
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
        noBuktiField.setValue("01 / Bend / " + BuktiPenerimaanKasReport.romanMonth(activeMonth) + " / " + fy);
        noBuktiField.setWidth("220px");

        LocalDate defaultPayDate = LocalDate.of(fy, activeMonth, Math.min(2, LocalDate.of(fy, activeMonth, 1).lengthOfMonth()));
        DatePicker tglBayarPicker = new DatePicker("Tanggal Pembayaran");
        tglBayarPicker.setValue(defaultPayDate);
        tglBayarPicker.setWidth("165px");

        DatePicker tglBukuPicker = new DatePicker("Tanggal Pembukuan");
        tglBukuPicker.setValue(defaultPayDate.plusDays(1));
        tglBukuPicker.setWidth("165px");

        Checkbox blankModeCb = new Checkbox("Mode Blangko Kosong (kolom 7–12 kosong untuk tulis tangan)");
        TextField extraNbField = new TextField("Catatan NB Tambahan (opsional)");
        extraNbField.setPlaceholder("Mis. NB tambahan di bawah tabel halaman terakhir...");
        extraNbField.setWidthFull();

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
            noBuktiField.setValue("01 / Bend / " + BuktiPenerimaanKasReport.romanMonth(m) + " / " + fy);
            LocalDate pd = LocalDate.of(fy, m, Math.min(2, LocalDate.of(fy, m, 1).lengthOfMonth()));
            tglBayarPicker.setValue(pd);
            tglBukuPicker.setValue(pd.plusDays(1));
            rebuildPreview.run();
        });
        blankModeCb.addValueChangeListener(e -> rebuildPreview.run());

        rebuildPreview.run();
        card.add(heading, sub, formRow, extraNbField, blankModeCb, contentWrap);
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
        card.add(heading, sub, formRow, blankModeCb, contentWrap);
        panelDaftarPeminjam.add(card);
    }

    // ==================== TAB 8: SHU RAT & TUTUP BUKU ====================

    private void renderShuRat() {
        panelShu.removeAll();
        int fy = selectedYear();
        ShuAllocationPlan plan = shuRatService.simulateShu(fy);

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

        panelShu.add(summaryCard, memberCard);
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
        PaginationBar[] ref = new PaginationBar[1];
        java.util.function.BiConsumer<Integer, Integer> load = (page, size) -> {
            int from = Math.min((page - 1) * size, allItems.size());
            int to = Math.min(from + size, allItems.size());
            grid.setItems(allItems.subList(from, to));
            ref[0].update(allItems.size());
        };
        PaginationBar pager = new PaginationBar(load);
        pager.addClassName("no-print");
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

    private String currentActor() {
        return authContext.getAuthenticatedUser(UserDetails.class)
                .map(UserDetails::getUsername).orElse("system");
    }
}
