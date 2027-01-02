package id.kopds.kopkokobow.ui.kontrol;

import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.checkbox.Checkbox;
import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.component.grid.ColumnTextAlign;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.grid.GridVariant;
import com.vaadin.flow.component.html.Anchor;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.data.renderer.ComponentRenderer;
import com.vaadin.flow.data.value.ValueChangeMode;
import com.vaadin.flow.server.streams.DownloadHandler;
import id.kopds.kopkokobow.reporting.application.ReportingQueryService;
import id.kopds.kopkokobow.reporting.domain.KontrolHutangRow;
import id.kopds.kopkokobow.reporting.domain.MonthPayStatus;
import id.kopds.kopkokobow.reporting.infrastructure.PdfReportWriter;
import id.kopds.kopkokobow.reporting.infrastructure.PoiExcelReportWriter;
import id.kopds.kopkokobow.shared.domain.Money;
import id.kopds.kopkokobow.shared.domain.MonthRangeFormatter;
import id.kopds.kopkokobow.shared.domain.PageResult;
import id.kopds.kopkokobow.ui.components.PaginationBar;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.IntConsumer;
import java.util.function.Supplier;

/**
 * Friendly control list for Loan Installments (Kontrol Hutang / Angsuran Pinjaman).
 * Defaults to a calm, zero-horizontal-scroll "Bulan Ini" view with readable 14px rows,
 * green checkmarks for paid, red X icons for unpaid, and a 1-click toggle to "Rekap 12 Bulan".
 */
public class KontrolHutangPanel extends VerticalLayout {

    private static final String XLSX_MIME = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
    private static final String PDF_MIME = "application/pdf";
    private static final String[] MONTHS_FULL = {
            "Januari", "Februari", "Maret", "April", "Mei", "Juni",
            "Juli", "Agustus", "September", "Oktober", "November", "Desember"
    };
    private static final String[] MONTHS_SHORT = {
            "Jan", "Feb", "Mar", "Apr", "Mei", "Jun", "Jul", "Agu", "Sep", "Okt", "Nov", "Des"
    };

    private final transient ReportingQueryService reportingService;
    private final transient PdfReportWriter pdfWriter;
    private final transient PoiExcelReportWriter excelWriter;
    private final boolean readOnly;
    private final transient IntConsumer onPayMember;
    private final transient Runnable onCountsUpdated;

    private final ComboBox<Integer> yearCombo = new ComboBox<>("Tahun");
    private final ComboBox<Integer> refMonthCombo = new ComboBox<>("Bulan");
    private final ComboBox<String> statusFilter = new ComboBox<>("Tampilkan");
    private final ComboBox<String> typeFilter = new ComboBox<>("Jenis");
    private final Checkbox includeLunasCb = new Checkbox("Tampilkan Lunas");
    private final TextField searchField = new TextField();

    private final Button modeSimpleBtn = new Button("Bulan Ini");
    private final Button modeMatrixBtn = new Button("Rekap 12 Bulan");
    private boolean matrixMode = false;

    private final Span inlineSummary = new Span();
    private final Grid<KontrolHutangRow> simpleGrid = new Grid<>();
    private final Grid<KontrolHutangRow> matrixGrid = new Grid<>();
    private Grid.Column<KontrolHutangRow> simpleMonthCol;
    private final PaginationBar pager;

    private List<KontrolHutangRow> allRows = List.of();
    private List<KontrolHutangRow> filteredRows = List.of();

    public KontrolHutangPanel(
            ReportingQueryService reportingService,
            PdfReportWriter pdfWriter,
            PoiExcelReportWriter excelWriter,
            boolean readOnly,
            IntConsumer onPayMember,
            Runnable onCountsUpdated
    ) {
        this.reportingService = reportingService;
        this.pdfWriter = pdfWriter;
        this.excelWriter = excelWriter;
        this.readOnly = readOnly;
        this.onPayMember = onPayMember;
        this.onCountsUpdated = onCountsUpdated;

        setPadding(false);
        setSpacing(false);
        setWidthFull();

        this.pager = new PaginationBar((page, size) -> renderPage(page, size));

        initControls();
        configureSimpleGrid();
        configureMatrixGrid();
        matrixGrid.setVisible(false);

        Div card = new Div();
        card.addClassName("kop-card");
        card.setWidthFull();
        card.add(buildToolbar(), buildLegendStrip(), simpleGrid, matrixGrid, pager);
        add(card);

        updateModeButtons();
        refresh();
    }

    private void initControls() {
        List<Integer> years = reportingService.listFiscalYears();
        yearCombo.setItems(years);
        int defaultYear = years.contains(2026) ? 2026 : years.getFirst();
        yearCombo.setValue(defaultYear);
        yearCombo.setWidth("108px");
        yearCombo.addValueChangeListener(e -> refresh());

        refMonthCombo.setItems(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12);
        refMonthCombo.setItemLabelGenerator(m -> MONTHS_FULL[m - 1]);
        refMonthCombo.setValue(defaultYear == LocalDate.now().getYear() ? LocalDate.now().getMonthValue() : 12);
        refMonthCombo.setWidth("138px");
        refMonthCombo.addValueChangeListener(e -> refresh());

        statusFilter.setItems("Semua", "Belum Bayar Bulan Ini", "Punya Tunggakan", "Jatuh Tempo", "Sudah Bayar");
        statusFilter.setValue("Semua");
        statusFilter.setWidth("195px");
        statusFilter.addValueChangeListener(e -> applyFilters());

        typeFilter.setItems("Semua Jenis", "Reguler", "Sementara");
        typeFilter.setValue("Semua Jenis");
        typeFilter.setWidth("135px");
        typeFilter.addValueChangeListener(e -> applyFilters());

        includeLunasCb.setValue(false);
        includeLunasCb.addValueChangeListener(e -> refresh());

        searchField.setPlaceholder("Cari nama / no. anggota / PK...");
        searchField.setPrefixComponent(VaadinIcon.SEARCH.create());
        searchField.setClearButtonVisible(true);
        searchField.setWidth("235px");
        searchField.setValueChangeMode(ValueChangeMode.EAGER);
        searchField.setValueChangeTimeout(200);
        searchField.addValueChangeListener(e -> applyFilters());

        modeSimpleBtn.addClickListener(e -> {
            matrixMode = false;
            updateModeButtons();
            renderPage(pager.getCurrentPage(), pager.getPageSize());
        });
        modeMatrixBtn.addClickListener(e -> {
            matrixMode = true;
            updateModeButtons();
            renderPage(pager.getCurrentPage(), pager.getPageSize());
        });
        modeSimpleBtn.getStyle().set("margin", "0");
        modeMatrixBtn.getStyle().set("margin", "0");
    }

    private void updateModeButtons() {
        modeSimpleBtn.removeThemeVariants(ButtonVariant.LUMO_PRIMARY, ButtonVariant.LUMO_TERTIARY);
        modeMatrixBtn.removeThemeVariants(ButtonVariant.LUMO_PRIMARY, ButtonVariant.LUMO_TERTIARY);
        modeSimpleBtn.addThemeVariants(ButtonVariant.LUMO_SMALL, matrixMode ? ButtonVariant.LUMO_TERTIARY : ButtonVariant.LUMO_PRIMARY);
        modeMatrixBtn.addThemeVariants(ButtonVariant.LUMO_SMALL, matrixMode ? ButtonVariant.LUMO_PRIMARY : ButtonVariant.LUMO_TERTIARY);
        simpleGrid.setVisible(!matrixMode);
        matrixGrid.setVisible(matrixMode);
    }

    private VerticalLayout buildToolbar() {
        Anchor pdfBtn = downloadLink(
                "Cetak PDF", VaadinIcon.PRINT, PDF_MIME,
                () -> "kontrol-hutang-" + selectedYear() + "-" + String.format("%02d", selectedRefMonth()) + ".pdf",
                () -> pdfWriter.exportKontrolHutang(selectedYear(), selectedRefMonth(), statusFilter.getValue(), filteredRows),
                true
        );
        Anchor xlsBtn = downloadLink(
                "Excel", VaadinIcon.FILE_TABLE, XLSX_MIME,
                () -> "kontrol-hutang-" + selectedYear() + "-" + String.format("%02d", selectedRefMonth()) + ".xlsx",
                () -> excelWriter.exportKontrolHutang(selectedYear(), selectedRefMonth(), filteredRows),
                false
        );

        Div spacer1 = new Div();
        HorizontalLayout r1 = new HorizontalLayout(yearCombo, refMonthCombo, statusFilter, typeFilter, searchField, spacer1, pdfBtn, xlsBtn);
        r1.setWidthFull();
        r1.setSpacing(true);
        r1.setAlignItems(Alignment.END);
        r1.expand(spacer1);
        r1.getStyle().set("flex-wrap", "wrap").set("row-gap", "0.5rem");

        inlineSummary.getStyle().set("font-size", "0.84rem").set("color", "var(--kop-text)").set("font-weight", "500");
        Div spacer2 = new Div();
        HorizontalLayout toggleGroup = new HorizontalLayout(modeSimpleBtn, modeMatrixBtn);
        toggleGroup.setSpacing(false);
        toggleGroup.getStyle().set("border", "1px solid var(--kop-border)").set("border-radius", "8px").set("padding", "2px").set("background", "#f8fafc");

        HorizontalLayout r2 = new HorizontalLayout(inlineSummary, includeLunasCb, spacer2, toggleGroup);
        r2.setWidthFull();
        r2.setSpacing(true);
        r2.setAlignItems(Alignment.CENTER);
        r2.expand(spacer2);
        r2.getStyle().set("margin-top", "0.65rem").set("flex-wrap", "wrap").set("gap", "0.5rem");

        VerticalLayout wrap = new VerticalLayout(r1, r2);
        wrap.setPadding(false);
        wrap.setSpacing(false);
        wrap.setWidthFull();
        return wrap;
    }

    private Div buildLegendStrip() {
        Div strip = new Div();
        strip.getStyle()
                .set("display", "flex")
                .set("align-items", "center")
                .set("flex-wrap", "wrap")
                .set("gap", "0.65rem")
                .set("font-size", "0.78rem")
                .set("color", "var(--kop-muted)")
                .set("margin", "0.45rem 0 0.55rem 0");

        Span ok = paidIcon();
        Span rapel = rapelIcon();
        Span red = unpaidIcon();
        Span due = new Span("Jatuh Tempo");
        due.addClassName("kop-badge-warn");
        strip.add(
                ok, new Span("= Sudah bayar"),
                rapel, new Span("= Tertutup rapel"),
                red, new Span("= Belum bayar"),
                due, new Span("= Jatuh tempo"),
                new Span("  •  Klik baris untuk lihat rincian 12 bulan.")
        );
        return strip;
    }

    private void configureSimpleGrid() {
        simpleGrid.setWidthFull();
        simpleGrid.addClassName("kop-friendly-grid");
        simpleGrid.addThemeVariants(GridVariant.LUMO_ROW_STRIPES, GridVariant.LUMO_NO_BORDER);
        simpleGrid.setHeight("500px");

        simpleGrid.addColumn(r -> String.format("%03d", r.noAnggota()))
                .setHeader("No.").setWidth("70px").setFlexGrow(0);

        simpleGrid.addComponentColumn(r -> {
            Div cell = new Div();
            Div name = new Div(r.nama());
            name.getStyle().set("font-weight", "600").set("line-height", "1.25");
            String tipo = "JANGKA_PENDEK".equals(r.loanType())
                    ? "Sementara " + r.tenorBulan() + "X"
                    : "Reguler " + r.tenorBulan() + "X";
            String realLbl = r.tglRealisasi() == null
                    ? ""
                    : " • Realisasi " + MONTHS_SHORT[r.tglRealisasi().getMonthValue() - 1] + " " + r.tglRealisasi().getYear();
            Div sub = new Div(r.noPk() + " • " + tipo + realLbl);
            sub.getStyle().set("font-size", "0.74rem").set("color", "var(--kop-muted)");
            cell.add(name, sub);
            return cell;
        }).setHeader("Nama Peminjam").setFlexGrow(2);

        simpleGrid.addColumn(r -> r.sisaPokok().formatRupiah())
                .setHeader("Sisa Pokok").setTextAlign(ColumnTextAlign.END)
                .setPartNameGenerator(r -> "tabular-nums").setWidth("145px").setFlexGrow(0);

        simpleMonthCol = simpleGrid.addComponentColumn(r -> {
            int idx = selectedRefMonth() - 1;
            MonthPayStatus ms = r.monthStatuses()[idx];
            if (ms == MonthPayStatus.PAID) {
                boolean rapel = r.totalPerMonth()[idx] == 0;
                String label = rapel
                        ? "Tertutup rapel"
                        : Money.of(r.totalPerMonth()[idx]).formatRupiah();
                HorizontalLayout box = new HorizontalLayout(rapel ? rapelIcon() : paidIcon(), new Span(label));
                box.setSpacing(false);
                box.setAlignItems(Alignment.CENTER);
                box.getStyle().set("gap", "0.45rem")
                        .set("color", rapel ? "#0369a1" : "#15803d")
                        .set("font-weight", "600");
                return box;
            } else if (ms == MonthPayStatus.UNPAID) {
                HorizontalLayout box = new HorizontalLayout(unpaidIcon(), new Span("Belum bayar"));
                box.setSpacing(false);
                box.setAlignItems(Alignment.CENTER);
                box.getStyle().set("gap", "0.45rem").set("color", "#b91c1c").set("font-weight", "600");
                return box;
            } else if (ms == MonthPayStatus.SETTLED) {
                Span s = new Span("Lunas");
                s.addClassName("kop-badge-ok");
                return s;
            }
            String matLabel = formatMaturityLabel(r);
            if ("JANGKA_PENDEK".equals(r.loanType()) && !matLabel.isEmpty()) {
                Span s = new Span("Jatuh tempo " + matLabel);
                s.addClassName("kop-cell-muted");
                return s;
            }
            if (r.tglRealisasi() != null && r.tglRealisasi().getYear() == selectedYear()
                    && r.tglRealisasi().getMonthValue() >= selectedRefMonth()) {
                Span s = new Span("Belum jatuh tempo");
                s.addClassName("kop-cell-muted");
                return s;
            }
            return new Span("");
        }).setHeader("Status Bulan Ini").setWidth("185px").setFlexGrow(0);

        simpleGrid.addComponentColumn(r -> {
            Div cell = new Div();
            String matLabel = formatMaturityLabel(r);
            HorizontalLayout badgeRow = new HorizontalLayout();
            badgeRow.setSpacing(false);
            badgeRow.setAlignItems(Alignment.CENTER);
            badgeRow.getStyle().set("gap", "0.3rem").set("flex-wrap", "wrap");

            if (r.pastMaturity()) {
                Span s = new Span("Jatuh Tempo" + (matLabel.isEmpty() ? "" : " (" + matLabel + ")"));
                s.addClassName("kop-badge-warn");
                badgeRow.add(s);
                if (r.unpaidMonthsCount() > 0) {
                    Span u = new Span(r.unpaidMonthsCount() + " bln");
                    u.addClassName("kop-badge-err");
                    badgeRow.add(u);
                }
            } else if (r.unpaidMonthsCount() == 0) {
                if ("LUNAS".equals(r.loanStatus())) {
                    Span s = new Span("Lunas");
                    s.addClassName("kop-badge-ok");
                    badgeRow.add(s);
                } else if ("JANGKA_PENDEK".equals(r.loanType()) && r.paidMonthsCount() == 0) {
                    Span s = new Span("Belum jatuh tempo");
                    s.addClassName("kop-badge-muted");
                    badgeRow.add(s);
                } else {
                    Span s = new Span("Lancar");
                    s.addClassName("kop-badge-ok");
                    badgeRow.add(s);
                }
            } else {
                Span s = new Span(r.unpaidMonthsCount() + " bulan");
                s.addClassName(r.unpaidMonthsCount() >= 2 ? "kop-badge-err" : "kop-badge-warn");
                badgeRow.add(s);
            }
            cell.add(badgeRow);

            if (r.paidMonthsCount() > 0) {
                boolean hasRapel = hasRapelCoverage(r);
                Div paidLine = new Div("Sudah: " + formatMonthsForStatus(r, MonthPayStatus.PAID, true)
                        + (hasRapel ? " (incl. rapel)" : ""));
                paidLine.addClassNames("kop-month-subtext", "kop-month-subtext-paid");
                cell.add(paidLine);
            }
            if (r.unpaidMonthsCount() > 0) {
                int prevYear = selectedYear() - 1;
                String curUnpaid = formatMonthsForStatus(r, MonthPayStatus.UNPAID, false);
                String unpaidText;
                if (r.priorUnpaidMonthsCount() > 0 && r.currentYearUnpaidMonthsCount() > 0) {
                    unpaidText = "Belum: " + curUnpaid + " (+" + r.priorUnpaidMonthsCount() + " bln s/d " + prevYear + ")";
                } else if (r.priorUnpaidMonthsCount() > 0) {
                    unpaidText = "Belum: " + r.priorUnpaidMonthsCount() + " bln (s/d " + prevYear + ")";
                } else {
                    unpaidText = "Belum: " + curUnpaid;
                }
                Div unpaidLine = new Div(unpaidText);
                unpaidLine.addClassNames("kop-month-subtext", "kop-month-subtext-unpaid");
                cell.add(unpaidLine);
            }
            if ("JANGKA_PENDEK".equals(r.loanType()) && !r.pastMaturity()
                    && !"LUNAS".equals(r.loanStatus()) && !matLabel.isEmpty()) {
                Div dueLine = new Div("Jatuh tempo: " + matLabel);
                dueLine.addClassName("kop-month-subtext");
                cell.add(dueLine);
            }
            return cell;
        }).setHeader("Ringkasan & Tunggakan").setWidth("265px").setFlexGrow(1);

        simpleGrid.addColumn(KontrolHutangRow::noHp)
                .setHeader("No. HP").setWidth("130px").setFlexGrow(0);

        if (!readOnly && onPayMember != null) {
            simpleGrid.addComponentColumn(r -> payButton(r.noAnggota(), !"LUNAS".equals(r.loanStatus())))
                    .setHeader("Aksi").setWidth("145px").setFlexGrow(0).setTextAlign(ColumnTextAlign.END);
        }

        simpleGrid.setDetailsVisibleOnClick(true);
        simpleGrid.setItemDetailsRenderer(new ComponentRenderer<>(this::buildHutangDetailPanel));
    }

    private void configureMatrixGrid() {
        matrixGrid.setWidthFull();
        matrixGrid.addThemeVariants(GridVariant.LUMO_COMPACT, GridVariant.LUMO_ROW_STRIPES, GridVariant.LUMO_NO_BORDER);
        matrixGrid.setHeight("500px");

        matrixGrid.addColumn(r -> String.format("%03d", r.noAnggota()))
                .setHeader("No.").setWidth("58px").setFlexGrow(0).setFrozen(true);

        matrixGrid.addComponentColumn(r -> {
            Div cell = new Div();
            Div name = new Div(r.nama());
            name.getStyle().set("font-weight", "600").set("font-size", "0.82rem").set("line-height", "1.2");
            Div sub = new Div(("JANGKA_PENDEK".equals(r.loanType()) ? "Sem " : "Reg ") + r.tenorBulan() + "X");
            sub.getStyle().set("font-size", "0.68rem").set("color", "var(--kop-muted)");
            cell.add(name, sub);
            return cell;
        }).setHeader("Nama Peminjam").setWidth("180px").setFlexGrow(0).setFrozen(true);

        matrixGrid.addColumn(r -> r.sisaPokok().formatPlain())
                .setHeader("Sisa Pokok").setTextAlign(ColumnTextAlign.END)
                .setPartNameGenerator(r -> "tabular-nums").setWidth("102px").setFlexGrow(0);

        for (int m = 0; m < 12; m++) {
            int idx = m;
            matrixGrid.addComponentColumn(r -> {
                MonthPayStatus ms = r.monthStatuses()[idx];
                if (ms == MonthPayStatus.UNPAID) {
                    Span s = unpaidIcon();
                    s.getElement().setAttribute("title", "Belum bayar " + MONTHS_FULL[idx]);
                    return s;
                } else if (ms == MonthPayStatus.PAID) {
                    boolean rapel = r.totalPerMonth()[idx] == 0;
                    Span s = rapel ? rapelIcon() : paidIcon();
                    String tip = !rapel
                            ? MONTHS_FULL[idx] + ": " + Money.of(r.totalPerMonth()[idx]).formatRupiah()
                                    + " (Pokok " + Money.of(r.pokokPerMonth()[idx]).formatPlain()
                                    + " + Bunga " + Money.of(r.bungaPerMonth()[idx]).formatPlain() + ")"
                            : MONTHS_FULL[idx] + ": Tertutup rapel angsuran pokok";
                    s.getElement().setAttribute("title", tip);
                    return s;
                } else if (ms == MonthPayStatus.SETTLED) {
                    Span s = new Span("Lunas");
                    s.addClassName("kop-cell-muted");
                    return s;
                }
                return new Span("");
            }).setHeader(MONTHS_SHORT[m]).setTextAlign(ColumnTextAlign.CENTER).setWidth("58px").setFlexGrow(0);
        }

        matrixGrid.addComponentColumn(r -> {
            Span s = new Span(r.unpaidMonthsCount() > 0 ? r.unpaidMonthsCount() + " bln" : "-");
            if (r.priorUnpaidMonthsCount() > 0) {
                s.getElement().setAttribute("title",
                        r.priorUnpaidMonthsCount() + " bln s/d " + (selectedYear() - 1)
                                + " + " + r.currentYearUnpaidMonthsCount() + " bln di " + selectedYear());
            }
            return s;
        }).setHeader("Tunggak").setTextAlign(ColumnTextAlign.CENTER).setWidth("74px").setFlexGrow(0);
        matrixGrid.addColumn(KontrolHutangRow::noHp).setHeader("No. HP").setWidth("120px").setFlexGrow(0);

        if (!readOnly && onPayMember != null) {
            matrixGrid.addComponentColumn(r -> payButton(r.noAnggota(), !"LUNAS".equals(r.loanStatus())))
                    .setHeader("Aksi").setWidth("135px").setFlexGrow(0).setFrozenToEnd(true);
        }

        matrixGrid.setDetailsVisibleOnClick(true);
        matrixGrid.setItemDetailsRenderer(new ComponentRenderer<>(this::buildHutangDetailPanel));
    }

    private Div buildHutangDetailPanel(KontrolHutangRow r) {
        Div panel = new Div();
        panel.addClassName("kop-detail-panel");

        String tipo = "JANGKA_PENDEK".equals(r.loanType()) ? "Sementara " + r.tenorBulan() + "X" : "Reguler " + r.tenorBulan() + "X";
        String realStr = r.tglRealisasi() == null ? "-" : MonthRangeFormatter.formatShortDate(r.tglRealisasi().toString());
        String matLabel = formatMaturityLabel(r);
        Div hdr = new Div(r.noPk() + " • " + tipo
                + " • Realisasi: " + realStr
                + (matLabel.isEmpty() ? "" : " • Jatuh tempo: " + matLabel)
                + " • ATB: " + r.angsuranPokokBulanan().formatRupiah()
                + " • Sisa Pokok: " + r.sisaPokok().formatRupiah());
        hdr.getStyle().set("font-size", "0.78rem").set("font-weight", "600").set("color", "var(--kop-text)");

        Div grid = new Div();
        grid.addClassName("kop-detail-month-grid");
        for (int i = 0; i < 12; i++) {
            MonthPayStatus ms = r.monthStatuses()[i];
            Div card = new Div();
            card.addClassName("kop-detail-month-card");
            Div mTitle = new Div(MONTHS_FULL[i]);
            mTitle.getStyle().set("font-weight", "700");

            if (ms == MonthPayStatus.PAID) {
                boolean rapel = r.totalPerMonth()[i] == 0;
                card.addClassName(rapel ? "rapel" : "paid");
                Div st = new Div(rapel ? "Tertutup rapel" : "Sudah bayar");
                st.getStyle().set("font-weight", "600");
                card.add(mTitle, st);
                if (rapel) {
                    card.add(new Div("Angsuran pokok rapel"));
                } else {
                    card.add(new Div("P: " + Money.of(r.pokokPerMonth()[i]).formatPlain()
                            + " • B: " + Money.of(r.bungaPerMonth()[i]).formatPlain()));
                }
            } else if (ms == MonthPayStatus.UNPAID) {
                card.addClassName("unpaid");
                card.add(mTitle, new Div("Belum bayar"));
            } else if (ms == MonthPayStatus.SETTLED) {
                card.addClassName("settled");
                card.add(mTitle, new Div("Lunas"));
            } else {
                card.addClassName("not-due");
                card.add(mTitle, new Div("Belum jatuh tempo"));
            }
            grid.add(card);
        }

        panel.add(hdr);
        if (r.priorUnpaidMonthsCount() > 0) {
            Div arrearsNote = new Div("Tunggakan sejak realisasi: " + r.unpaidMonthsCount() + " bln ("
                    + r.priorUnpaidMonthsCount() + " bln s/d " + (selectedYear() - 1)
                    + " + " + r.currentYearUnpaidMonthsCount() + " bln di " + selectedYear() + ")");
            arrearsNote.getStyle().set("font-size", "0.75rem").set("font-weight", "600")
                    .set("color", "#b91c1c").set("margin-top", "0.2rem");
            panel.add(arrearsNote);
        }
        panel.add(grid);
        return panel;
    }

    private static String formatMaturityLabel(KontrolHutangRow r) {
        if (r.tglRealisasi() == null || r.tenorBulan() <= 0) {
            return "";
        }
        LocalDate m = r.tglRealisasi().plusMonths(r.tenorBulan());
        return MONTHS_SHORT[m.getMonthValue() - 1] + " " + m.getYear();
    }

    private static boolean hasRapelCoverage(KontrolHutangRow r) {
        for (int i = 0; i < 12; i++) {
            if (r.monthStatuses()[i] == MonthPayStatus.PAID && r.totalPerMonth()[i] == 0) {
                return true;
            }
        }
        return false;
    }

    private static String formatMonthsForStatus(KontrolHutangRow r, MonthPayStatus target, boolean includeCount) {
        List<Integer> months = new ArrayList<>();
        for (int i = 0; i < 12; i++) {
            if (r.monthStatuses()[i] == target) {
                months.add(i + 1);
            }
        }
        return MonthRangeFormatter.formatMonths(months, includeCount);
    }

    private Button payButton(int noAnggota, boolean enabled) {
        Button btn = new Button("Terima Bayar", VaadinIcon.CASH.create(), e -> onPayMember.accept(noAnggota));
        btn.addThemeVariants(ButtonVariant.LUMO_SMALL, ButtonVariant.LUMO_SUCCESS, ButtonVariant.LUMO_PRIMARY);
        btn.setEnabled(enabled);
        btn.getStyle().set("margin", "0");
        return btn;
    }

    public void refresh() {
        int fy = selectedYear();
        int ref = selectedRefMonth();
        boolean incLunas = Boolean.TRUE.equals(includeLunasCb.getValue());
        allRows = reportingService.getKontrolHutang(fy, ref, incLunas);

        if (simpleMonthCol != null) {
            simpleMonthCol.setHeader("Bayar " + MONTHS_FULL[ref - 1]);
        }

        long activeCount = allRows.stream().filter(r -> !"LUNAS".equals(r.loanStatus())).count();
        long unpaidRef = allRows.stream().filter(KontrolHutangRow::unpaidInRefMonth).count();
        long overdue = allRows.stream().filter(KontrolHutangRow::pastMaturity).count();
        long sumSisa = allRows.stream().mapToLong(r -> r.sisaPokok().rupiah()).sum();

        inlineSummary.setText(
                activeCount + " pinjaman aktif  •  Belum bayar " + MONTHS_FULL[ref - 1] + ": " + unpaidRef
                        + (overdue > 0 ? "  •  Jatuh tempo: " + overdue : "")
                        + "  •  Total sisa pokok: " + Money.of(sumSisa).formatRupiah()
        );

        applyFilters();
        if (onCountsUpdated != null) {
            onCountsUpdated.run();
        }
    }

    public void filterToUnpaidRefMonth() {
        statusFilter.setValue("Belum Bayar Bulan Ini");
    }

    private void applyFilters() {
        String st = statusFilter.getValue() == null ? "Semua" : statusFilter.getValue();
        String tp = typeFilter.getValue() == null ? "Semua Jenis" : typeFilter.getValue();
        String q = searchField.getValue() == null ? "" : searchField.getValue().trim().toLowerCase(Locale.ROOT);

        filteredRows = allRows.stream().filter(r -> {
            boolean stOk = switch (st) {
                case "Belum Bayar Bulan Ini" -> r.unpaidInRefMonth();
                case "Punya Tunggakan" -> r.unpaidMonthsCount() > 0;
                case "Jatuh Tempo" -> r.pastMaturity();
                case "Sudah Bayar" -> !r.unpaidInRefMonth() && r.unpaidMonthsCount() == 0;
                default -> true;
            };
            if (!stOk) return false;
            boolean tpOk = switch (tp) {
                case "Reguler" -> "REGULER".equals(r.loanType());
                case "Sementara" -> "JANGKA_PENDEK".equals(r.loanType());
                default -> true;
            };
            if (!tpOk) return false;
            if (!q.isEmpty()) {
                return r.nama().toLowerCase(Locale.ROOT).contains(q)
                        || r.noPk().toLowerCase(Locale.ROOT).contains(q)
                        || String.valueOf(r.noAnggota()).equals(q)
                        || String.format("%03d", r.noAnggota()).equals(q);
            }
            return true;
        }).toList();

        pager.resetToFirstPage();
    }

    private void renderPage(int page, int pageSize) {
        int total = filteredRows.size();
        int safePage = Math.max(1, page);
        int from = Math.min(total, (safePage - 1) * pageSize);
        int to = Math.min(total, from + pageSize);
        List<KontrolHutangRow> slice = filteredRows.subList(from, to);
        simpleGrid.setItems(slice);
        matrixGrid.setItems(slice);
        pager.update(new PageResult<>(slice, safePage, pageSize, total));
    }

    private int selectedYear() {
        return yearCombo.getValue() == null ? 2026 : yearCombo.getValue();
    }

    private int selectedRefMonth() {
        return refMonthCombo.getValue() == null ? LocalDate.now().getMonthValue() : refMonthCombo.getValue();
    }

    private static Span paidIcon() {
        Span s = new Span(VaadinIcon.CHECK.create());
        s.addClassName("kop-cell-paid-icon");
        return s;
    }

    private static Span rapelIcon() {
        Span s = new Span(VaadinIcon.CHECK.create());
        s.addClassName("kop-cell-rapel-icon");
        return s;
    }

    private static Span unpaidIcon() {
        Span s = new Span(VaadinIcon.CLOSE_SMALL.create());
        s.addClassName("kop-cell-unpaid");
        return s;
    }

    private static Anchor downloadLink(
            String label, VaadinIcon icon, String mime,
            Supplier<String> filenameSupplier, Supplier<byte[]> bytesSupplier, boolean primary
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
        btn.addThemeVariants(ButtonVariant.LUMO_SMALL);
        if (primary) btn.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        btn.getStyle().set("margin", "0");
        a.add(btn);
        return a;
    }
}
