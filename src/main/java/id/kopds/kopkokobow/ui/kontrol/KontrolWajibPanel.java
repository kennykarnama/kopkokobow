package id.kopds.kopkokobow.ui.kontrol;

import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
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
import id.kopds.kopkokobow.reporting.domain.KontrolWajibRow;
import id.kopds.kopkokobow.reporting.domain.MonthPayStatus;
import id.kopds.kopkokobow.reporting.infrastructure.PdfReportWriter;
import id.kopds.kopkokobow.reporting.infrastructure.PoiExcelReportWriter;
import id.kopds.kopkokobow.settings.application.PolicySettingsService;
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
 * Friendly control list for Simpanan Wajib.
 * Defaults to a calm, zero-horizontal-scroll "Bulan Ini" view with readable 14px rows,
 * green checkmarks for paid, red X icons for unpaid, and a 1-click toggle to "Rekap 12 Bulan".
 */
public class KontrolWajibPanel extends VerticalLayout {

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
    private final transient PolicySettingsService policyService;
    private final transient PdfReportWriter pdfWriter;
    private final transient PoiExcelReportWriter excelWriter;
    private final boolean readOnly;
    private final transient IntConsumer onPayMember;
    private final transient Runnable onCountsUpdated;

    private final ComboBox<Integer> yearCombo = new ComboBox<>("Tahun");
    private final ComboBox<Integer> refMonthCombo = new ComboBox<>("Bulan");
    private final ComboBox<String> statusFilter = new ComboBox<>("Tampilkan");
    private final TextField searchField = new TextField();

    private final Button modeSimpleBtn = new Button("Bulan Ini");
    private final Button modeMatrixBtn = new Button("Rekap 12 Bulan");
    private boolean matrixMode = false;

    private final Span inlineSummary = new Span();
    private final Grid<KontrolWajibRow> simpleGrid = new Grid<>();
    private final Grid<KontrolWajibRow> matrixGrid = new Grid<>();
    private Grid.Column<KontrolWajibRow> simpleMonthCol;
    private final PaginationBar pager;

    private List<KontrolWajibRow> allRows = List.of();
    private List<KontrolWajibRow> filteredRows = List.of();

    public KontrolWajibPanel(
            ReportingQueryService reportingService,
            PolicySettingsService policyService,
            PdfReportWriter pdfWriter,
            PoiExcelReportWriter excelWriter,
            boolean readOnly,
            IntConsumer onPayMember,
            Runnable onCountsUpdated
    ) {
        this.reportingService = reportingService;
        this.policyService = policyService;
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

        statusFilter.setItems("Semua", "Belum Bayar Bulan Ini", "Punya Tunggakan", "Sudah Lunas");
        statusFilter.setValue("Semua");
        statusFilter.setWidth("195px");
        statusFilter.addValueChangeListener(e -> applyFilters());

        searchField.setPlaceholder("Cari nama / no. anggota...");
        searchField.setPrefixComponent(VaadinIcon.SEARCH.create());
        searchField.setClearButtonVisible(true);
        searchField.setWidth("240px");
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
                () -> "kontrol-wajib-" + selectedYear() + "-" + String.format("%02d", selectedRefMonth()) + ".pdf",
                () -> pdfWriter.exportKontrolWajib(selectedYear(), selectedRefMonth(), statusFilter.getValue(), filteredRows),
                true
        );
        Anchor xlsBtn = downloadLink(
                "Excel", VaadinIcon.FILE_TABLE, XLSX_MIME,
                () -> "kontrol-wajib-" + selectedYear() + "-" + String.format("%02d", selectedRefMonth()) + ".xlsx",
                () -> excelWriter.exportKontrolWajib(selectedYear(), selectedRefMonth(), filteredRows),
                false
        );

        Div spacer1 = new Div();
        HorizontalLayout r1 = new HorizontalLayout(yearCombo, refMonthCombo, statusFilter, searchField, spacer1, pdfBtn, xlsBtn);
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

        HorizontalLayout r2 = new HorizontalLayout(inlineSummary, spacer2, toggleGroup);
        r2.setWidthFull();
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
        strip.add(
                ok, new Span("= Sudah bayar"),
                rapel, new Span("= Bayar rapel (di bulan lain)"),
                red, new Span("= Belum bayar"),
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
                .setHeader("No.").setWidth("72px").setFlexGrow(0);

        simpleGrid.addComponentColumn(r -> {
            Div cell = new Div();
            Div name = new Div(r.nama());
            name.getStyle().set("font-weight", "600").set("line-height", "1.25");
            Div sub = new Div("No. Urut " + r.noUrut());
            sub.getStyle().set("font-size", "0.74rem").set("color", "var(--kop-muted)");
            cell.add(name, sub);
            return cell;
        }).setHeader("Nama Anggota").setFlexGrow(2);

        simpleMonthCol = simpleGrid.addComponentColumn(r -> {
            int idx = selectedRefMonth() - 1;
            MonthPayStatus ms = r.monthStatuses()[idx];
            if (ms == MonthPayStatus.PAID) {
                boolean rapel = isRapelMonth(r, idx);
                String text = Money.of(r.wajibPerMonth()[idx]).formatRupiah() + (rapel ? " (rapel)" : "");
                HorizontalLayout box = new HorizontalLayout(rapel ? rapelIcon() : paidIcon(), new Span(text));
                box.setSpacing(false);
                box.setAlignItems(Alignment.CENTER);
                box.getStyle().set("gap", "0.4rem")
                        .set("color", rapel ? "#0369a1" : "#15803d")
                        .set("font-weight", "600");
                String pd = getPaidDate(r, idx);
                if (!pd.isBlank()) {
                    box.getElement().setAttribute("title", "Dibayar tgl " + MonthRangeFormatter.formatShortDate(pd));
                }
                return box;
            } else if (ms == MonthPayStatus.UNPAID) {
                HorizontalLayout box = new HorizontalLayout(unpaidIcon(), new Span("Belum bayar"));
                box.setSpacing(false);
                box.setAlignItems(Alignment.CENTER);
                box.getStyle().set("gap", "0.45rem").set("color", "#b91c1c").set("font-weight", "600");
                return box;
            } else {
                return new Span("");
            }
        }).setHeader("Status Bulan Ini").setWidth("185px").setFlexGrow(0);

        simpleGrid.addComponentColumn(r -> {
            Div cell = new Div();
            if (r.unpaidMonthsCount() == 0) {
                Span s = new Span("Lunas (" + r.paidMonthsCount() + "/12)");
                s.addClassName("kop-badge-ok");
                cell.add(s);
            } else {
                Span s = new Span(r.unpaidMonthsCount() + " bulan • " + r.estimasiTunggakan().formatRupiah());
                s.addClassName(r.unpaidMonthsCount() >= 2 ? "kop-badge-err" : "kop-badge-warn");
                cell.add(s);
            }
            if (r.paidMonthsCount() > 0) {
                Div paidLine = new Div("Sudah: " + formatMonthsForStatus(r, MonthPayStatus.PAID, true));
                paidLine.addClassNames("kop-month-subtext", "kop-month-subtext-paid");
                cell.add(paidLine);
            }
            if (r.unpaidMonthsCount() > 0) {
                Div unpaidLine = new Div("Belum: " + formatMonthsForStatus(r, MonthPayStatus.UNPAID, false));
                unpaidLine.addClassNames("kop-month-subtext", "kop-month-subtext-unpaid");
                cell.add(unpaidLine);
            }
            return cell;
        }).setHeader("Ringkasan & Tunggakan").setWidth("280px").setFlexGrow(1);

        simpleGrid.addColumn(KontrolWajibRow::noHp)
                .setHeader("No. HP").setWidth("135px").setFlexGrow(0);

        if (!readOnly && onPayMember != null) {
            simpleGrid.addComponentColumn(r -> payButton(r.noAnggota()))
                    .setHeader("Aksi").setWidth("145px").setFlexGrow(0).setTextAlign(ColumnTextAlign.END);
        }

        simpleGrid.setDetailsVisibleOnClick(true);
        simpleGrid.setItemDetailsRenderer(new ComponentRenderer<>(this::buildWajibDetailPanel));
    }

    private void configureMatrixGrid() {
        matrixGrid.setWidthFull();
        matrixGrid.addThemeVariants(GridVariant.LUMO_COMPACT, GridVariant.LUMO_ROW_STRIPES, GridVariant.LUMO_NO_BORDER);
        matrixGrid.setHeight("500px");

        matrixGrid.addColumn(r -> String.format("%03d", r.noAnggota()))
                .setHeader("No.").setWidth("58px").setFlexGrow(0).setFrozen(true);

        matrixGrid.addComponentColumn(r -> {
            Div name = new Div(r.nama());
            name.getStyle().set("font-weight", "600").set("font-size", "0.82rem");
            return name;
        }).setHeader("Nama Anggota").setWidth("185px").setFlexGrow(0).setFrozen(true);

        for (int m = 0; m < 12; m++) {
            int idx = m;
            matrixGrid.addComponentColumn(r -> {
                MonthPayStatus ms = r.monthStatuses()[idx];
                if (ms == MonthPayStatus.UNPAID) {
                    Span s = unpaidIcon();
                    s.getElement().setAttribute("title", "Belum bayar " + MONTHS_FULL[idx]);
                    return s;
                } else if (ms == MonthPayStatus.PAID) {
                    boolean rapel = isRapelMonth(r, idx);
                    Span s = rapel ? rapelIcon() : paidIcon();
                    long dauk = r.daukPerMonth()[idx];
                    String pd = MonthRangeFormatter.formatShortDate(getPaidDate(r, idx));
                    String tip = MONTHS_FULL[idx]
                            + " • Wajib: " + Money.of(r.wajibPerMonth()[idx]).formatRupiah()
                            + (dauk > 0 ? " • APJAK: " + Money.of(dauk).formatRupiah() : "")
                            + (pd.isBlank() ? "" : " • Tgl bayar: " + pd)
                            + (rapel ? " (Rapel)" : "");
                    s.getElement().setAttribute("title", tip);
                    return s;
                }
                return new Span("");
            }).setHeader(MONTHS_SHORT[m]).setTextAlign(ColumnTextAlign.CENTER).setWidth("58px").setFlexGrow(0);
        }

        matrixGrid.addColumn(r -> r.unpaidMonthsCount() > 0 ? r.unpaidMonthsCount() + " bln" : "-")
                .setHeader("Tunggak").setTextAlign(ColumnTextAlign.CENTER).setWidth("76px").setFlexGrow(0);
        matrixGrid.addColumn(KontrolWajibRow::noHp).setHeader("No. HP").setWidth("125px").setFlexGrow(0);

        if (!readOnly && onPayMember != null) {
            matrixGrid.addComponentColumn(r -> payButton(r.noAnggota()))
                    .setHeader("Aksi").setWidth("135px").setFlexGrow(0).setFrozenToEnd(true);
        }

        matrixGrid.setDetailsVisibleOnClick(true);
        matrixGrid.setItemDetailsRenderer(new ComponentRenderer<>(this::buildWajibDetailPanel));
    }

    private Div buildWajibDetailPanel(KontrolWajibRow r) {
        Div panel = new Div();
        panel.addClassName("kop-detail-panel");

        Div hdr = new Div("Rincian Iuran Tahun " + selectedYear() + " — " + r.nama()
                + "  •  Total Wajib: " + r.totalWajibSetahun().formatRupiah()
                + "  •  Total Wajib+APJAK: " + r.totalWajibDaukSetahun().formatRupiah());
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
                boolean rapel = isRapelMonth(r, i);
                card.addClassName(rapel ? "rapel" : "paid");
                Div st = new Div(rapel ? "Lunas (Rapel)" : "Lunas");
                st.getStyle().set("font-weight", "600");
                Div amt = new Div("W: " + Money.of(r.wajibPerMonth()[i]).formatPlain()
                        + (r.daukPerMonth()[i] > 0 ? " • A: " + Money.of(r.daukPerMonth()[i]).formatPlain() : ""));
                card.add(mTitle, st, amt);
                String pd = MonthRangeFormatter.formatShortDate(getPaidDate(r, i));
                if (!pd.isBlank()) {
                    Div dt = new Div("Tgl: " + pd);
                    dt.getStyle().set("opacity", "0.85");
                    card.add(dt);
                }
            } else if (ms == MonthPayStatus.UNPAID) {
                card.addClassName("unpaid");
                card.add(mTitle, new Div("Belum bayar"));
            } else {
                card.addClassName("not-due");
                card.add(mTitle, new Div("Belum jatuh tempo"));
            }
            grid.add(card);
        }

        panel.add(hdr, grid);
        return panel;
    }

    private static boolean isRapelMonth(KontrolWajibRow r, int monthIdx) {
        if (r.monthStatuses()[monthIdx] != MonthPayStatus.PAID) return false;
        String pd = getPaidDate(r, monthIdx);
        if (pd.isBlank()) return false;
        try {
            String iso = pd.length() > 10 ? pd.substring(0, 10) : pd;
            LocalDate d = LocalDate.parse(iso);
            return d.getMonthValue() != (monthIdx + 1);
        } catch (Exception ignored) {
            return false;
        }
    }

    private static String getPaidDate(KontrolWajibRow r, int monthIdx) {
        String[] dates = r.paidDatesPerMonth();
        if (dates == null || monthIdx < 0 || monthIdx >= dates.length || dates[monthIdx] == null) {
            return "";
        }
        return dates[monthIdx].trim();
    }

    private static String formatMonthsForStatus(KontrolWajibRow r, MonthPayStatus target, boolean includeCount) {
        List<Integer> months = new ArrayList<>();
        for (int i = 0; i < 12; i++) {
            if (r.monthStatuses()[i] == target) {
                months.add(i + 1);
            }
        }
        return MonthRangeFormatter.formatMonths(months, includeCount);
    }

    private Button payButton(int noAnggota) {
        Button btn = new Button("Terima Bayar", VaadinIcon.CASH.create(), e -> onPayMember.accept(noAnggota));
        btn.addThemeVariants(ButtonVariant.LUMO_SMALL, ButtonVariant.LUMO_SUCCESS, ButtonVariant.LUMO_PRIMARY);
        btn.getStyle().set("margin", "0");
        return btn;
    }

    public void refresh() {
        int fy = selectedYear();
        int ref = selectedRefMonth();
        long wajibRate = policyService.loadPolicy().wajibBulanan().rupiah();
        allRows = reportingService.getKontrolWajib(fy, ref, wajibRate);

        if (simpleMonthCol != null) {
            simpleMonthCol.setHeader("Bayar " + MONTHS_FULL[ref - 1]);
        }

        long unpaidRef = allRows.stream().filter(KontrolWajibRow::unpaidInRefMonth).count();
        long paidRef = allRows.size() - unpaidRef;
        long sumArrears = allRows.stream().mapToLong(r -> r.estimasiTunggakan().rupiah()).sum();

        inlineSummary.setText(
                allRows.size() + " anggota aktif  •  Sudah bayar " + MONTHS_FULL[ref - 1] + ": " + paidRef
                        + "  •  Belum bayar: " + unpaidRef
                        + (sumArrears > 0 ? "  •  Perkiraan tunggakan: " + Money.of(sumArrears).formatRupiah() : "")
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
        String q = searchField.getValue() == null ? "" : searchField.getValue().trim().toLowerCase(Locale.ROOT);

        filteredRows = allRows.stream().filter(r -> {
            boolean stOk = switch (st) {
                case "Belum Bayar Bulan Ini" -> r.unpaidInRefMonth();
                case "Punya Tunggakan" -> r.unpaidMonthsCount() > 0;
                case "Sudah Lunas" -> r.unpaidMonthsCount() == 0;
                default -> true;
            };
            if (!stOk) return false;
            if (!q.isEmpty()) {
                return r.nama().toLowerCase(Locale.ROOT).contains(q)
                        || String.valueOf(r.noAnggota()).equals(q)
                        || String.format("%03d", r.noAnggota()).equals(q)
                        || String.valueOf(r.noUrut()).equals(q);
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
        List<KontrolWajibRow> slice = filteredRows.subList(from, to);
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
