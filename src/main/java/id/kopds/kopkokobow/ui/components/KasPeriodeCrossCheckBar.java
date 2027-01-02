package id.kopds.kopkokobow.ui.components;

import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.checkbox.Checkbox;
import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.component.datepicker.DatePicker;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.grid.ColumnTextAlign;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.grid.GridVariant;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.component.orderedlayout.FlexComponent;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import id.kopds.kopkokobow.reporting.application.MonthlyHandoverBundleService;
import id.kopds.kopkokobow.reporting.application.PeriodGovernanceService;
import id.kopds.kopkokobow.reporting.application.ReportingQueryService;
import id.kopds.kopkokobow.reporting.domain.KasPeriodeSummary;
import id.kopds.kopkokobow.reporting.domain.KasPeriodeSummary.CategoryLine;
import id.kopds.kopkokobow.reporting.domain.PeriodDriftStatus;
import id.kopds.kopkokobow.shared.domain.Money;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * Collapsible live cross-check strip pinned above Meja Kerja input tabs.
 * Shows exact 1). PENERIMAAN & 2). PENGELUARAN totals matching the Sekretaris handover report.
 */
public class KasPeriodeCrossCheckBar extends Div {

    private static final String[] MONTHS_FULL = {
            "", "Januari", "Februari", "Maret", "April", "Mei", "Juni",
            "Juli", "Agustus", "September", "Oktober", "November", "Desember"
    };
    private static final String PERIOD_FULL_YEAR = "Setahun Penuh";
    private static final String PERIOD_CUSTOM_RANGE = "Rentang Tanggal...";

    private final transient ReportingQueryService reportingService;
    private final transient MonthlyHandoverBundleService bundleService;
    private final transient PeriodGovernanceService governanceService;
    private final boolean canManageLock;
    private final String actor;

    private final ComboBox<Integer> yearCombo = new ComboBox<>();
    private final ComboBox<String> periodCombo = new ComboBox<>();
    private final DatePicker fromPicker = new DatePicker();
    private final DatePicker toPicker = new DatePicker();
    private final Span lockDriftBadge = new Span();

    private final Span masukVal = new Span("Rp 0");
    private final Span masukSub = new Span("0 trx");
    private final Span keluarVal = new Span("Rp 0");
    private final Span keluarSub = new Span("0 trx");
    private final Span netVal = new Span("Rp 0");
    private final Span netSub = new Span("Masuk − Keluar");

    private final Button toggleBtn = new Button("Rincian", VaadinIcon.ANGLE_DOWN.create());
    private final Checkbox showZeroCb = new Checkbox("Tampilkan pos Rp 0", false);
    private final Div detailsBox = new Div();
    private final Div breakdownGrid = new Div();
    private final Div crossCheckFoot = new Div();

    private boolean expanded = false;
    private boolean updatingPeriod = false;
    private KasPeriodeSummary lastSummary;

    public KasPeriodeCrossCheckBar(
            ReportingQueryService reportingService,
            MonthlyHandoverBundleService bundleService,
            PeriodGovernanceService governanceService,
            boolean canManageLock,
            String actor,
            int initialFiscalYear,
            int initialMonth
    ) {
        this.reportingService = reportingService;
        this.bundleService = bundleService;
        this.governanceService = governanceService;
        this.canManageLock = canManageLock;
        this.actor = actor;

        addClassNames("kop-kas-period-bar", "no-print");

        // Year combo
        Set<Integer> years = new TreeSet<>(reportingService.listFiscalYears());
        years.add(initialFiscalYear);
        years.add(LocalDate.now().getYear());
        yearCombo.setItems(new ArrayList<>(years));
        yearCombo.setValue(initialFiscalYear);
        yearCombo.setWidth("88px");
        yearCombo.getElement().setAttribute("aria-label", "Tahun Buku Rekap Kas");
        yearCombo.addValueChangeListener(e -> {
            if (!updatingPeriod) refresh();
        });

        // Period combo
        List<String> periods = new ArrayList<>();
        for (int m = 1; m <= 12; m++) {
            periods.add(MONTHS_FULL[m]);
        }
        periods.add(PERIOD_FULL_YEAR);
        periods.add(PERIOD_CUSTOM_RANGE);
        periodCombo.setItems(periods);
        int safeMonth = (initialMonth >= 1 && initialMonth <= 12) ? initialMonth : LocalDate.now().getMonthValue();
        periodCombo.setValue(MONTHS_FULL[safeMonth]);
        periodCombo.setWidth("152px");
        periodCombo.getElement().setAttribute("aria-label", "Periode Rekap Kas");
        periodCombo.addValueChangeListener(e -> {
            if (updatingPeriod) return;
            boolean custom = PERIOD_CUSTOM_RANGE.equals(e.getValue());
            fromPicker.setVisible(custom);
            toPicker.setVisible(custom);
            yearCombo.setVisible(!custom);
            if (custom && fromPicker.getValue() == null) {
                LocalDate start = LocalDate.of(selectedYear(), safeMonth, 1);
                fromPicker.setValue(start);
                toPicker.setValue(start.withDayOfMonth(start.lengthOfMonth()));
            }
            refresh();
        });

        fromPicker.setWidth("132px");
        fromPicker.setPlaceholder("Dari tgl");
        fromPicker.setVisible(false);
        fromPicker.addValueChangeListener(e -> {
            if (!updatingPeriod && PERIOD_CUSTOM_RANGE.equals(periodCombo.getValue())) refresh();
        });

        toPicker.setWidth("132px");
        toPicker.setPlaceholder("Sampai tgl");
        toPicker.setVisible(false);
        toPicker.addValueChangeListener(e -> {
            if (!updatingPeriod && PERIOD_CUSTOM_RANGE.equals(periodCombo.getValue())) refresh();
        });

        Div controls = new Div(yearCombo, periodCombo, fromPicker, toPicker, lockDriftBadge);
        controls.addClassName("kop-kas-period-controls");

        // Metrics
        Div mMasuk = buildMetric("1). PENERIMAAN", masukVal, masukSub, "masuk", "#059669");
        Div mKeluar = buildMetric("2). PENGELUARAN", keluarVal, keluarSub, "keluar", "#b45309");
        Div mNet = buildMetric("Selisih Neto", netVal, netSub, "net", "#1e3a8a");
        Div metrics = new Div(mMasuk, mKeluar, mNet);
        metrics.addClassName("kop-kas-metrics");

        // Actions
        toggleBtn.addThemeVariants(ButtonVariant.LUMO_SMALL, ButtonVariant.LUMO_TERTIARY);
        toggleBtn.getStyle().set("margin", "0");
        toggleBtn.addClickListener(e -> {
            expanded = !expanded;
            detailsBox.setVisible(expanded);
            toggleBtn.setText(expanded ? "Tutup" : "Rincian");
            toggleBtn.setIcon(expanded ? VaadinIcon.ANGLE_UP.create() : VaadinIcon.ANGLE_DOWN.create());
            if (expanded && lastSummary != null) {
                renderDetails(lastSummary);
            }
        });

        Button yearlyBtn = new Button("12 Bln", VaadinIcon.CALENDAR.create(), e -> openYearlySummaryDialog());
        yearlyBtn.addThemeVariants(ButtonVariant.LUMO_SMALL);
        yearlyBtn.getStyle().set("margin", "0");
        yearlyBtn.getElement().setAttribute("title", "Rekap 12 Bulan (Jan–Des) untuk cross-check");

        Button printBtn = new Button(VaadinIcon.PRINT.create(), e -> openBundlePrintDialog());
        printBtn.addThemeVariants(ButtonVariant.LUMO_SMALL, ButtonVariant.LUMO_PRIMARY);
        printBtn.getStyle().set("margin", "0");
        printBtn.getElement().setAttribute("title", "Cetak Cover & Bundel Laporan Bulanan (Untuk Sekretaris)");

        Button refreshBtn = new Button(VaadinIcon.REFRESH.create(), e -> refresh());
        refreshBtn.addThemeVariants(ButtonVariant.LUMO_SMALL, ButtonVariant.LUMO_TERTIARY_INLINE);
        refreshBtn.getStyle().set("margin", "0");
        refreshBtn.getElement().setAttribute("title", "Muat ulang total kas masuk & keluar");

        Div actions = new Div(toggleBtn, yearlyBtn, printBtn, refreshBtn);
        actions.addClassName("kop-kas-period-actions");

        Div topRow = new Div(controls, metrics, actions);
        topRow.addClassName("kop-kas-period-top");

        // Expandable breakdown
        showZeroCb.addValueChangeListener(e -> {
            if (lastSummary != null) renderDetails(lastSummary);
        });
        breakdownGrid.addClassName("kop-kas-breakdown-grid");
        crossCheckFoot.addClassName("kop-kas-crosscheck-foot");

        HorizontalLayout detailHeader = new HorizontalLayout(showZeroCb);
        detailHeader.setWidthFull();
        detailHeader.setJustifyContentMode(FlexComponent.JustifyContentMode.END);
        detailHeader.setPadding(false);
        detailHeader.setSpacing(false);

        detailsBox.addClassName("kop-kas-breakdown-wrap");
        detailsBox.setVisible(false);
        detailsBox.add(detailHeader, breakdownGrid, crossCheckFoot);

        add(topRow, detailsBox);
        refresh();
    }

    public void syncToDate(LocalDate date) {
        if (date == null || PERIOD_CUSTOM_RANGE.equals(periodCombo.getValue())) {
            return;
        }
        int targetYear = date.getYear();
        int targetMonth = date.getMonthValue();
        Integer curYear = yearCombo.getValue();
        String curPeriod = periodCombo.getValue();
        String targetLabel = MONTHS_FULL[targetMonth];
        if (curYear != null && curYear == targetYear && targetLabel.equals(curPeriod)) {
            return;
        }
        updatingPeriod = true;
        try {
            Set<Integer> items = new TreeSet<>(reportingService.listFiscalYears());
            items.add(targetYear);
            items.add(LocalDate.now().getYear());
            if (curYear != null) items.add(curYear);
            yearCombo.setItems(new ArrayList<>(items));
            yearCombo.setValue(targetYear);
            periodCombo.setValue(targetLabel);
            yearCombo.setVisible(true);
            fromPicker.setVisible(false);
            toPicker.setVisible(false);
        } finally {
            updatingPeriod = false;
        }
        refresh();
    }

    public void refresh() {
        int fy = selectedYear();
        Integer month = resolveSelectedMonth();
        boolean custom = PERIOD_CUSTOM_RANGE.equals(periodCombo.getValue());
        LocalDate from = custom ? fromPicker.getValue() : null;
        LocalDate to = custom ? toPicker.getValue() : null;
        if (custom && (from == null || to == null)) {
            return;
        }

        KasPeriodeSummary summary = reportingService.getKasPeriodeSummary(fy, month, from, to);
        this.lastSummary = summary;

        masukVal.setText(summary.totalPenerimaan().formatRupiah());
        masukSub.setText(summary.masukTxCount() + " transaksi");
        keluarVal.setText(summary.totalPengeluaran().formatRupiah());
        keluarSub.setText(summary.keluarTxCount() + " transaksi");

        Money net = summary.selisihBersih();
        netVal.setText((net.isNegative() ? "− " : net.isPositive() ? "+ " : "") + net.abs().formatRupiah());
        netVal.getStyle().set("color", net.isNegative() ? "#b91c1c" : net.isPositive() ? "#15803d" : "var(--kop-text)");
        netSub.setText(summary.periodLabel());

        updateLockBadge(fy, month);
        if (expanded) {
            renderDetails(summary);
        }
    }

    private void updateLockBadge(int fy, Integer month) {
        if (month == null || month < 1 || month > 12) {
            lockDriftBadge.setVisible(false);
            return;
        }
        lockDriftBadge.setVisible(true);
        PeriodDriftStatus drift = governanceService.inspectPeriodStatus(fy, month);
        if (drift.latestSnapshot() == null) {
            lockDriftBadge.setText("Terbuka");
            lockDriftBadge.setClassName("kop-badge-muted");
            lockDriftBadge.getElement().setAttribute("title", "Bulan belum dikunci / belum disimpan snapshot.");
        } else if (drift.hasDrift()) {
            lockDriftBadge.setText("⚠ Drift vs " + drift.latestSnapshot().versionLabel());
            lockDriftBadge.setClassName("kop-badge-warn");
            lockDriftBadge.getElement().setAttribute("title",
                    "Live berbeda dari snapshot " + drift.latestSnapshot().versionLabel()
                            + ": Masuk " + PeriodGovernanceService.formatSigned(drift.driftPenerimaan().rupiah())
                            + " | Keluar " + PeriodGovernanceService.formatSigned(drift.driftPengeluaran().rupiah()));
        } else {
            lockDriftBadge.setText("🔒 " + drift.latestSnapshot().versionLabel() + " Cocok");
            lockDriftBadge.setClassName("kop-badge-ok");
            lockDriftBadge.getElement().setAttribute("title", "Cocok dengan snapshot terkunci " + drift.latestSnapshot().versionLabel());
        }
    }

    private void renderDetails(KasPeriodeSummary s) {
        boolean showZero = Boolean.TRUE.equals(showZeroCb.getValue());
        breakdownGrid.removeAll();
        breakdownGrid.add(
                buildBreakdownColumn(
                        "1). Rincian Kas Masuk — " + s.periodLabel(),
                        "#059669",
                        s.masukBreakdown(),
                        "TOTAL 1). PENERIMAAN",
                        s.totalPenerimaan(),
                        showZero
                ),
                buildBreakdownColumn(
                        "2). Rincian Kas Keluar — " + s.periodLabel(),
                        "#b45309",
                        s.keluarBreakdown(),
                        "TOTAL 2). PENGELUARAN",
                        s.totalPengeluaran(),
                        showZero
                )
        );

        crossCheckFoot.removeAll();
        Div infoWrap = new Div();
        if (s.periodMonth() != null && s.periodMonth() >= 1 && s.periodMonth() <= 12) {
            String bkmText = s.bkmTotalPembayaran() == null ? "-" : s.bkmTotalPembayaran().formatRupiah();
            String pjText = s.daftarPeminjamCount() + " peminjam (" + s.daftarPeminjamTotal().formatRupiah() + ")";
            PeriodDriftStatus drift = governanceService.inspectPeriodStatus(s.fiscalYear(), s.periodMonth());
            String snapText;
            if (drift.latestSnapshot() == null) {
                snapText = "Snapshot Sekretaris: belum dikunci";
            } else if (drift.hasDrift()) {
                snapText = "⚠ Drift vs " + drift.latestSnapshot().versionLabel()
                        + " (Masuk " + PeriodGovernanceService.formatSigned(drift.driftPenerimaan().rupiah())
                        + ", Keluar " + PeriodGovernanceService.formatSigned(drift.driftPengeluaran().rupiah()) + ")";
            } else {
                snapText = "✓ Snapshot Sekretaris " + drift.latestSnapshot().versionLabel() + ": Cocok";
            }
            infoWrap.setText("Cross-Check  •  BKM (15 Kolom): " + bkmText
                    + "  •  Daftar Peminjam (BKK): " + pjText + "  •  " + snapText);
        } else {
            infoWrap.setText("Mode " + s.periodLabel() + " — Menampilkan akumulasi seluruh transaksi Tabelaris Kas Masuk & Keluar pada periode terpilih.");
        }

        HorizontalLayout footBtns = new HorizontalLayout();
        footBtns.setSpacing(true);
        footBtns.setPadding(false);
        Button yBtn = new Button("Rekap 12 Bulan (Jan–Des)", VaadinIcon.CALENDAR.create(), e -> openYearlySummaryDialog());
        yBtn.addThemeVariants(ButtonVariant.LUMO_SMALL);
        yBtn.getStyle().set("margin", "0");
        Button pBtn = new Button("Cetak Bundel Sekretaris (PDF)", VaadinIcon.PRINT.create(), e -> openBundlePrintDialog());
        pBtn.addThemeVariants(ButtonVariant.LUMO_SMALL, ButtonVariant.LUMO_PRIMARY);
        pBtn.getStyle().set("margin", "0");
        footBtns.add(yBtn, pBtn);

        crossCheckFoot.add(infoWrap, footBtns);
    }

    private Div buildBreakdownColumn(
            String title,
            String accentColor,
            List<CategoryLine> lines,
            String totalLabel,
            Money totalAmount,
            boolean showZero
    ) {
        Div col = new Div();
        col.addClassName("kop-kas-breakdown-col");

        Div hdr = new Div(title);
        hdr.addClassName("kop-kas-breakdown-title");
        hdr.getStyle().set("color", accentColor);
        col.add(hdr);

        int shown = 0;
        for (CategoryLine line : lines) {
            if (!showZero && line.amount().isZero()) {
                continue;
            }
            Div row = new Div();
            row.addClassName("kop-kas-breakdown-row");
            Span lbl = new Span(line.label() + " (" + line.accountCode() + ")");
            Span val = new Span(line.amount().formatRupiah());
            val.getStyle().set("font-weight", line.amount().isZero() ? "400" : "600")
                    .set("color", line.amount().isZero() ? "var(--kop-muted)" : "var(--kop-text)");
            row.add(lbl, val);
            col.add(row);
            shown++;
        }

        if (shown == 0) {
            Span empty = new Span("Belum ada transaksi pada periode ini.");
            empty.getStyle().set("font-size", "0.78rem").set("color", "var(--kop-muted)").set("display", "block")
                    .set("padding", "0.35rem 0");
            col.add(empty);
        }

        Div totalRow = new Div();
        totalRow.addClassName("kop-kas-breakdown-total");
        Span tLbl = new Span(totalLabel);
        Span tVal = new Span(totalAmount.formatRupiah());
        tVal.getStyle().set("color", accentColor);
        totalRow.add(tLbl, tVal);
        col.add(totalRow);
        return col;
    }

    private void openYearlySummaryDialog() {
        int fy = selectedYear();
        List<KasPeriodeSummary> rows = reportingService.getKasPeriodeYearlySummaries(fy);
        long sumIn = rows.stream().mapToLong(r -> r.totalPenerimaan().rupiah()).sum();
        long sumOut = rows.stream().mapToLong(r -> r.totalPengeluaran().rupiah()).sum();
        Money sumNet = Money.of(sumIn - sumOut);

        Dialog dlg = new Dialog();
        dlg.setHeaderTitle("Rekap & Cross-Check Kas Masuk / Keluar — TA " + fy);
        dlg.setWidth("880px");
        dlg.setMaxWidth("96vw");

        Grid<KasPeriodeSummary> grid = new Grid<>();
        grid.addThemeVariants(GridVariant.LUMO_COMPACT, GridVariant.LUMO_ROW_STRIPES, GridVariant.LUMO_NO_BORDER);
        grid.setAllRowsVisible(true);
        grid.setWidthFull();

        grid.addColumn(r -> MONTHS_FULL[r.periodMonth()]).setHeader("Bulan").setWidth("120px").setFlexGrow(0);
        grid.addComponentColumn(r -> {
            PeriodDriftStatus d = governanceService.inspectPeriodStatus(fy, r.periodMonth());
            if (d.latestSnapshot() == null) {
                Span s = new Span("Terbuka");
                s.addClassName("kop-badge-muted");
                return s;
            }
            if (d.hasDrift()) {
                Span s = new Span("⚠ Drift vs " + d.latestSnapshot().versionLabel());
                s.addClassName("kop-badge-warn");
                return s;
            }
            Span s = new Span("🔒 " + d.latestSnapshot().versionLabel() + " Cocok");
            s.addClassName("kop-badge-ok");
            return s;
        }).setHeader("Status Kunci").setWidth("135px").setFlexGrow(0);
        grid.addColumn(r -> r.totalPenerimaan().formatRupiah() + " (" + r.masukTxCount() + ")")
                .setHeader("1). Kas Masuk").setTextAlign(ColumnTextAlign.END).setFlexGrow(1);
        grid.addColumn(r -> r.totalPengeluaran().formatRupiah() + " (" + r.keluarTxCount() + ")")
                .setHeader("2). Kas Keluar").setTextAlign(ColumnTextAlign.END).setFlexGrow(1);
        grid.addColumn(r -> {
            Money net = r.selisihBersih();
            return (net.isNegative() ? "− " : net.isPositive() ? "+ " : "") + net.abs().formatRupiah();
        }).setHeader("Selisih Neto").setTextAlign(ColumnTextAlign.END).setWidth("145px").setFlexGrow(0);
        grid.addComponentColumn(r -> {
            Button pick = new Button("Pilih", e -> {
                updatingPeriod = true;
                try {
                    periodCombo.setValue(MONTHS_FULL[r.periodMonth()]);
                    yearCombo.setVisible(true);
                    fromPicker.setVisible(false);
                    toPicker.setVisible(false);
                } finally {
                    updatingPeriod = false;
                }
                expanded = true;
                detailsBox.setVisible(true);
                toggleBtn.setText("Tutup");
                toggleBtn.setIcon(VaadinIcon.ANGLE_UP.create());
                refresh();
                dlg.close();
            });
            pick.addThemeVariants(ButtonVariant.LUMO_SMALL, ButtonVariant.LUMO_TERTIARY);
            return pick;
        }).setHeader("Aksi").setWidth("88px").setFlexGrow(0);

        grid.setItems(rows);

        Div totalsBar = new Div();
        totalsBar.addClassName("kop-kas-crosscheck-foot");
        totalsBar.getStyle().set("margin-top", "0.75rem").set("font-weight", "700");
        totalsBar.setText("TOTAL TA " + fy
                + "   •   1). Penerimaan: " + Money.of(sumIn).formatRupiah()
                + "   •   2). Pengeluaran: " + Money.of(sumOut).formatRupiah()
                + "   •   Selisih Neto: " + (sumNet.isNegative() ? "− " : "+ ") + sumNet.abs().formatRupiah());

        dlg.add(grid, totalsBar);
        dlg.getFooter().add(new Button("Tutup", e -> dlg.close()));
        dlg.open();
    }

    private void openBundlePrintDialog() {
        int fy = selectedYear();
        Integer month = resolveSelectedMonth();
        int m = (month != null && month >= 1 && month <= 12) ? month : LocalDate.now().getMonthValue();
        new BundelBulananDialog(bundleService, reportingService, governanceService, canManageLock, actor, fy, m).open();
    }

    private int selectedYear() {
        return yearCombo.getValue() == null ? LocalDate.now().getYear() : yearCombo.getValue();
    }

    private Integer resolveSelectedMonth() {
        String p = periodCombo.getValue();
        if (p == null || PERIOD_FULL_YEAR.equals(p) || PERIOD_CUSTOM_RANGE.equals(p)) {
            return null;
        }
        for (int m = 1; m <= 12; m++) {
            if (MONTHS_FULL[m].equals(p)) return m;
        }
        return null;
    }

    private static Div buildMetric(String label, Span val, Span sub, String variant, String color) {
        Div box = new Div();
        box.addClassNames("kop-kas-metric", variant);
        Span lbl = new Span(label);
        lbl.addClassName("kop-kas-metric-label");
        val.addClassName("kop-kas-metric-val");
        val.getStyle().set("color", color);
        sub.addClassName("kop-kas-metric-sub");
        box.add(lbl, val, sub);
        return box;
    }
}
