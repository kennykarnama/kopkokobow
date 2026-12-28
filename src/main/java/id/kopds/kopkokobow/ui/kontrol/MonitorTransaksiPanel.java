package id.kopds.kopkokobow.ui.kontrol;

import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.grid.ColumnTextAlign;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.grid.GridVariant;
import com.vaadin.flow.component.html.Anchor;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.Paragraph;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.data.value.ValueChangeMode;
import com.vaadin.flow.server.streams.DownloadHandler;
import id.kopds.kopkokobow.accounting.application.AuditLogService;
import id.kopds.kopkokobow.accounting.application.TransactionAttachmentService;
import id.kopds.kopkokobow.accounting.domain.AuditLogEntry;
import id.kopds.kopkokobow.reporting.application.PeriodGovernanceService;
import id.kopds.kopkokobow.reporting.application.ReportingQueryService;
import id.kopds.kopkokobow.reporting.domain.PeriodSnapshotSummary;
import id.kopds.kopkokobow.reporting.domain.TransactionMonitorRow;
import id.kopds.kopkokobow.reporting.domain.TransactionMonitorRow.JournalLineDetail;
import id.kopds.kopkokobow.reporting.infrastructure.PdfReportWriter;
import id.kopds.kopkokobow.reporting.infrastructure.PoiExcelReportWriter;
import id.kopds.kopkokobow.shared.domain.Money;
import id.kopds.kopkokobow.shared.domain.PageResult;
import id.kopds.kopkokobow.ui.components.AttachmentViewerDialog;
import id.kopds.kopkokobow.ui.components.PaginationBar;

import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Read-only transaction monitoring panel for Sekretaris, Pengawas, Bendahara, and Ketua.
 * Displays all journalized cooperative transactions with Debit/Credit drill-down and PDF/Excel export.
 */
public class MonitorTransaksiPanel extends VerticalLayout {

    private static final String XLSX_MIME = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
    private static final String PDF_MIME = "application/pdf";
    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final String[] MONTH_OPTIONS = {
            "Semua Bulan", "Januari", "Februari", "Maret", "April", "Mei", "Juni",
            "Juli", "Agustus", "September", "Oktober", "November", "Desember"
    };

    private final transient ReportingQueryService reportingService;
    private final transient PdfReportWriter pdfWriter;
    private final transient PoiExcelReportWriter excelWriter;
    private final transient TransactionAttachmentService attachmentService;
    private final transient PeriodGovernanceService governanceService;
    private final transient AuditLogService auditLogService;
    private final boolean canEditAttachments;
    private final String actor;

    private final Button pillTx = new Button("Daftar Transaksi", VaadinIcon.LIST.create());
    private final Button pillAudit = new Button("Riwayat Kunci, Revisi & Audit", VaadinIcon.LOCK.create());
    private final Div txContainer = new Div();
    private final Div auditContainer = new Div();
    private String viewMode = "TX";

    private final ComboBox<Integer> yearCombo = new ComboBox<>("Tahun Buku");
    private final ComboBox<String> monthCombo = new ComboBox<>("Bulan");
    private final ComboBox<String> typeCombo = new ComboBox<>("Jenis Transaksi");
    private final ComboBox<String> statusCombo = new ComboBox<>("Status");
    private final TextField searchField = new TextField();

    private final Span inlineSummary = new Span();

    private final Grid<TransactionMonitorRow> grid = new Grid<>();
    private final PaginationBar pager;
    private Map<Long, Integer> attCounts = Map.of();

    public MonitorTransaksiPanel(
            ReportingQueryService reportingService,
            PdfReportWriter pdfWriter,
            PoiExcelReportWriter excelWriter,
            TransactionAttachmentService attachmentService,
            PeriodGovernanceService governanceService,
            AuditLogService auditLogService,
            boolean canEditAttachments,
            String actor
    ) {
        this.reportingService = reportingService;
        this.pdfWriter = pdfWriter;
        this.excelWriter = excelWriter;
        this.attachmentService = attachmentService;
        this.governanceService = governanceService;
        this.auditLogService = auditLogService;
        this.canEditAttachments = canEditAttachments;
        this.actor = actor;

        setPadding(false);
        setSpacing(false);
        setWidthFull();

        this.pager = new PaginationBar((page, size) -> loadPage(page, size));

        inlineSummary.getStyle().set("font-size", "0.84rem").set("color", "var(--kop-text)").set("font-weight", "500")
                .set("margin-top", "0.5rem").set("display", "block");

        configureFilters();
        configureGrid();

        Div pillBar = new Div(pillTx, pillAudit);
        pillBar.addClassName("kop-pill-bar");
        pillBar.getStyle().set("margin-bottom", "0.75rem");
        pillTx.addClickListener(e -> { viewMode = "TX"; syncViewMode(); });
        pillAudit.addClickListener(e -> { viewMode = "AUDIT"; syncViewMode(); });

        txContainer.setWidthFull();
        txContainer.add(buildToolbar(), grid, pager);
        auditContainer.setWidthFull();

        Div card = new Div();
        card.addClassName("kop-card");
        card.setWidthFull();
        card.add(pillBar, txContainer, auditContainer);
        add(card);

        syncViewMode();
    }

    private void syncViewMode() {
        boolean isTx = "TX".equals(viewMode);
        pillTx.removeThemeVariants(ButtonVariant.LUMO_PRIMARY, ButtonVariant.LUMO_TERTIARY);
        pillAudit.removeThemeVariants(ButtonVariant.LUMO_PRIMARY, ButtonVariant.LUMO_TERTIARY);
        pillTx.addThemeVariants(ButtonVariant.LUMO_SMALL, isTx ? ButtonVariant.LUMO_PRIMARY : ButtonVariant.LUMO_TERTIARY);
        pillAudit.addThemeVariants(ButtonVariant.LUMO_SMALL, !isTx ? ButtonVariant.LUMO_PRIMARY : ButtonVariant.LUMO_TERTIARY);
        pillTx.getStyle().set("margin", "0");
        pillAudit.getStyle().set("margin", "0");
        txContainer.setVisible(isTx);
        auditContainer.setVisible(!isTx);
        if (isTx) refresh();
        else renderAuditPanel();
    }

    private void renderAuditPanel() {
        auditContainer.removeAll();
        int fy = selectedYear();

        Span s1Title = new Span("Riwayat Versi & Kunci Laporan Bulanan — TA " + fy);
        s1Title.getStyle().set("font-weight", "700").set("font-size", "0.92rem").set("display", "block").set("margin-bottom", "0.4rem");

        List<PeriodSnapshotSummary> snaps = governanceService.listAllSnapshots(fy);
        Grid<PeriodSnapshotSummary> snapGrid = new Grid<>();
        snapGrid.setWidthFull();
        snapGrid.addThemeVariants(GridVariant.LUMO_COMPACT, GridVariant.LUMO_ROW_STRIPES, GridVariant.LUMO_NO_BORDER);
        snapGrid.setHeight("240px");
        snapGrid.addColumn(s -> MONTH_OPTIONS[s.periodMonth()]).setHeader("Bulan").setWidth("100px").setFlexGrow(0);
        snapGrid.addColumn(PeriodSnapshotSummary::versionLabel).setHeader("Versi").setWidth("68px").setFlexGrow(0);
        snapGrid.addColumn(s -> s.totalPenerimaan().formatRupiah()).setHeader("Penerimaan").setTextAlign(ColumnTextAlign.END).setWidth("135px").setFlexGrow(0);
        snapGrid.addColumn(s -> s.totalPengeluaran().formatRupiah()).setHeader("Pengeluaran").setTextAlign(ColumnTextAlign.END).setWidth("135px").setFlexGrow(0);
        snapGrid.addColumn(s -> s.version() == 1 ? "-" : "Masuk " + PeriodGovernanceService.formatSigned(s.deltaPenerimaan().rupiah())
                + " | Keluar " + PeriodGovernanceService.formatSigned(s.deltaPengeluaran().rupiah()))
                .setHeader("Delta vs Sebelumnya").setWidth("215px").setFlexGrow(0);
        snapGrid.addColumn(PeriodSnapshotSummary::revisionReason).setHeader("Alasan / Catatan").setFlexGrow(1);
        snapGrid.addColumn(PeriodSnapshotSummary::createdBy).setHeader("Oleh").setWidth("95px").setFlexGrow(0);
        snapGrid.addColumn(PeriodSnapshotSummary::createdAt).setHeader("Waktu").setWidth("145px").setFlexGrow(0);
        snapGrid.setItems(snaps);

        Span s2Title = new Span("Log Audit Tidak Dapat Diubah (Kunci, Revisi, Void & Hapus Lampiran)");
        s2Title.getStyle().set("font-weight", "700").set("font-size", "0.92rem").set("display", "block").set("margin", "1rem 0 0.4rem 0");

        List<AuditLogEntry> logs = auditLogService.listRecent(150);
        Grid<AuditLogEntry> logGrid = new Grid<>();
        logGrid.setWidthFull();
        logGrid.addThemeVariants(GridVariant.LUMO_COMPACT, GridVariant.LUMO_ROW_STRIPES, GridVariant.LUMO_NO_BORDER);
        logGrid.setHeight("260px");
        logGrid.addColumn(AuditLogEntry::createdAt).setHeader("Waktu").setWidth("145px").setFlexGrow(0);
        logGrid.addColumn(AuditLogEntry::actor).setHeader("Persona").setWidth("100px").setFlexGrow(0);
        logGrid.addColumn(e -> AuditLogService.friendlyAction(e.action())).setHeader("Aksi").setWidth("185px").setFlexGrow(0);
        logGrid.addColumn(AuditLogEntry::entityId).setHeader("Periode / Ref").setWidth("105px").setFlexGrow(0);
        logGrid.addColumn(AuditLogEntry::details).setHeader("Keterangan").setFlexGrow(1);
        logGrid.setItems(logs);

        if (snaps.isEmpty()) {
            Paragraph emptyNote = new Paragraph("Belum ada bulan yang dikunci untuk TA " + fy + ". Gunakan tombol 'Cetak Bulanan' → 'Kunci & Simpan v1'.");
            emptyNote.getStyle().set("font-size", "0.8rem").set("color", "var(--kop-muted)").set("margin", "0.3rem 0 0.5rem 0");
            auditContainer.add(s1Title, emptyNote, snapGrid, s2Title, logGrid);
        } else {
            auditContainer.add(s1Title, snapGrid, s2Title, logGrid);
        }
    }

    private void configureFilters() {
        List<Integer> years = reportingService.listFiscalYears();
        yearCombo.setItems(years);
        yearCombo.setValue(years.contains(2026) ? 2026 : years.getFirst());
        yearCombo.setWidth("120px");
        yearCombo.addValueChangeListener(e -> refresh());

        monthCombo.setItems(MONTH_OPTIONS);
        monthCombo.setValue("Semua Bulan");
        monthCombo.setWidth("140px");
        monthCombo.addValueChangeListener(e -> refresh());

        typeCombo.setItems("SEMUA", "LOKET", "PINJAMAN", "KOMPARADOR", "KAS_BANK", "ANGGOTA", "SALDO_AWAL", "LAINNYA");
        typeCombo.setItemLabelGenerator(k -> switch (k) {
            case "LOKET" -> "Loket / Iuran & Angs.";
            case "PINJAMAN" -> "Pinjaman Anggota";
            case "KOMPARADOR" -> "Pihak Ketiga (Komparador)";
            case "KAS_BANK" -> "Kas, Bank & Biaya";
            case "ANGGOTA" -> "Keanggotaan";
            case "SALDO_AWAL" -> "Saldo Awal";
            case "LAINNYA" -> "Lainnya / Tutup Buku";
            default -> "Semua Jenis (Non-Saldo Awal)";
        });
        typeCombo.setValue("SEMUA");
        typeCombo.setWidth("225px");
        typeCombo.addValueChangeListener(e -> refresh());

        statusCombo.setItems("SEMUA", "POSTED", "REVERSED");
        statusCombo.setItemLabelGenerator(s -> switch (s) {
            case "POSTED" -> "Tercatat";
            case "REVERSED" -> "Dibatalkan";
            default -> "Semua Status";
        });
        statusCombo.setValue("SEMUA");
        statusCombo.setWidth("165px");
        statusCombo.addValueChangeListener(e -> refresh());

        searchField.setPlaceholder("Cari No. Bukti / Uraian / Anggota / Petugas...");
        searchField.setPrefixComponent(VaadinIcon.SEARCH.create());
        searchField.setClearButtonVisible(true);
        searchField.setWidth("290px");
        searchField.setValueChangeMode(ValueChangeMode.EAGER);
        searchField.setValueChangeTimeout(250);
        searchField.addValueChangeListener(e -> refresh());
    }

    private VerticalLayout buildToolbar() {
        Button refreshBtn = new Button("Muat Ulang", VaadinIcon.REFRESH.create(), e -> refresh());
        refreshBtn.addThemeVariants(ButtonVariant.LUMO_SMALL);
        refreshBtn.getStyle().set("margin", "0");

        Anchor pdfBtn = downloadLink(
                "Export PDF", VaadinIcon.FILE_TEXT_O, PDF_MIME,
                () -> "monitor-transaksi-" + selectedYear() + ".pdf",
                () -> pdfWriter.exportTransactionMonitor(selectedYear(), filterDesc(), currentAllFiltered()),
                true
        );
        Anchor xlsBtn = downloadLink(
                "Export Excel", VaadinIcon.FILE_TABLE, XLSX_MIME,
                () -> "monitor-transaksi-" + selectedYear() + ".xlsx",
                () -> excelWriter.exportTransactionMonitor(selectedYear(), filterDesc(), currentAllFiltered()),
                false
        );

        HorizontalLayout r1 = new HorizontalLayout(yearCombo, monthCombo, typeCombo, statusCombo);
        r1.setWidthFull();
        r1.setSpacing(true);
        r1.setAlignItems(Alignment.END);
        r1.getStyle().set("flex-wrap", "wrap").set("row-gap", "0.5rem");

        Div spacer = new Div();
        HorizontalLayout r2 = new HorizontalLayout(searchField, spacer, refreshBtn, pdfBtn, xlsBtn);
        r2.setWidthFull();
        r2.setSpacing(true);
        r2.setAlignItems(Alignment.CENTER);
        r2.expand(spacer);
        r2.getStyle().set("flex-wrap", "wrap").set("row-gap", "0.5rem");

        VerticalLayout wrap = new VerticalLayout(r1, r2, inlineSummary);
        wrap.setPadding(false);
        wrap.setSpacing(false);
        wrap.setWidthFull();
        wrap.getStyle().set("margin-bottom", "0.65rem");
        return wrap;
    }

    private void configureGrid() {
        grid.setWidthFull();
        grid.addThemeVariants(GridVariant.LUMO_COMPACT, GridVariant.LUMO_ROW_STRIPES, GridVariant.LUMO_NO_BORDER);
        grid.setHeight("440px");
        grid.setPartNameGenerator(r -> "REVERSED".equals(r.status()) ? "row-unpaid" : "");

        grid.addColumn(r -> r.entryDate() == null ? "-" : r.entryDate().format(DATE_FMT))
                .setHeader("Tanggal").setWidth("96px").setFlexGrow(0);
        grid.addColumn(TransactionMonitorRow::voucherNo)
                .setHeader("No. Bukti").setWidth("165px").setFlexGrow(0);
        grid.addColumn(r -> ReportingQueryService.friendlyJournalType(r.journalType()))
                .setHeader("Jenis").setWidth("145px").setFlexGrow(0);
        grid.addColumn(TransactionMonitorRow::memberSummary)
                .setHeader("Anggota").setWidth("155px").setFlexGrow(0);
        grid.addColumn(TransactionMonitorRow::description)
                .setHeader("Uraian").setFlexGrow(1).setWidth("220px");
        grid.addColumn(TransactionMonitorRow::createdBy)
                .setHeader("Petugas").setWidth("100px").setFlexGrow(0);
        grid.addColumn(r -> r.totalNominal().formatRupiah())
                .setHeader("Nominal").setTextAlign(ColumnTextAlign.END)
                .setPartNameGenerator(r -> "tabular-nums").setWidth("135px").setFlexGrow(0);
        grid.addComponentColumn(r -> {
            boolean rev = "REVERSED".equals(r.status());
            Span b = new Span(rev ? "Dibatalkan" : "Tercatat");
            b.addClassName(rev ? "kop-badge-err" : "kop-badge-ok");
            return b;
        }).setHeader("Status").setWidth("108px").setFlexGrow(0);
        grid.addComponentColumn(r -> {
            int cnt = attCounts.getOrDefault(r.journalId(), 0);
            if (cnt == 0 && !canEditAttachments) {
                Span none = new Span("-");
                none.getStyle().set("color", "var(--kop-muted)");
                return none;
            }
            Button btn = new Button(
                    cnt > 0 ? "Bukti (" + cnt + ")" : "+ Bukti",
                    VaadinIcon.PAPERCLIP.create(),
                    e -> new AttachmentViewerDialog(
                            r.voucherNo(), r.journalId(), null, attachmentService, canEditAttachments, actor,
                            () -> loadPage(pager.getCurrentPage(), pager.getPageSize())
                    ).open()
            );
            btn.addThemeVariants(ButtonVariant.LUMO_SMALL);
            btn.addThemeVariants(cnt > 0 ? ButtonVariant.LUMO_PRIMARY : ButtonVariant.LUMO_TERTIARY);
            btn.getStyle().set("margin", "0");
            return btn;
        }).setHeader("Bukti").setWidth("96px").setFlexGrow(0).setTextAlign(ColumnTextAlign.CENTER);
        grid.addComponentColumn(r -> {
            Button btn = new Button("Detail", VaadinIcon.EYE.create(), e -> openDetailDialog(r));
            btn.addThemeVariants(ButtonVariant.LUMO_SMALL, ButtonVariant.LUMO_TERTIARY);
            btn.getStyle().set("margin", "0");
            return btn;
        }).setHeader("Jurnal").setWidth("88px").setFlexGrow(0).setFrozenToEnd(true);

        grid.addItemDoubleClickListener(e -> {
            if (e.getItem() != null) openDetailDialog(e.getItem());
        });
    }

    private void openDetailDialog(TransactionMonitorRow r) {
        Dialog d = new Dialog();
        d.setHeaderTitle("Detail Jurnal Transaksi — " + r.voucherNo());
        d.setWidth("760px");
        d.setMaxWidth("96vw");

        Div meta = new Div();
        meta.addClassName("kop-summary-box");
        meta.add(
                sumRow("Tanggal", r.entryDate() == null ? "-" : r.entryDate().format(DATE_FMT)),
                sumRow("Jenis Transaksi", ReportingQueryService.friendlyJournalType(r.journalType()) + " (" + r.journalType() + ")"),
                sumRow("Petugas Input", r.createdBy() + (r.createdAt() == null || r.createdAt().isBlank() ? "" : " • " + r.createdAt())),
                sumRow("Status", "REVERSED".equals(r.status()) ? "Dibatalkan" : "Tercatat"),
                sumRow("Uraian", r.description())
        );

        VerticalLayout body = new VerticalLayout(meta);
        body.setPadding(false);
        body.setSpacing(true);
        body.setWidthFull();

        if ("REVERSED".equals(r.status()) && r.reversalReason() != null && !r.reversalReason().isBlank()) {
            Paragraph reason = new Paragraph("Alasan Pembatalan: " + r.reversalReason());
            reason.getStyle().set("color", "var(--kop-danger)").set("font-weight", "600").set("margin", "0");
            body.add(reason);
        }

        List<JournalLineDetail> lines = reportingService.getJournalDetailLines(r.journalId());
        Grid<JournalLineDetail> lg = new Grid<>();
        lg.setWidthFull();
        lg.addThemeVariants(GridVariant.LUMO_COMPACT, GridVariant.LUMO_ROW_STRIPES, GridVariant.LUMO_NO_BORDER);
        lg.setHeight("240px");
        lg.addColumn(JournalLineDetail::accountCode).setHeader("Kode").setWidth("68px").setFlexGrow(0);
        lg.addColumn(JournalLineDetail::accountName).setHeader("Akun").setWidth("180px").setFlexGrow(0);
        lg.addColumn(JournalLineDetail::memberName).setHeader("Anggota").setWidth("140px").setFlexGrow(0);
        lg.addColumn(JournalLineDetail::memo).setHeader("Keterangan").setFlexGrow(1);
        lg.addColumn(l -> l.debit().isPositive() ? l.debit().formatPlain() : "").setHeader("Debit")
                .setTextAlign(ColumnTextAlign.END).setWidth("110px").setFlexGrow(0);
        lg.addColumn(l -> l.credit().isPositive() ? l.credit().formatPlain() : "").setHeader("Kredit")
                .setTextAlign(ColumnTextAlign.END).setWidth("110px").setFlexGrow(0);
        lg.setItems(lines);
        body.add(lg);

        long sumDr = lines.stream().mapToLong(l -> l.debit().rupiah()).sum();
        long sumCr = lines.stream().mapToLong(l -> l.credit().rupiah()).sum();
        Div totals = new Div();
        totals.addClassName("kop-summary-box");
        totals.add(sumRow("Total Debit = Kredit", Money.of(sumDr).formatRupiah() + " = " + Money.of(sumCr).formatRupiah()));
        body.add(totals);

        int cnt = attCounts.getOrDefault(r.journalId(), 0);
        Button attBtn = new Button(
                cnt > 0 ? "Bukti Lampiran (" + cnt + ")" : (canEditAttachments ? "+ Tambah Bukti Lampiran" : "Bukti Lampiran (0)"),
                VaadinIcon.PAPERCLIP.create(),
                e -> new AttachmentViewerDialog(
                        r.voucherNo(), r.journalId(), null, attachmentService, canEditAttachments, actor,
                        () -> loadPage(pager.getCurrentPage(), pager.getPageSize())
                ).open()
        );
        attBtn.addThemeVariants(ButtonVariant.LUMO_SMALL);
        if (cnt > 0) attBtn.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        d.add(body);
        d.getFooter().add(attBtn, new Button("Tutup", e -> d.close()));
        d.open();
    }

    public void refresh() {
        List<TransactionMonitorRow> all = currentAllFiltered();
        long postedSum = all.stream().filter(r -> !"REVERSED".equals(r.status()))
                .mapToLong(r -> r.totalNominal().rupiah()).sum();
        long revCount = all.stream().filter(r -> "REVERSED".equals(r.status())).count();
        inlineSummary.setText(
                all.size() + " transaksi  •  Total uang transaksi tercatat: " + Money.of(postedSum).formatRupiah()
                        + (revCount > 0 ? "  •  Dibatalkan: " + revCount : "")
        );
        pager.resetToFirstPage();
    }

    private void loadPage(int page, int pageSize) {
        PageResult<TransactionMonitorRow> res = reportingService.searchTransactions(
                selectedYear(), selectedMonth(), typeCombo.getValue(), statusCombo.getValue(), searchField.getValue(), page, pageSize
        );
        attCounts = attachmentService.countByJournalIds(
                res.items().stream().map(TransactionMonitorRow::journalId).toList()
        );
        grid.setItems(res.items());
        pager.update(res);
    }

    private List<TransactionMonitorRow> currentAllFiltered() {
        return reportingService.listAllFilteredTransactions(
                selectedYear(), selectedMonth(), typeCombo.getValue(), statusCombo.getValue(), searchField.getValue()
        );
    }

    private int selectedYear() {
        return yearCombo.getValue() == null ? 2026 : yearCombo.getValue();
    }

    private Integer selectedMonth() {
        String val = monthCombo.getValue();
        if (val == null || "Semua Bulan".equals(val)) return null;
        for (int i = 1; i < MONTH_OPTIONS.length; i++) {
            if (MONTH_OPTIONS[i].equals(val)) return i;
        }
        return null;
    }

    private String filterDesc() {
        return monthCombo.getValue() + " • " + typeCombo.getValue() + " • " + statusCombo.getValue();
    }

    private static Div kpiCard(String label, Div val, Div sub) {
        Div c = new Div();
        c.addClassName("kop-card");
        Div l = new Div(label);
        l.addClassName("kop-kpi-label");
        val.addClassName("kop-kpi-value");
        sub.addClassName("kop-kpi-sub");
        c.add(l, val, sub);
        return c;
    }

    private static Div sumRow(String label, String value) {
        Div row = new Div();
        row.getStyle().set("display", "flex").set("justify-content", "space-between").set("gap", "1rem")
                .set("font-size", "0.82rem").set("padding", "0.18rem 0");
        Span l = new Span(label);
        l.getStyle().set("color", "var(--kop-muted)");
        Span v = new Span(value);
        v.getStyle().set("font-weight", "600").set("text-align", "right");
        row.add(l, v);
        return row;
    }

    private static Anchor downloadLink(
            String label, VaadinIcon icon, String mime,
            Supplier<String> filenameSupplier, Supplier<byte[]> bytesSupplier, boolean contrast
    ) {
        DownloadHandler handler = event -> {
            byte[] bytes = bytesSupplier.get();
            event.attachment(filenameSupplier.get());
            event.setContentType(mime);
            event.setContentLength(bytes.length);
            event.getOutputStream().write(bytes);
        };
        Anchor a = new Anchor(handler, "");
        Button btn = new Button(label, icon.create());
        btn.addThemeVariants(contrast ? ButtonVariant.LUMO_CONTRAST : ButtonVariant.LUMO_PRIMARY, ButtonVariant.LUMO_SMALL);
        btn.getStyle().set("margin", "0");
        a.add(btn);
        return a;
    }
}
