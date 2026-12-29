package id.kopds.kopkokobow.ui.loket;

import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.component.datepicker.DatePicker;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.grid.ColumnTextAlign;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.grid.GridVariant;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.H3;
import com.vaadin.flow.component.html.Paragraph;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.notification.NotificationVariant;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.textfield.NumberField;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.data.value.ValueChangeMode;
import com.vaadin.flow.router.BeforeEnterEvent;
import com.vaadin.flow.router.BeforeEnterObserver;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import com.vaadin.flow.spring.security.AuthenticationContext;
import id.kopds.kopkokobow.accounting.domain.AccountCode;
import id.kopds.kopkokobow.membership.application.LoketCollectionService;
import id.kopds.kopkokobow.membership.application.LoketCollectionService.CollectPaymentCmd;
import id.kopds.kopkokobow.membership.application.LoketCollectionService.LoanPaymentInput;
import id.kopds.kopkokobow.membership.application.LoketCollectionService.LoketMemberContext;
import id.kopds.kopkokobow.membership.application.MembershipService;
import id.kopds.kopkokobow.membership.domain.ActiveLoanItem;
import id.kopds.kopkokobow.membership.domain.LoketReceiptSummary;
import id.kopds.kopkokobow.membership.domain.Member;
import id.kopds.kopkokobow.membership.domain.MemberStatus;
import id.kopds.kopkokobow.reporting.application.DashboardSummaryQueryService.MemberSearchBy;
import id.kopds.kopkokobow.reporting.domain.ThermalDisbursementReceiptData;
import id.kopds.kopkokobow.reporting.domain.ThermalReceiptData;
import id.kopds.kopkokobow.reporting.infrastructure.PdfReportWriter;
import id.kopds.kopkokobow.reporting.infrastructure.ThermalPrinterService;
import id.kopds.kopkokobow.shared.domain.DomainException;
import id.kopds.kopkokobow.shared.domain.Money;
import id.kopds.kopkokobow.ui.components.LiveReceiptCard;
import id.kopds.kopkokobow.ui.components.LiveReceiptCard.ReceiptLoanLine;
import id.kopds.kopkokobow.ui.components.ProfileAvatar;
import id.kopds.kopkokobow.ui.components.RapelMonthStrip;
import id.kopds.kopkokobow.ui.components.ThermalReceiptDialog;
import id.kopds.kopkokobow.ui.components.ThermalReceiptDialog.DefaultSlipTab;
import id.kopds.kopkokobow.ui.layout.MainLayout;
import jakarta.annotation.security.PermitAll;
import org.springframework.security.core.userdetails.UserDetails;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Route(value = "loket", layout = MainLayout.class)
@PageTitle("Loket Harian | Koperasi DHS")
@PermitAll
public class LoketAnggotaView extends VerticalLayout implements BeforeEnterObserver {

    private static final int FISCAL_YEAR = 2026;

    private final transient MembershipService membershipService;
    private final transient LoketCollectionService loketService;
    private final transient ThermalPrinterService thermalPrinterService;
    private final transient PdfReportWriter pdfWriter;
    private final transient AuthenticationContext authContext;

    private final ComboBox<MemberSearchBy> searchBy = new ComboBox<>();
    private final TextField searchField = new TextField();
    private final ComboBox<Member> quickSelect = new ComboBox<>();

    private final Div workspaceArea = new Div();
    private final Div historyArea = new Div();

    private LoketMemberContext currentCtx;
    private Runnable onDataChanged;
    private RapelMonthStrip rapelStrip;
    private LiveReceiptCard receiptCard;
    private DatePicker payDatePicker;
    private ComboBox<String> methodCombo;
    private NumberField wajibRateField;
    private NumberField daukRateField;
    private Span duesSummarySpan;
    private Span loanSummarySpan;
    private Button savePrintBtn;
    private Button saveBtn;
    private Span saveHintSpan;
    private final Map<Long, LoanInputRow> loanInputs = new LinkedHashMap<>();

    public LoketAnggotaView(
            MembershipService membershipService,
            LoketCollectionService loketService,
            ThermalPrinterService thermalPrinterService,
            PdfReportWriter pdfWriter,
            AuthenticationContext authContext
    ) {
        this.membershipService = membershipService;
        this.loketService = loketService;
        this.thermalPrinterService = thermalPrinterService;
        this.pdfWriter = pdfWriter;
        this.authContext = authContext;

        addClassName("kop-page");
        setSpacing(true);
        setPadding(false);

        workspaceArea.setWidthFull();
        historyArea.setWidthFull();

        add(buildFinderBar(), workspaceArea, historyArea);
        renderEmptyState();
    }

    public void enableEmbeddedMode(Runnable onDataChanged) {
        this.onDataChanged = onDataChanged;
        removeClassName("kop-page");
    }

    public void selectMemberByNo(int noAnggota) {
        membershipService.findByNoAnggota(noAnggota).ifPresent(m -> {
            searchBy.setValue(MemberSearchBy.NO_ANGGOTA);
            searchField.setValue(String.valueOf(noAnggota));
            quickSelect.setItems(List.of(m));
            quickSelect.setValue(m);
            loadMember(m.id());
        });
    }

    @Override
    public void beforeEnter(BeforeEnterEvent event) {
        List<String> noParams = event.getLocation().getQueryParameters().getParameters().get("no");
        if (noParams != null && !noParams.isEmpty()) {
            String raw = noParams.getFirst().trim();
            if (raw.matches("\\d+")) {
                selectMemberByNo(Integer.parseInt(raw));
            }
        }
    }

    private Div buildFinderBar() {
        Div bar = new Div();
        bar.addClassName("kop-card");
        bar.addClassName("no-print");
        bar.setWidthFull();
        bar.getStyle().set("padding", "0.9rem 1.15rem");

        searchBy.setItems(MemberSearchBy.values());
        searchBy.setItemLabelGenerator(MemberSearchBy::label);
        searchBy.setValue(MemberSearchBy.NAMA);
        searchBy.setWidth("145px");

        searchField.setPlaceholder("Ketik nama anggota...");
        searchField.setPrefixComponent(VaadinIcon.SEARCH.create());
        searchField.setClearButtonVisible(true);
        searchField.setWidth("250px");
        searchField.setValueChangeMode(ValueChangeMode.EAGER);
        searchField.setValueChangeTimeout(200);

        quickSelect.setPlaceholder("Pilih anggota...");
        quickSelect.setItemLabelGenerator(m -> "#" + m.noAnggota().formatted()
                + (m.noUrut() != null ? " (Urut " + m.noUrut() + ")" : "")
                + " — " + m.nama());
        quickSelect.setWidthFull();
        quickSelect.getStyle().set("min-width", "240px");

        Runnable doSearch = () -> {
            MemberSearchBy mode = searchBy.getValue() == null ? MemberSearchBy.NAMA : searchBy.getValue();
            List<Member> found = membershipService.searchMembers(
                    searchField.getValue(), mode, MemberStatus.AKTIF, 1, 25
            ).items();
            quickSelect.setItems(found);
            if (found.size() == 1 && searchField.getValue() != null && !searchField.getValue().isBlank()) {
                quickSelect.setValue(found.getFirst());
                loadMember(found.getFirst().id());
            }
        };

        searchBy.addValueChangeListener(e -> {
            MemberSearchBy mode = e.getValue() == null ? MemberSearchBy.NAMA : e.getValue();
            searchField.setPlaceholder(switch (mode) {
                case NO_URUT -> "No. Urut persis (mis. 1)...";
                case NO_ANGGOTA -> "No. Anggota persis (mis. 001)...";
                case NAMA -> "Ketik nama anggota...";
            });
            doSearch.run();
        });
        searchField.addValueChangeListener(e -> doSearch.run());
        quickSelect.addValueChangeListener(e -> {
            if (e.isFromClient() && e.getValue() != null) {
                loadMember(e.getValue().id());
            }
        });

        List<Member> initial = membershipService.searchMembers("", MemberSearchBy.NAMA, MemberStatus.AKTIF, 1, 25).items();
        quickSelect.setItems(initial);

        HorizontalLayout row = new HorizontalLayout(searchBy, searchField, quickSelect);
        row.setAlignItems(Alignment.CENTER);
        row.setSpacing(true);
        row.setWidthFull();
        row.expand(quickSelect);
        row.getStyle().set("flex-wrap", "wrap").set("row-gap", "0.5rem");
        bar.add(row);
        return bar;
    }

    private void renderEmptyState() {
        workspaceArea.removeAll();
        historyArea.removeAll();
        Div card = new Div();
        card.addClassName("kop-card");
        card.setWidthFull();
        card.getStyle().set("text-align", "center").set("padding", "2.75rem 1.5rem");
        H3 h = new H3("Cari atau pilih anggota aktif untuk mulai transaksi");
        h.getStyle().set("margin", "0 0 0.4rem 0");
        Paragraph p = new Paragraph("Mendukung bayar iuran 1 bulan atau rapel beberapa bulan sekaligus, angsuran pinjaman (normal / bunga saja / pelunasan penuh), serta cetak struk BKM.");
        p.getStyle().set("color", "var(--kop-muted)").set("max-width", "540px").set("margin", "0 auto");
        card.add(h, p);
        workspaceArea.add(card);
    }

    private void loadMember(Long memberId) {
        this.currentCtx = loketService.loadMemberContext(memberId, FISCAL_YEAR);
        this.loanInputs.clear();
        renderWorkspace(currentCtx);
        renderHistory(currentCtx);
        refreshReceipt();
    }

    private void renderWorkspace(LoketMemberContext ctx) {
        workspaceArea.removeAll();
        Member m = ctx.member();

        Div split = new Div();
        split.addClassName("kop-split-loket");
        split.setWidthFull();

        // LEFT PANE: Inputs
        VerticalLayout leftPane = new VerticalLayout();
        leftPane.setPadding(false);
        leftPane.setSpacing(true);
        leftPane.setWidthFull();
        leftPane.getStyle().set("min-width", "0");
        leftPane.addClassName("no-print");

        // 1. Member Banner
        Div mCard = new Div();
        mCard.addClassName("kop-card");
        mCard.setWidthFull();
        HorizontalLayout mRow = new HorizontalLayout();
        mRow.setWidthFull();
        mRow.setAlignItems(Alignment.CENTER);
        mRow.getStyle().set("gap", "0.85rem");
        ProfileAvatar mAvatar = ProfileAvatar.forMember(m, 48);
        Div mInfo = new Div();
        Div mTag = new Div("#" + m.noAnggota().formatted() + (m.noUrut() != null ? " • No. Urut " + m.noUrut() : ""));
        mTag.getStyle().set("font-size", "0.78rem").set("font-weight", "600").set("color", "var(--kop-primary)");
        H3 mName = new H3(m.nama());
        mName.getStyle().set("margin", "0.1rem 0 0 0").set("font-size", "1.18rem");
        mInfo.add(mTag, mName);

        Div mStats = new Div();
        mStats.getStyle().set("text-align", "right").set("font-size", "0.82rem").set("font-variant-numeric", "tabular-nums");
        mStats.add(
                statLine("Total Simpanan: ", m.savings().totalAll().formatRupiah(), "var(--kop-text)"),
                statLine("Sisa Pinjaman Aktif: ", m.activeLoanPrincipal().formatRupiah(),
                        m.activeLoanPrincipal().isPositive() ? "var(--kop-warning)" : "var(--kop-success)")
        );
        mRow.add(mAvatar, mInfo, mStats);
        mRow.expand(mInfo);
        mCard.add(mRow);
        leftPane.add(mCard);

        // 2. Iuran Wajib & DAUK (Rapel)
        Div duesCard = new Div();
        duesCard.addClassName("kop-card");
        duesCard.setWidthFull();
        HorizontalLayout duesHdr = new HorizontalLayout();
        duesHdr.setWidthFull();
        duesHdr.setAlignItems(Alignment.CENTER);
        H3 duesTitle = new H3("1. Iuran Bulanan (Bisa Rapel Multi-Bulan)");
        duesTitle.getStyle().set("margin", "0").set("font-size", "0.98rem");
        duesSummarySpan = new Span("0 bulan dipilih");
        duesSummarySpan.addClassName("kop-badge-ok");
        duesHdr.add(duesTitle, duesSummarySpan);
        duesHdr.expand(duesTitle);

        wajibRateField = rupiahField("Wajib / Bulan (Rp)", ctx.policy().wajibBulanan().rupiah());
        daukRateField = rupiahField("APJAK / DAUK / Bulan (Rp)", ctx.policy().daukBulanan().rupiah());
        wajibRateField.setWidthFull();
        daukRateField.setWidthFull();
        wajibRateField.getStyle().set("min-width", "0");
        daukRateField.getStyle().set("min-width", "0");
        wajibRateField.addValueChangeListener(e -> refreshReceipt());
        daukRateField.addValueChangeListener(e -> refreshReceipt());
        HorizontalLayout rateRow = new HorizontalLayout(wajibRateField, daukRateField);
        rateRow.setWidthFull();
        rateRow.setSpacing(true);
        rateRow.setFlexGrow(1, wajibRateField, daukRateField);
        rateRow.getStyle().set("margin", "0.55rem 0 0.65rem 0");

        rapelStrip = new RapelMonthStrip(months -> refreshReceipt());
        rapelStrip.setMatrix(ctx.duesMatrix());

        duesCard.add(duesHdr, rateRow, rapelStrip);
        leftPane.add(duesCard);

        // 3. Active Loans
        Div loanCard = new Div();
        loanCard.addClassName("kop-card");
        loanCard.setWidthFull();
        HorizontalLayout loanHdr = new HorizontalLayout();
        loanHdr.setWidthFull();
        loanHdr.setAlignItems(Alignment.CENTER);
        loanHdr.getStyle().set("margin-bottom", "0.6rem");
        H3 loanTitle = new H3("2. Angsuran Pinjaman Aktif");
        loanTitle.getStyle().set("margin", "0").set("font-size", "0.98rem");
        loanHdr.add(loanTitle);
        loanHdr.expand(loanTitle);
        if (!ctx.activeLoans().isEmpty()) {
            loanSummarySpan = new Span("Belum ada angsuran");
            loanSummarySpan.addClassName("kop-badge-muted");
            loanHdr.add(loanSummarySpan);
        } else {
            loanSummarySpan = null;
        }
        loanCard.add(loanHdr);

        if (ctx.activeLoans().isEmpty()) {
            Paragraph none = new Paragraph("Anggota ini tidak memiliki pinjaman aktif.");
            none.getStyle().set("color", "var(--kop-muted)").set("font-size", "0.85rem").set("margin", "0");
            loanCard.add(none);
        } else {
            for (ActiveLoanItem loan : ctx.activeLoans()) {
                loanCard.add(buildLoanInputCard(loan, ctx.policy().metodeBunga()));
            }
        }
        leftPane.add(loanCard);

        // RIGHT PANE: Sticky Receipt + Controls
        VerticalLayout rightPane = new VerticalLayout();
        rightPane.setPadding(false);
        rightPane.setSpacing(true);
        rightPane.setWidthFull();
        rightPane.getStyle().set("position", "sticky").set("top", "1rem").set("min-width", "0");

        Div metaCard = new Div();
        metaCard.addClassName("kop-card");
        metaCard.addClassName("no-print");
        metaCard.setWidthFull();

        payDatePicker = new DatePicker("Tanggal Bayar");
        payDatePicker.setValue(LocalDate.now());
        payDatePicker.setWidthFull();
        payDatePicker.getStyle().set("min-width", "0");
        payDatePicker.addValueChangeListener(e -> refreshReceipt());

        methodCombo = new ComboBox<>("Diterima Via");
        methodCombo.setItems("Kas Tunai", "Bank BRI");
        methodCombo.setValue("Kas Tunai");
        methodCombo.setWidthFull();
        methodCombo.getStyle().set("min-width", "0");
        methodCombo.addValueChangeListener(e -> refreshReceipt());

        HorizontalLayout metaRow = new HorizontalLayout(payDatePicker, methodCombo);
        metaRow.setWidthFull();
        metaRow.setSpacing(true);
        metaRow.setFlexGrow(1, payDatePicker, methodCombo);
        metaCard.add(metaRow);

        receiptCard = new LiveReceiptCard();
        receiptCard.setWidthFull();

        savePrintBtn = new Button("Simpan & Cetak Struk", VaadinIcon.PRINT.create(), e -> submitPayment(true));
        savePrintBtn.addThemeVariants(ButtonVariant.LUMO_PRIMARY, ButtonVariant.LUMO_SUCCESS);
        savePrintBtn.setWidthFull();
        savePrintBtn.setEnabled(false);
        savePrintBtn.getStyle().set("margin", "0");

        saveBtn = new Button("Simpan Pembayaran (Tanpa Cetak)", VaadinIcon.CHECK.create(), e -> submitPayment(false));
        saveBtn.setWidthFull();
        saveBtn.setEnabled(false);
        saveBtn.getStyle().set("margin", "0");

        saveHintSpan = new Span("Pilih bulan iuran atau nominal angsuran di sebelah kiri untuk mengaktifkan simpan.");
        saveHintSpan.setWidthFull();
        saveHintSpan.getStyle().set("font-size", "0.76rem").set("color", "var(--kop-muted)").set("text-align", "center");

        VerticalLayout actionBtns = new VerticalLayout(savePrintBtn, saveBtn, saveHintSpan);
        actionBtns.setPadding(false);
        actionBtns.setSpacing(true);
        actionBtns.setWidthFull();
        actionBtns.addClassName("no-print");

        rightPane.add(metaCard, receiptCard, actionBtns);

        split.add(leftPane, rightPane);
        workspaceArea.add(split);
    }

    private Div buildLoanInputCard(ActiveLoanItem loan, String metodeBunga) {
        Div box = new Div();
        box.addClassName("kop-loan-pay-card");

        HorizontalLayout hdr = new HorizontalLayout();
        hdr.setWidthFull();
        hdr.setAlignItems(Alignment.CENTER);
        hdr.getStyle().set("flex-wrap", "wrap").set("gap", "0.4rem");
        Span pk = new Span(loan.noPk() + " • " + loan.tenorBulan() + "X (" + loan.sukuBungaPersen() + "%/bln)");
        pk.getStyle().set("font-weight", "700").set("font-size", "0.86rem");
        Span sisa = new Span("Sisa Pokok: " + loan.sisaPokok().formatRupiah());
        sisa.addClassName("kop-badge-warn");
        Span loanStatusBadge = new Span("Belum diisi");
        loanStatusBadge.addClassName("kop-badge-muted");
        hdr.add(pk, sisa, loanStatusBadge);
        hdr.expand(pk);

        NumberField pokokField = rupiahField("Bayar Pokok (Rp)", 0);
        NumberField bungaField = rupiahField("Bayar Bunga (Rp)", 0);
        NumberField atbField = rupiahField("ATB (Rp)", 0);
        atbField.setTooltipText("Angsuran Terbayar Bunga — terisi otomatis, bisa diubah Bendahara");
        pokokField.setWidthFull();
        bungaField.setWidthFull();
        atbField.setWidthFull();
        pokokField.getStyle().set("min-width", "0");
        bungaField.getStyle().set("min-width", "0");
        atbField.getStyle().set("min-width", "0");

        Money normalPokok = loan.scheduledPrincipal();
        Money normalBunga = loan.monthlyInterest(metodeBunga);

        Button btnNormal = new Button("Normal (" + normalPokok.formatPlain() + " + " + normalBunga.formatPlain() + ")");
        btnNormal.addThemeVariants(ButtonVariant.LUMO_SMALL);
        btnNormal.addClassName("kop-preset-btn");
        btnNormal.getStyle().set("margin", "0");

        Button btnBunga = new Button("Bunga Saja");
        btnBunga.addThemeVariants(ButtonVariant.LUMO_SMALL);
        btnBunga.addClassName("kop-preset-btn");
        btnBunga.getStyle().set("margin", "0");

        Button btnLunas = new Button("Pelunasan Penuh");
        btnLunas.addThemeVariants(ButtonVariant.LUMO_SMALL);
        btnLunas.addClassName("kop-preset-btn");
        btnLunas.getStyle().set("margin", "0");

        Button btnClear = new Button("Kosongkan");
        btnClear.addThemeVariants(ButtonVariant.LUMO_SMALL, ButtonVariant.LUMO_TERTIARY);
        btnClear.getStyle().set("margin", "0");

        boolean[] manualAtb = {false};
        boolean[] syncingAtb = {false};
        Runnable syncSuggestedAtb = () -> {
            if (manualAtb[0]) return;
            Money p = Money.of(Math.round(nz(pokokField)));
            Money b = Money.of(Math.round(nz(bungaField)));
            syncingAtb[0] = true;
            try {
                atbField.setValue((double) loan.suggestedAtb(p, b, metodeBunga).rupiah());
            } finally {
                syncingAtb[0] = false;
            }
        };

        Runnable syncPresetVisuals = () -> {
            long pVal = Math.round(nz(pokokField));
            long bVal = Math.round(nz(bungaField));
            boolean hasAmount = pVal > 0 || bVal > 0;

            boolean isNormal = pVal == normalPokok.rupiah() && bVal == normalBunga.rupiah() && hasAmount;
            boolean isBunga = !isNormal && pVal == 0 && bVal == normalBunga.rupiah() && normalBunga.isPositive();
            boolean isLunas = !isNormal && pVal == loan.sisaPokok().rupiah() && bVal == normalBunga.rupiah() && loan.sisaPokok().isPositive();

            btnNormal.setClassName("selected", isNormal);
            btnNormal.setIcon(isNormal ? VaadinIcon.CHECK.create() : null);

            btnBunga.setClassName("selected", isBunga);
            btnBunga.setIcon(isBunga ? VaadinIcon.CHECK.create() : null);

            btnLunas.setClassName("selected", isLunas);
            btnLunas.setIcon(isLunas ? VaadinIcon.CHECK.create() : null);

            btnClear.setEnabled(hasAmount);
            box.setClassName(hasAmount ? "kop-loan-pay-card selected" : "kop-loan-pay-card");

            if (hasAmount) {
                loanStatusBadge.setText("✓ Dibayar: " + Money.of(pVal + bVal).formatRupiah());
                loanStatusBadge.setClassName("kop-badge-ok");
            } else {
                loanStatusBadge.setText("Belum diisi");
                loanStatusBadge.setClassName("kop-badge-muted");
            }
        };

        atbField.addValueChangeListener(e -> {
            if (e.isFromClient() && !syncingAtb[0]) {
                manualAtb[0] = true;
            }
        });
        pokokField.addValueChangeListener(e -> {
            syncSuggestedAtb.run();
            syncPresetVisuals.run();
            refreshReceipt();
        });
        bungaField.addValueChangeListener(e -> {
            syncSuggestedAtb.run();
            syncPresetVisuals.run();
            refreshReceipt();
        });

        btnNormal.addClickListener(e -> {
            manualAtb[0] = false;
            long pVal = Math.round(nz(pokokField));
            long bVal = Math.round(nz(bungaField));
            boolean alreadyNormal = pVal == normalPokok.rupiah() && bVal == normalBunga.rupiah() && (pVal > 0 || bVal > 0);
            if (alreadyNormal) {
                pokokField.setValue(0.0);
                bungaField.setValue(0.0);
            } else {
                pokokField.setValue((double) normalPokok.rupiah());
                bungaField.setValue((double) normalBunga.rupiah());
            }
            syncSuggestedAtb.run();
            syncPresetVisuals.run();
        });

        btnBunga.addClickListener(e -> {
            manualAtb[0] = false;
            long pVal = Math.round(nz(pokokField));
            long bVal = Math.round(nz(bungaField));
            boolean alreadyBunga = pVal == 0 && bVal == normalBunga.rupiah() && normalBunga.isPositive();
            if (alreadyBunga) {
                pokokField.setValue(0.0);
                bungaField.setValue(0.0);
            } else {
                pokokField.setValue(0.0);
                bungaField.setValue((double) normalBunga.rupiah());
            }
            syncSuggestedAtb.run();
            syncPresetVisuals.run();
        });

        btnLunas.addClickListener(e -> {
            manualAtb[0] = false;
            long pVal = Math.round(nz(pokokField));
            long bVal = Math.round(nz(bungaField));
            boolean alreadyLunas = pVal == loan.sisaPokok().rupiah() && bVal == normalBunga.rupiah() && loan.sisaPokok().isPositive();
            if (alreadyLunas) {
                pokokField.setValue(0.0);
                bungaField.setValue(0.0);
            } else {
                pokokField.setValue((double) loan.sisaPokok().rupiah());
                bungaField.setValue((double) normalBunga.rupiah());
            }
            syncSuggestedAtb.run();
            syncPresetVisuals.run();
        });

        btnClear.addClickListener(e -> {
            manualAtb[0] = false;
            pokokField.setValue(0.0);
            bungaField.setValue(0.0);
            syncSuggestedAtb.run();
            syncPresetVisuals.run();
        });

        syncPresetVisuals.run();

        HorizontalLayout presets = new HorizontalLayout(btnNormal, btnBunga, btnLunas, btnClear);
        presets.setWidthFull();
        presets.getStyle().set("flex-wrap", "wrap").set("gap", "0.35rem").set("margin", "0.5rem 0 0.35rem 0");
        presets.setSpacing(false);

        HorizontalLayout payRow = new HorizontalLayout(pokokField, bungaField, atbField);
        payRow.setWidthFull();
        payRow.setSpacing(true);
        payRow.setFlexGrow(1, pokokField, bungaField, atbField);

        loanInputs.put(loan.loanId(), new LoanInputRow(loan, pokokField, bungaField, atbField));
        box.add(hdr, presets, payRow);
        return box;
    }

    private void refreshReceipt() {
        if (currentCtx == null || receiptCard == null || rapelStrip == null) return;
        List<Integer> months = rapelStrip.getSelectedMonths();
        Money wajibPer = Money.of(Math.round(nz(wajibRateField)));
        Money daukPer = Money.of(Math.round(nz(daukRateField)));
        Money totalWajib = wajibPer.multiply(months.size());
        Money totalDauk = daukPer.multiply(months.size());

        List<ReceiptLoanLine> loanLines = new ArrayList<>();
        Money totalLoan = Money.ZERO;
        for (LoanInputRow lr : loanInputs.values()) {
            Money p = Money.of(Math.round(nz(lr.pokokField())));
            Money b = Money.of(Math.round(nz(lr.bungaField())));
            if (p.isPositive() || b.isPositive()) {
                loanLines.add(new ReceiptLoanLine(lr.loan().noPk(), p, b));
                totalLoan = totalLoan.plus(p).plus(b);
            }
        }
        Money grand = totalWajib.plus(totalDauk).plus(totalLoan);

        if (duesSummarySpan != null) {
            duesSummarySpan.setText(months.size() + " bulan dipilih (" + totalWajib.plus(totalDauk).formatRupiah() + ")");
            duesSummarySpan.setClassName(months.isEmpty() ? "kop-badge-warn" : "kop-badge-ok");
        }
        if (loanSummarySpan != null) {
            if (totalLoan.isPositive()) {
                loanSummarySpan.setText(loanLines.size() + " pinjaman dipilih (" + totalLoan.formatRupiah() + ")");
                loanSummarySpan.setClassName("kop-badge-ok");
            } else {
                loanSummarySpan.setText("Belum ada angsuran");
                loanSummarySpan.setClassName("kop-badge-muted");
            }
        }
        if (savePrintBtn != null && saveBtn != null) {
            boolean ready = grand.isPositive();
            savePrintBtn.setEnabled(ready);
            saveBtn.setEnabled(ready);
            if (ready) {
                savePrintBtn.setText("Simpan & Cetak Struk (" + grand.formatRupiah() + ")");
                saveBtn.setText("Simpan Tanpa Cetak (" + grand.formatRupiah() + ")");
                if (saveHintSpan != null) saveHintSpan.setVisible(false);
            } else {
                savePrintBtn.setText("Simpan & Cetak Struk");
                saveBtn.setText("Simpan Pembayaran (Tanpa Cetak)");
                if (saveHintSpan != null) saveHintSpan.setVisible(true);
            }
        }

        Member m = currentCtx.member();
        receiptCard.updateReceipt(
                null,
                "#" + m.noAnggota().formatted() + " " + m.nama(),
                payDatePicker == null ? LocalDate.now() : payDatePicker.getValue(),
                methodCombo == null ? "Kas Tunai" : methodCombo.getValue(),
                months,
                totalWajib,
                totalDauk,
                Money.ZERO,
                loanLines,
                grand
        );
    }

    private void submitPayment(boolean printAfter) {
        if (currentCtx == null) return;
        if (savePrintBtn != null) savePrintBtn.setEnabled(false);
        if (saveBtn != null) saveBtn.setEnabled(false);
        try {
            List<LoanPaymentInput> lps = new ArrayList<>();
            Map<Long, ActiveLoanItem> prePaymentLoans = new LinkedHashMap<>();
            for (LoanInputRow lr : loanInputs.values()) {
                Money p = Money.of(Math.round(nz(lr.pokokField())));
                Money b = Money.of(Math.round(nz(lr.bungaField())));
                lps.add(new LoanPaymentInput(
                        lr.loan().loanId(),
                        p,
                        b,
                        Money.of(Math.round(nz(lr.atbField())))
                ));
                if (p.isPositive() || b.isPositive()) {
                    prePaymentLoans.put(lr.loan().loanId(), lr.loan());
                }
            }
            for (ActiveLoanItem active : currentCtx.activeLoans()) {
                prePaymentLoans.putIfAbsent(active.loanId(), active);
            }
            Member memberSnapshot = currentCtx.member();
            List<ActiveLoanItem> activeLoansSnapshot = new ArrayList<>(prePaymentLoans.values());
            String cashCode = "Bank BRI".equals(methodCombo.getValue())
                    ? AccountCode.BANK_BRI.code()
                    : AccountCode.KAS_TUNAI.code();

            LoketReceiptSummary res = loketService.collectPayment(new CollectPaymentCmd(
                    memberSnapshot.id(),
                    FISCAL_YEAR,
                    payDatePicker.getValue(),
                    cashCode,
                    rapelStrip.getSelectedMonths(),
                    Money.of(Math.round(nz(wajibRateField))),
                    Money.of(Math.round(nz(daukRateField))),
                    Money.ZERO,
                    lps
            ), currentActor());

            Notification.show("BKM " + res.voucherNo() + " tersimpan! Total: " + res.grandTotal().formatRupiah(),
                    5000, Notification.Position.TOP_END)
                    .addThemeVariants(NotificationVariant.LUMO_SUCCESS);

            loadMember(memberSnapshot.id());
            if (onDataChanged != null) {
                onDataChanged.run();
            }
            if (printAfter) {
                ThermalReceiptData receiptData = thermalPrinterService.fromLoketReceipt(
                        res, memberSnapshot, activeLoansSnapshot
                );
                List<ThermalDisbursementReceiptData> kkList = activeLoansSnapshot.stream()
                        .map(loan -> thermalPrinterService.fromActiveLoanKk(loan, memberSnapshot, res.payDate()))
                        .toList();
                new ThermalReceiptDialog(receiptData, kkList, DefaultSlipTab.KM, thermalPrinterService, pdfWriter).open();
            }
        } catch (DomainException ex) {
            refreshReceipt();
            Notification.show(ex.getMessage(), 6000, Notification.Position.TOP_CENTER)
                    .addThemeVariants(NotificationVariant.LUMO_ERROR);
        }
    }

    private void renderHistory(LoketMemberContext ctx) {
        historyArea.removeAll();
        Div card = new Div();
        card.addClassName("kop-card");
        card.addClassName("no-print");
        card.setWidthFull();

        H3 title = new H3("Riwayat Pembayaran Loket — " + ctx.member().nama());
        title.getStyle().set("margin", "0 0 0.6rem 0").set("font-size", "0.98rem");

        Grid<LoketReceiptSummary> grid = new Grid<>();
        grid.setWidthFull();
        grid.addThemeVariants(GridVariant.LUMO_COMPACT, GridVariant.LUMO_ROW_STRIPES, GridVariant.LUMO_NO_BORDER);
        grid.setHeight("240px");
        grid.addColumn(LoketReceiptSummary::voucherNo).setHeader("No. Bukti").setWidth("170px").setFlexGrow(0);
        grid.addColumn(r -> r.payDate().toString()).setHeader("Tanggal").setWidth("105px").setFlexGrow(0);
        grid.addColumn(LoketReceiptSummary::formattedMonths).setHeader("Bulan Iuran").setWidth("140px").setFlexGrow(0);
        grid.addColumn(r -> r.totalWajib().plus(r.totalDauk()).formatPlain()).setHeader("Wajib+DAUK")
                .setTextAlign(ColumnTextAlign.END).setPartNameGenerator(r -> "tabular-nums").setWidth("115px").setFlexGrow(0);
        grid.addColumn(r -> r.totalPokokPinjaman().plus(r.totalBungaPinjaman()).formatPlain()).setHeader("Angsuran")
                .setTextAlign(ColumnTextAlign.END).setPartNameGenerator(r -> "tabular-nums").setWidth("115px").setFlexGrow(0);
        grid.addColumn(r -> r.grandTotal().formatRupiah()).setHeader("Total")
                .setTextAlign(ColumnTextAlign.END).setPartNameGenerator(r -> "tabular-nums").setWidth("140px").setFlexGrow(0);
        grid.addComponentColumn(r -> {
            Span b = new Span("POSTED".equals(r.status()) ? "Aktif" : "Dibatalkan");
            b.addClassName("POSTED".equals(r.status()) ? "kop-badge-ok" : "kop-badge-warn");
            return b;
        }).setHeader("Status").setWidth("105px").setFlexGrow(0);
        grid.addComponentColumn(r -> {
            Button printBtn = new Button("Struk", VaadinIcon.PRINT.create(), e -> {
                Map<Long, ActiveLoanItem> mergedLoans = new LinkedHashMap<>();
                for (ActiveLoanItem paidLoan : loketService.findLoansByJournalId(r.journalId())) {
                    mergedLoans.put(paidLoan.loanId(), paidLoan);
                }
                for (ActiveLoanItem active : ctx.activeLoans()) {
                    mergedLoans.putIfAbsent(active.loanId(), active);
                }
                List<ActiveLoanItem> loansForReceipt = new ArrayList<>(mergedLoans.values());
                ThermalReceiptData rd = thermalPrinterService.fromLoketReceipt(r, ctx.member(), loansForReceipt);
                List<ThermalDisbursementReceiptData> kkList = loansForReceipt.stream()
                        .map(loan -> thermalPrinterService.fromActiveLoanKk(loan, ctx.member(), r.payDate()))
                        .toList();
                new ThermalReceiptDialog(rd, kkList, DefaultSlipTab.KM, thermalPrinterService, pdfWriter).open();
            });
            printBtn.addThemeVariants(ButtonVariant.LUMO_SMALL, ButtonVariant.LUMO_TERTIARY);
            printBtn.setEnabled("POSTED".equals(r.status()));

            Button voidBtn = new Button("Batalkan", e -> openVoidDialog(r));
            voidBtn.addThemeVariants(ButtonVariant.LUMO_SMALL, ButtonVariant.LUMO_ERROR, ButtonVariant.LUMO_TERTIARY);
            voidBtn.setEnabled("POSTED".equals(r.status()));

            HorizontalLayout acts = new HorizontalLayout(printBtn, voidBtn);
            acts.setSpacing(false);
            acts.getStyle().set("gap", "0.2rem");
            return acts;
        }).setHeader("Aksi").setWidth("175px").setFlexGrow(0);

        grid.setItems(ctx.recentReceipts());
        card.add(title, grid);
        historyArea.add(card);
    }

    private void openVoidDialog(LoketReceiptSummary receipt) {
        Dialog dialog = new Dialog();
        dialog.setHeaderTitle("Batalkan Transaksi (Jurnal Balik)");
        dialog.setWidth("420px");

        Paragraph p = new Paragraph("Membatalkan " + receipt.voucherNo() + " sebesar " + receipt.grandTotal().formatRupiah()
                + " akan membuat Jurnal Balik, mengembalikan tanda bulan iuran (" + receipt.formattedMonths()
                + "), dan memulihkan sisa pokok pinjaman.");
        p.getStyle().set("font-size", "0.85rem");

        TextField reason = new TextField("Alasan Pembatalan");
        reason.setPlaceholder("Mis. Salah pilih bulan atau nominal");
        reason.setWidthFull();

        dialog.add(new VerticalLayout(p, reason));

        Button cancelBtn = new Button("Tutup", e -> dialog.close());
        Button confirmBtn = new Button("Ya, Batalkan BKM", e -> {
            try {
                loketService.voidReceipt(receipt.journalId(), reason.getValue(), currentActor());
                dialog.close();
                Notification.show("BKM " + receipt.voucherNo() + " berhasil dibatalkan.", 4500, Notification.Position.TOP_END)
                        .addThemeVariants(NotificationVariant.LUMO_SUCCESS);
                loadMember(currentCtx.member().id());
                if (onDataChanged != null) {
                    onDataChanged.run();
                }
            } catch (DomainException ex) {
                Notification.show(ex.getMessage(), 5000, Notification.Position.TOP_CENTER)
                        .addThemeVariants(NotificationVariant.LUMO_ERROR);
            }
        });
        confirmBtn.addThemeVariants(ButtonVariant.LUMO_PRIMARY, ButtonVariant.LUMO_ERROR);
        dialog.getFooter().add(cancelBtn, confirmBtn);
        dialog.open();
    }

    private Div statLine(String label, String val, String color) {
        Div d = new Div();
        Span l = new Span(label);
        l.getStyle().set("color", "var(--kop-muted)");
        Span v = new Span(val);
        v.getStyle().set("font-weight", "700").set("color", color);
        d.add(l, v);
        return d;
    }

    private NumberField rupiahField(String label, long initial) {
        NumberField f = new NumberField(label);
        f.setValue((double) initial);
        f.setMin(0);
        f.setStep(1000);
        return f;
    }

    private double nz(NumberField f) {
        return f == null || f.getValue() == null ? 0.0 : f.getValue();
    }

    private String currentActor() {
        return authContext.getAuthenticatedUser(UserDetails.class)
                .map(UserDetails::getUsername).orElse("system");
    }

    private record LoanInputRow(ActiveLoanItem loan, NumberField pokokField, NumberField bungaField, NumberField atbField) {}
}
