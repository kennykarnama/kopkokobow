package id.kopds.kopkokobow.ui.kas;

import com.vaadin.flow.component.Component;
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
import com.vaadin.flow.component.html.H3;
import com.vaadin.flow.component.html.Hr;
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
import com.vaadin.flow.component.textfield.NumberField;
import com.vaadin.flow.component.textfield.TextArea;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.data.value.ValueChangeMode;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import com.vaadin.flow.spring.security.AuthenticationContext;
import id.kopds.kopkokobow.accounting.application.TransactionAttachmentService;
import id.kopds.kopkokobow.accounting.domain.AccountCode;
import id.kopds.kopkokobow.funding.application.KomparadorService;
import id.kopds.kopkokobow.funding.application.KomparadorService.CreateLenderCmd;
import id.kopds.kopkokobow.funding.application.KomparadorService.PayChecklistCmd;
import id.kopds.kopkokobow.funding.application.KomparadorService.PayChecklistResult;
import id.kopds.kopkokobow.funding.application.KomparadorService.ReceiveCapitalCmd;
import id.kopds.kopkokobow.funding.application.KomparadorService.ReceiveCapitalResult;
import id.kopds.kopkokobow.funding.application.KomparadorService.TranchePayInput;
import id.kopds.kopkokobow.funding.application.KomparadorService.UpdateTrancheCmd;
import id.kopds.kopkokobow.funding.domain.KomparadorLender;
import id.kopds.kopkokobow.funding.domain.KomparadorPaymentItem;
import id.kopds.kopkokobow.funding.domain.KomparadorSummary;
import id.kopds.kopkokobow.funding.domain.KomparadorTranche;
import id.kopds.kopkokobow.funding.domain.LenderType;
import id.kopds.kopkokobow.funding.domain.TrancheScheduleRow;
import id.kopds.kopkokobow.funding.domain.TrancheStatus;
import id.kopds.kopkokobow.reporting.infrastructure.PdfReportWriter;
import id.kopds.kopkokobow.settings.application.PolicySettingsService;
import id.kopds.kopkokobow.settings.domain.AppUser;
import id.kopds.kopkokobow.settings.domain.UserRepository;
import id.kopds.kopkokobow.settings.domain.UserRole;
import id.kopds.kopkokobow.shared.domain.DomainException;
import id.kopds.kopkokobow.shared.domain.Money;
import id.kopds.kopkokobow.shared.domain.PageResult;
import id.kopds.kopkokobow.treasury.application.TreasuryService;
import id.kopds.kopkokobow.treasury.application.TreasuryService.AccountOption;
import id.kopds.kopkokobow.treasury.application.TreasuryService.SubmitExpenseCmd;
import id.kopds.kopkokobow.treasury.application.TreasuryService.TransferCmd;
import id.kopds.kopkokobow.treasury.domain.BankTransferItem;
import id.kopds.kopkokobow.treasury.domain.ExpenseRequest;
import id.kopds.kopkokobow.treasury.domain.ExpenseRequestStatus;
import id.kopds.kopkokobow.treasury.domain.FundBalanceItem;
import id.kopds.kopkokobow.treasury.domain.TransferDirection;
import id.kopds.kopkokobow.treasury.domain.TreasuryAccountCategory;
import id.kopds.kopkokobow.treasury.domain.TreasuryBalances;
import id.kopds.kopkokobow.ui.components.AttachmentViewerDialog;
import id.kopds.kopkokobow.ui.components.KomparadorAgreementDialog;
import id.kopds.kopkokobow.ui.components.PaginationBar;
import id.kopds.kopkokobow.ui.components.ProofUploadStrip;
import id.kopds.kopkokobow.ui.layout.MainLayout;
import jakarta.annotation.security.PermitAll;
import org.springframework.security.core.userdetails.UserDetails;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

@Route(value = "kas", layout = MainLayout.class)
@PageTitle("Kas & Komparador | Koperasi DHS")
@PermitAll
public class KasKomparadorView extends VerticalLayout {

    private static final int FISCAL_YEAR = 2026;
    private static final DateTimeFormatter MONTH_YEAR_FMT =
            DateTimeFormatter.ofPattern("MMM yyyy", Locale.forLanguageTag("id-ID"));

    private final transient KomparadorService komparadorService;
    private final transient TreasuryService treasuryService;
    private final transient PolicySettingsService policyService;
    private final transient UserRepository userRepository;
    private final transient AuthenticationContext authContext;
    private final transient PdfReportWriter pdfWriter;
    private final transient TransactionAttachmentService attachmentService;

    // Tab labels (updated with live pending count)
    private final Span danaTabLabel = new Span("Pengeluaran & 7 Pos Dana");

    // Komparador KPI Elements
    private final Div kpiActiveVal = new Div("0");
    private final Div kpiActiveSub = new Div("0 pemberi modal");
    private final Div kpiSisaVal = new Div("Rp 0");
    private final Div kpiPokokBlnVal = new Div("Rp 0");
    private final Div kpiBungaBlnVal = new Div("Rp 0");

    // Komparador Filters & Checklist state
    private final TextField searchField = new TextField();
    private final ComboBox<String> statusFilter = new ComboBox<>();
    private final DatePicker payDatePicker = new DatePicker("Tanggal Bayar");
    private final ComboBox<String> cashMethodCombo = new ComboBox<>("Sumber Dana");
    private final Span batchSummaryBadge = new Span("0 tranche dipilih • Rp 0");
    private final Button payBatchBtn = new Button("Bayar Tranche Terpilih", VaadinIcon.CHECK_CIRCLE.create());

    private final Grid<KomparadorTranche> trancheGrid = new Grid<>();
    private final Grid<KomparadorPaymentItem> paymentGrid = new Grid<>();
    private final PaginationBar paymentPager;

    private List<KomparadorTranche> currentTranches = List.of();
    private final Map<Long, TrancheDraft> drafts = new LinkedHashMap<>();
    private Runnable onDataChanged;
    private Consumer<LocalDate> onInputDateChanged;

    // Treasury Tab 2: Mutasi Bank BRI
    private final Div kpiKasVal = new Div("Rp 0");
    private final Div kpiBriVal = new Div("Rp 0");
    private final Div kpiLiqVal = new Div("Rp 0");
    private final Grid<BankTransferItem> transferGrid = new Grid<>();
    private final PaginationBar transferPager;
    private Map<Long, Integer> transferAttCounts = Map.of();

    // Treasury Tab 3: Pengeluaran & 7 Pos Dana
    private final Div shuFundsStrip = new Div();
    private final Grid<ExpenseRequest> pendingExpenseGrid = new Grid<>();
    private final Div pendingExpenseCard = new Div();
    private final ComboBox<String> expenseStatusFilter = new ComboBox<>();
    private final Grid<ExpenseRequest> expenseGrid = new Grid<>();
    private final PaginationBar expensePager;
    private Map<Long, Integer> expenseAttCounts = Map.of();
    private Map<Long, Integer> pendingAttCounts = Map.of();

    public KasKomparadorView(
            KomparadorService komparadorService,
            TreasuryService treasuryService,
            PolicySettingsService policyService,
            UserRepository userRepository,
            AuthenticationContext authContext,
            PdfReportWriter pdfWriter,
            TransactionAttachmentService attachmentService
    ) {
        this.komparadorService = komparadorService;
        this.treasuryService = treasuryService;
        this.policyService = policyService;
        this.userRepository = userRepository;
        this.authContext = authContext;
        this.pdfWriter = pdfWriter;
        this.attachmentService = attachmentService;

        addClassName("kop-page");
        setSpacing(true);
        setPadding(false);

        this.paymentPager = new PaginationBar((page, size) -> loadPayments(page, size));
        this.transferPager = new PaginationBar((page, size) -> loadTransfers(page, size));
        this.expensePager = new PaginationBar((page, size) -> loadExpenses(page, size));

        Tab tabKomparador = new Tab(VaadinIcon.HANDSHAKE.create(), new Span("Modal Komparador"));
        Tab tabMutasi = new Tab(VaadinIcon.EXCHANGE.create(), new Span("Mutasi Bank BRI"));
        Tab tabDana = new Tab(VaadinIcon.MONEY_WITHDRAW.create(), danaTabLabel);

        Tabs tabs = new Tabs(tabKomparador, tabMutasi, tabDana);
        tabs.setWidthFull();

        Div panelKomparador = buildKomparadorPanel();
        Div panelMutasi = buildMutasiPanel();
        Div panelDana = buildDanaPanel();
        panelMutasi.setVisible(false);
        panelDana.setVisible(false);

        tabs.addSelectedChangeListener(e -> {
            Tab sel = e.getSelectedTab();
            panelKomparador.setVisible(sel == tabKomparador);
            panelMutasi.setVisible(sel == tabMutasi);
            panelDana.setVisible(sel == tabDana);
            if (sel == tabMutasi) refreshTreasury();
            if (sel == tabDana) refreshTreasury();
        });

        add(tabs, panelKomparador, panelMutasi, panelDana);

        refreshAll();
        refreshTreasury();
    }

    public void enableEmbeddedMode(Runnable onDataChanged) {
        this.onDataChanged = onDataChanged;
        removeClassName("kop-page");
    }

    public void setOnInputDateChanged(Consumer<LocalDate> onInputDateChanged) {
        this.onInputDateChanged = onInputDateChanged;
    }

    private void notifyInputDate(LocalDate d) {
        if (onInputDateChanged != null && d != null) {
            onInputDateChanged.accept(d);
        }
    }

    public void refreshData() {
        refreshAll();
        refreshTreasury();
    }

    private Div buildKomparadorPanel() {
        Div wrap = new Div();
        wrap.setWidthFull();

        // 1. KPI Grid
        Div kpiGrid = new Div();
        kpiGrid.addClassName("kop-kpi-grid");
        kpiGrid.getStyle().set("margin-bottom", "1rem");
        kpiGrid.add(
                kpiCard("Tranche Aktif", kpiActiveVal, kpiActiveSub),
                kpiCard("Sisa Pokok Tercatat", kpiSisaVal, new Div("Khusus tranche bersaldo awal")),
                kpiCard("Jadwal Pokok / Bln", kpiPokokBlnVal, new Div("Akun 2102 Hutang Pihak ke-3")),
                kpiCard("Jadwal Bunga / Bln", kpiBungaBlnVal, new Div("Akun 5101 Bunga Non-Anggota"))
        );

        // 2. Toolbar Card
        Div toolbarCard = new Div();
        toolbarCard.addClassName("kop-card");
        toolbarCard.setWidthFull();
        toolbarCard.getStyle().set("padding", "0.9rem 1.15rem").set("margin-bottom", "1rem");

        searchField.setPlaceholder("Cari pemberi modal / kode tranche...");
        searchField.setPrefixComponent(VaadinIcon.SEARCH.create());
        searchField.setClearButtonVisible(true);
        searchField.setWidth("280px");
        searchField.setValueChangeMode(ValueChangeMode.EAGER);
        searchField.setValueChangeTimeout(200);
        searchField.addValueChangeListener(e -> loadTranches());

        statusFilter.setItems("Aktif", "Lunas", "Semua");
        statusFilter.setValue("Aktif");
        statusFilter.setWidth("130px");
        statusFilter.addValueChangeListener(e -> loadTranches());

        Button addLenderBtn = new Button("+ Pemberi Modal", VaadinIcon.USER_CARD.create(), e -> openCreateLenderDialog());
        addLenderBtn.getStyle().set("margin", "0");

        Button receiveBtn = new Button("+ Terima Modal Baru", VaadinIcon.PLUS_CIRCLE.create(), e -> openReceiveCapitalDialog());
        receiveBtn.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        receiveBtn.getStyle().set("margin", "0");

        Div spacer = new Div();
        HorizontalLayout tbRow = new HorizontalLayout(searchField, statusFilter, spacer, addLenderBtn, receiveBtn);
        tbRow.setWidthFull();
        tbRow.setSpacing(true);
        tbRow.setAlignItems(Alignment.CENTER);
        tbRow.expand(spacer);
        tbRow.getStyle().set("flex-wrap", "wrap").set("row-gap", "0.5rem");
        toolbarCard.add(tbRow);

        // 3. Batch Checklist Payment Card
        Div checklistCard = new Div();
        checklistCard.addClassName("kop-card");
        checklistCard.setWidthFull();
        checklistCard.getStyle().set("margin-bottom", "1rem");

        H3 chkTitle = new H3("Checklist Pembayaran Bulanan Komparador");
        chkTitle.getStyle().set("margin", "0 0 0.55rem 0").set("font-size", "0.98rem");

        payDatePicker.setValue(LocalDate.now());
        payDatePicker.setWidth("160px");
        payDatePicker.addValueChangeListener(e -> notifyInputDate(e.getValue()));

        cashMethodCombo.setItems("Kas Tunai", "Bank BRI");
        cashMethodCombo.setValue("Kas Tunai");
        cashMethodCombo.setWidth("145px");

        Button selectAllBtn = new Button("Pilih Semua Aktif", e -> {
            for (KomparadorTranche t : currentTranches) {
                if (t.status() == TrancheStatus.AKTIF) {
                    TrancheDraft d = getOrCreateDraft(t);
                    d.selected = true;
                }
            }
            trancheGrid.getDataProvider().refreshAll();
            updateBatchSummary();
        });
        selectAllBtn.addThemeVariants(ButtonVariant.LUMO_SMALL);
        selectAllBtn.getStyle().set("margin", "0");

        Button clearSelBtn = new Button("Kosongkan", e -> {
            for (TrancheDraft d : drafts.values()) {
                d.selected = false;
            }
            trancheGrid.getDataProvider().refreshAll();
            updateBatchSummary();
        });
        clearSelBtn.addThemeVariants(ButtonVariant.LUMO_SMALL, ButtonVariant.LUMO_TERTIARY);
        clearSelBtn.getStyle().set("margin", "0");

        batchSummaryBadge.addClassName("kop-badge-warn");

        payBatchBtn.addThemeVariants(ButtonVariant.LUMO_SUCCESS, ButtonVariant.LUMO_PRIMARY);
        payBatchBtn.getStyle().set("margin", "0");
        payBatchBtn.setEnabled(false);
        payBatchBtn.addClickListener(e -> submitBatchPayment());

        HorizontalLayout ctrlRow = new HorizontalLayout(
                payDatePicker, cashMethodCombo, selectAllBtn, clearSelBtn
        );
        ctrlRow.setWidthFull();
        ctrlRow.setSpacing(true);
        ctrlRow.setAlignItems(Alignment.END);
        ctrlRow.getStyle().set("flex-wrap", "wrap").set("row-gap", "0.5rem");

        HorizontalLayout payBar = new HorizontalLayout(batchSummaryBadge, payBatchBtn);
        payBar.setWidthFull();
        payBar.setAlignItems(Alignment.CENTER);
        payBar.expand(batchSummaryBadge);
        payBar.getStyle().set("margin", "0.7rem 0 0.65rem 0").set("flex-wrap", "wrap").set("gap", "0.5rem");

        configureTrancheGrid();
        checklistCard.add(chkTitle, ctrlRow, payBar, trancheGrid);

        // 4. Payment History Card
        Div histCard = new Div();
        histCard.addClassName("kop-card");
        histCard.setWidthFull();
        H3 histTitle = new H3("Riwayat Pembayaran Komparador");
        histTitle.getStyle().set("margin", "0 0 0.65rem 0").set("font-size", "0.98rem");
        configurePaymentGrid();
        histCard.add(histTitle, paymentGrid, paymentPager);

        wrap.add(kpiGrid, toolbarCard, checklistCard, histCard);
        return wrap;
    }

    private void configureTrancheGrid() {
        trancheGrid.setWidthFull();
        trancheGrid.addThemeVariants(GridVariant.LUMO_COMPACT, GridVariant.LUMO_ROW_STRIPES, GridVariant.LUMO_NO_BORDER);
        trancheGrid.setHeight("410px");

        trancheGrid.addComponentColumn(t -> {
            TrancheDraft d = getOrCreateDraft(t);
            Checkbox cb = new Checkbox();
            cb.setValue(d.selected);
            cb.setEnabled(t.status() == TrancheStatus.AKTIF);
            cb.addValueChangeListener(e -> {
                if (e.isFromClient()) {
                    d.selected = Boolean.TRUE.equals(e.getValue());
                    trancheGrid.getDataProvider().refreshItem(t);
                    updateBatchSummary();
                }
            });
            return cb;
        }).setHeader("Pilih").setWidth("54px").setFlexGrow(0).setTextAlign(ColumnTextAlign.CENTER);

        trancheGrid.addComponentColumn(t -> {
            Div cell = new Div();
            Div name = new Div(t.lenderNama());
            name.getStyle().set("font-weight", "600").set("font-size", "0.84rem").set("line-height", "1.2");
            Div code = new Div(t.kodeTranche());
            code.getStyle().set("font-size", "0.7rem").set("color", "var(--kop-muted)").set("line-height", "1.2");
            cell.add(name, code);
            return cell;
        }).setHeader("Pemberi Modal / Kode").setFlexGrow(1).setWidth("190px");

        trancheGrid.addColumn(t -> {
            TrancheDraft d = getOrCreateDraft(t);
            String prog = t.formattedProgress();
            if (d.selected && t.status() == TrancheStatus.AKTIF) {
                int eff = t.effectiveTenor();
                String next = eff > 0 ? t.nextInstallmentNumber() + " / " + eff + "X" : t.nextInstallmentNumber() + "X";
                return prog + " → " + next;
            }
            return prog;
        }).setHeader("Angs. / Tenor").setWidth("105px").setFlexGrow(0);

        trancheGrid.addColumn(this::formatFinishSummary)
                .setHeader("Estimasi Lunas").setWidth("125px").setFlexGrow(0);

        trancheGrid.addColumn(t -> t.hasTrackedPrincipal()
                        ? t.sisaPokok().formatRupiah() : "— (historis)")
                .setHeader("Sisa Pokok").setTextAlign(ColumnTextAlign.END)
                .setPartNameGenerator(t -> "tabular-nums").setWidth("118px").setFlexGrow(0);

        trancheGrid.addComponentColumn(t -> {
            TrancheDraft d = getOrCreateDraft(t);
            NumberField nf = new NumberField();
            nf.setValue((double) d.pokok);
            nf.setMin(0);
            nf.setStep(100_000);
            nf.setWidthFull();
            nf.setEnabled(t.status() == TrancheStatus.AKTIF);
            nf.setValueChangeMode(ValueChangeMode.EAGER);
            nf.setValueChangeTimeout(200);
            nf.addValueChangeListener(e -> {
                if (e.isFromClient()) {
                    d.pokok = e.getValue() == null ? 0L : Math.max(0L, Math.round(e.getValue()));
                    updateBatchSummary();
                }
            });
            return nf;
        }).setHeader("Bayar Pokok (Rp)").setWidth("128px").setFlexGrow(0);

        trancheGrid.addComponentColumn(t -> {
            TrancheDraft d = getOrCreateDraft(t);
            NumberField nf = new NumberField();
            nf.setValue((double) d.bunga);
            nf.setMin(0);
            nf.setStep(50_000);
            nf.setWidthFull();
            nf.setEnabled(t.status() == TrancheStatus.AKTIF);
            nf.setValueChangeMode(ValueChangeMode.EAGER);
            nf.setValueChangeTimeout(200);
            nf.addValueChangeListener(e -> {
                if (e.isFromClient()) {
                    d.bunga = e.getValue() == null ? 0L : Math.max(0L, Math.round(e.getValue()));
                    updateBatchSummary();
                }
            });
            return nf;
        }).setHeader("Bayar Bunga (Rp)").setWidth("128px").setFlexGrow(0);

        trancheGrid.addComponentColumn(t -> {
            TrancheDraft d = getOrCreateDraft(t);
            Checkbox cb = new Checkbox();
            cb.setValue(d.markLunas);
            cb.setEnabled(t.status() == TrancheStatus.AKTIF);
            cb.addValueChangeListener(e -> {
                if (e.isFromClient()) {
                    d.markLunas = Boolean.TRUE.equals(e.getValue());
                }
            });
            return cb;
        }).setHeader("Lunas?").setWidth("60px").setFlexGrow(0).setTextAlign(ColumnTextAlign.CENTER);

        trancheGrid.addComponentColumn(t -> {
            Span badge = new Span(t.status().label());
            badge.addClassName(t.status() == TrancheStatus.AKTIF ? "kop-badge-ok" : "kop-badge-warn");
            return badge;
        }).setHeader("Status").setWidth("74px").setFlexGrow(0);

        trancheGrid.addComponentColumn(t -> {
            Button detailBtn = new Button("Detail", VaadinIcon.CALENDAR_O.create(), e -> openTrancheDetailDialog(t));
            detailBtn.addThemeVariants(ButtonVariant.LUMO_SMALL, ButtonVariant.LUMO_PRIMARY);
            detailBtn.getStyle().set("margin", "0");

            Button suratBtn = new Button("Surat", VaadinIcon.FILE_TEXT_O.create(), e -> openAgreementDialog(t));
            suratBtn.addThemeVariants(ButtonVariant.LUMO_SMALL);
            suratBtn.getStyle().set("margin", "0");

            Button editBtn = new Button("Ubah", e -> openEditTrancheDialog(t));
            editBtn.addThemeVariants(ButtonVariant.LUMO_SMALL);
            editBtn.getStyle().set("margin", "0");

            HorizontalLayout box = new HorizontalLayout(detailBtn, suratBtn, editBtn);
            box.setSpacing(false);
            box.getStyle().set("gap", "0.3rem");
            return box;
        }).setHeader("Aksi").setWidth("225px").setFlexGrow(0).setFrozenToEnd(true);

        trancheGrid.addItemDoubleClickListener(e -> {
            if (e.getItem() != null) {
                openTrancheDetailDialog(e.getItem());
            }
        });
    }

    private void configurePaymentGrid() {
        paymentGrid.setWidthFull();
        paymentGrid.addThemeVariants(GridVariant.LUMO_COMPACT, GridVariant.LUMO_ROW_STRIPES, GridVariant.LUMO_NO_BORDER);
        paymentGrid.setHeight("260px");

        paymentGrid.addColumn(KomparadorPaymentItem::voucherNo).setHeader("No. Bukti").setWidth("160px").setFlexGrow(0);
        paymentGrid.addColumn(p -> p.payDate().toString()).setHeader("Tanggal").setWidth("105px").setFlexGrow(0);
        paymentGrid.addColumn(KomparadorPaymentItem::lenderNama).setHeader("Pemberi Modal").setFlexGrow(1).setAutoWidth(true);
        paymentGrid.addColumn(KomparadorPaymentItem::kodeTranche).setHeader("Kode Tranche").setWidth("165px").setFlexGrow(0);
        paymentGrid.addColumn(p -> p.angsuranKe() + "X").setHeader("Angs.").setWidth("65px").setFlexGrow(0);
        paymentGrid.addColumn(p -> p.bayarPokok().formatPlain()).setHeader("Pokok")
                .setTextAlign(ColumnTextAlign.END).setPartNameGenerator(p -> "tabular-nums").setWidth("115px").setFlexGrow(0);
        paymentGrid.addColumn(p -> p.bayarBunga().formatPlain()).setHeader("Bunga")
                .setTextAlign(ColumnTextAlign.END).setPartNameGenerator(p -> "tabular-nums").setWidth("115px").setFlexGrow(0);
        paymentGrid.addColumn(p -> p.total().formatRupiah()).setHeader("Total")
                .setTextAlign(ColumnTextAlign.END).setPartNameGenerator(p -> "tabular-nums").setWidth("135px").setFlexGrow(0);
        paymentGrid.addComponentColumn(p -> {
            Span b = new Span("POSTED".equals(p.status()) ? "Aktif" : "Dibatalkan");
            b.addClassName("POSTED".equals(p.status()) ? "kop-badge-ok" : "kop-badge-warn");
            return b;
        }).setHeader("Status").setWidth("100px").setFlexGrow(0);
        paymentGrid.addComponentColumn(p -> {
            Button voidBtn = new Button("Batalkan", e -> openVoidPaymentDialog(p));
            voidBtn.addThemeVariants(ButtonVariant.LUMO_SMALL, ButtonVariant.LUMO_ERROR, ButtonVariant.LUMO_TERTIARY);
            voidBtn.setEnabled("POSTED".equals(p.status()) && p.journalId() != null);
            voidBtn.getStyle().set("margin", "0");
            return voidBtn;
        }).setHeader("Aksi").setWidth("95px").setFlexGrow(0);
    }

    private void refreshAll() {
        KomparadorSummary s = komparadorService.getSummary();
        kpiActiveVal.setText(String.valueOf(s.activeTrancheCount()));
        kpiActiveSub.setText(s.totalLenderCount() + " pemberi modal terdaftar");
        kpiSisaVal.setText(s.totalTrackedSisaPokok().formatRupiah());
        kpiPokokBlnVal.setText(s.monthlyPrincipalSchedule().formatRupiah());
        kpiBungaBlnVal.setText(s.monthlyInterestSchedule().formatRupiah());

        loadTranches();
        loadPayments(1, paymentPager.getPageSize());
        if (onDataChanged != null) onDataChanged.run();
    }

    private void loadTranches() {
        TrancheStatus filter = switch (statusFilter.getValue() == null ? "Aktif" : statusFilter.getValue()) {
            case "Aktif" -> TrancheStatus.AKTIF;
            case "Lunas" -> TrancheStatus.LUNAS;
            default -> null;
        };
        currentTranches = komparadorService.listTranches(searchField.getValue(), filter);
        for (KomparadorTranche t : currentTranches) {
            drafts.computeIfAbsent(t.id(), id -> new TrancheDraft(
                    false,
                    t.cicilanPokokBulanan().rupiah(),
                    t.bungaBulanan().rupiah(),
                    false
            ));
        }
        trancheGrid.setItems(currentTranches);
        updateBatchSummary();
    }

    private void loadPayments(int page, int pageSize) {
        PageResult<KomparadorPaymentItem> res = komparadorService.listPaymentsPage(page, pageSize);
        paymentGrid.setItems(res.items());
        paymentPager.update(res);
    }

    private void updateBatchSummary() {
        int count = 0;
        long totalPokok = 0L;
        long totalBunga = 0L;
        for (KomparadorTranche t : currentTranches) {
            if (t.status() != TrancheStatus.AKTIF) continue;
            TrancheDraft d = drafts.get(t.id());
            if (d != null && d.selected) {
                count++;
                totalPokok += d.pokok;
                totalBunga += d.bunga;
            }
        }
        long grand = totalPokok + totalBunga;
        batchSummaryBadge.setText(count + " tranche dipilih • Pokok "
                + Money.of(totalPokok).formatRupiah() + " + Bunga "
                + Money.of(totalBunga).formatRupiah() + " = "
                + Money.of(grand).formatRupiah());
        batchSummaryBadge.setClassName(count > 0 && grand > 0 ? "kop-badge-ok" : "kop-badge-warn");
        payBatchBtn.setEnabled(count > 0 && grand > 0);
    }

    private void submitBatchPayment() {
        try {
            List<TranchePayInput> inputs = new ArrayList<>();
            for (KomparadorTranche t : currentTranches) {
                if (t.status() != TrancheStatus.AKTIF) continue;
                TrancheDraft d = drafts.get(t.id());
                if (d != null && d.selected) {
                    inputs.add(new TranchePayInput(
                            t.id(),
                            Money.of(d.pokok),
                            Money.of(d.bunga),
                            d.markLunas
                    ));
                }
            }
            String cashAcc = "Bank BRI".equals(cashMethodCombo.getValue())
                    ? AccountCode.BANK_BRI.code() : AccountCode.KAS_TUNAI.code();

            PayChecklistResult res = komparadorService.payMonthlyChecklist(new PayChecklistCmd(
                    payDatePicker.getValue(), cashAcc, inputs
            ), currentActor());

            Notification.show("Pembayaran " + res.voucherNo() + " (" + res.trancheCount()
                            + " tranche) tersimpan! Total: " + res.grandTotal().formatRupiah(),
                    5000, Notification.Position.TOP_END)
                    .addThemeVariants(NotificationVariant.LUMO_SUCCESS);

            drafts.clear();
            refreshAll();
        } catch (DomainException ex) {
            Notification.show(ex.getMessage(), 6000, Notification.Position.TOP_CENTER)
                    .addThemeVariants(NotificationVariant.LUMO_ERROR);
        }
    }

    // ==================== DIALOGS ====================

    private void openCreateLenderDialog() {
        Dialog d = new Dialog();
        d.setHeaderTitle("Tambah Pemberi Modal (Komparador)");
        d.setWidth("420px");

        TextField nameField = new TextField("Nama Pemberi Modal");
        nameField.setPlaceholder("Mis. Koperasi Bhinneka Warga");
        nameField.setWidthFull();

        ComboBox<LenderType> typeCombo = new ComboBox<>("Jenis");
        typeCombo.setItems(LenderType.values());
        typeCombo.setItemLabelGenerator(LenderType::label);
        typeCombo.setValue(LenderType.INDIVIDU);
        typeCombo.setWidthFull();

        TextArea noteField = new TextArea("Catatan (Opsional)");
        noteField.setWidthFull();

        VerticalLayout body = new VerticalLayout(nameField, typeCombo, noteField);
        body.setPadding(false);
        body.setSpacing(true);
        d.add(body);

        Button cancel = new Button("Batal", e -> d.close());
        Button save = new Button("Simpan", e -> {
            try {
                KomparadorLender lender = komparadorService.createLender(new CreateLenderCmd(
                        nameField.getValue(), typeCombo.getValue(), noteField.getValue()
                ));
                d.close();
                Notification.show("Pemberi modal '" + lender.nama() + "' ditambahkan.", 3500, Notification.Position.TOP_END)
                        .addThemeVariants(NotificationVariant.LUMO_SUCCESS);
                refreshAll();
            } catch (DomainException ex) {
                Notification.show(ex.getMessage(), 5000, Notification.Position.TOP_CENTER)
                        .addThemeVariants(NotificationVariant.LUMO_ERROR);
            }
        });
        save.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        d.getFooter().add(cancel, save);
        d.open();
    }

    private void openReceiveCapitalDialog() {
        Dialog d = new Dialog();
        d.setHeaderTitle("Terima Modal Komparador Baru");
        d.setWidth("520px");

        List<KomparadorLender> lenders = komparadorService.listLenders();
        ComboBox<KomparadorLender> existingCombo = new ComboBox<>("Pilih Pemberi Modal Terdaftar");
        existingCombo.setItems(lenders);
        existingCombo.setItemLabelGenerator(l -> l.nama() + " (" + l.jenis().label() + ")");
        existingCombo.setWidthFull();
        if (!lenders.isEmpty()) existingCombo.setValue(lenders.getFirst());

        Checkbox newLenderToggle = new Checkbox("Pemberi modal baru (belum terdaftar)");
        TextField newNameField = new TextField("Nama Pemberi Modal Baru");
        newNameField.setWidthFull();
        newNameField.setVisible(false);

        ComboBox<LenderType> newTypeCombo = new ComboBox<>("Jenis");
        newTypeCombo.setItems(LenderType.values());
        newTypeCombo.setItemLabelGenerator(LenderType::label);
        newTypeCombo.setValue(LenderType.INDIVIDU);
        newTypeCombo.setWidthFull();
        newTypeCombo.setVisible(false);

        TextField newAlamatField = new TextField("Alamat Pemodal (Opsional)");
        newAlamatField.setPlaceholder("Mis. Kelurahan Uma Sima");
        newAlamatField.setWidthFull();
        newAlamatField.setVisible(false);

        newLenderToggle.addValueChangeListener(e -> {
            boolean isNew = Boolean.TRUE.equals(e.getValue());
            existingCombo.setVisible(!isNew);
            newNameField.setVisible(isNew);
            newTypeCombo.setVisible(isNew);
            newAlamatField.setVisible(isNew);
        });

        NumberField pokokField = rupiahField("Pokok Modal Baru (Rp)", 20_000_000);
        IntegerField tenorField = new IntegerField("Tenor (Bulan)");
        tenorField.setValue(10);
        tenorField.setMin(0);
        tenorField.setMax(120);
        tenorField.setStepButtonsVisible(true);
        tenorField.setWidthFull();
        NumberField cicilanField = rupiahField("Jadwal Cicilan Pokok / Bln (Rp)", 2_000_000);
        NumberField bungaField = rupiahField("Jadwal Bunga / Bln (Rp)", 400_000);

        DatePicker tglPicker = new DatePicker("Tanggal Terima");
        tglPicker.setValue(LocalDate.now());
        tglPicker.setWidthFull();
        tglPicker.addValueChangeListener(e -> notifyInputDate(e.getValue()));

        ComboBox<String> cashCombo = new ComboBox<>("Diterima Via");
        cashCombo.setItems("Kas Tunai", "Bank BRI");
        cashCombo.setValue("Bank BRI");
        cashCombo.setWidthFull();

        TextField customKodeField = new TextField("Kode Tranche (opsional, otomatis jika kosong)");
        customKodeField.setWidthFull();

        Div preview = new Div();
        preview.addClassName("kop-summary-box");
        Runnable upd = () -> {
            Money amt = Money.of(Math.max(0, Math.round(nz(pokokField))));
            int tenor = tenorField.getValue() == null ? 0 : Math.max(0, tenorField.getValue());
            LocalDate tgl = tglPicker.getValue() == null ? LocalDate.now() : tglPicker.getValue();
            String acc = "Bank BRI".equals(cashCombo.getValue()) ? "1102 Bank BRI" : "1101 Kas Tunai";
            String estFinish = tenor > 0 ? tgl.plusMonths(tenor).format(MONTH_YEAR_FMT) + " (" + tenor + "X)" : "—";
            preview.removeAll();
            preview.add(
                    summaryRow("Dr " + acc, amt.formatRupiah()),
                    summaryRow("Cr 2102 Hutang Pihak Ketiga", amt.formatRupiah()),
                    summaryRow("Estimasi Lunas", estFinish)
            );
        };
        Runnable autoCicilan = () -> {
            int tenor = tenorField.getValue() == null ? 0 : Math.max(0, tenorField.getValue());
            long p = Math.max(0L, Math.round(nz(pokokField)));
            if (tenor > 0 && p > 0) {
                cicilanField.setValue((double) Math.round((double) p / tenor));
            }
            upd.run();
        };
        pokokField.addValueChangeListener(e -> autoCicilan.run());
        tenorField.addValueChangeListener(e -> autoCicilan.run());
        tglPicker.addValueChangeListener(e -> upd.run());
        cashCombo.addValueChangeListener(e -> upd.run());
        upd.run();

        VerticalLayout body = new VerticalLayout(
                existingCombo, newLenderToggle, newNameField, newTypeCombo, newAlamatField,
                equalRow(pokokField, tenorField),
                equalRow(cicilanField, bungaField),
                equalRow(tglPicker, cashCombo),
                customKodeField,
                preview
        );
        body.setPadding(false);
        body.setSpacing(true);
        d.add(body);

        Button cancel = new Button("Batal", e -> d.close());
        Button save = new Button("Simpan Penerimaan Modal", e -> {
            try {
                boolean isNew = Boolean.TRUE.equals(newLenderToggle.getValue());
                String cashAcc = "Bank BRI".equals(cashCombo.getValue())
                        ? AccountCode.BANK_BRI.code() : AccountCode.KAS_TUNAI.code();
                ReceiveCapitalResult res = komparadorService.receiveCapital(new ReceiveCapitalCmd(
                        isNew || existingCombo.getValue() == null ? null : existingCombo.getValue().id(),
                        isNew ? newNameField.getValue() : null,
                        isNew ? newTypeCombo.getValue() : null,
                        customKodeField.getValue(),
                        Money.of(Math.round(nz(pokokField))),
                        Money.of(Math.round(nz(cicilanField))),
                        Money.of(Math.round(nz(bungaField))),
                        tenorField.getValue() == null ? 0 : tenorField.getValue(),
                        tglPicker.getValue(),
                        cashAcc,
                        isNew ? newAlamatField.getValue() : null
                ), currentActor());

                d.close();
                Notification.show("Modal " + res.tranche().kodeTranche() + " (" + res.voucherNo() + ") tersimpan!",
                        4500, Notification.Position.TOP_END)
                        .addThemeVariants(NotificationVariant.LUMO_SUCCESS);
                drafts.clear();
                refreshAll();
                openAgreementDialog(res.tranche());
            } catch (DomainException ex) {
                Notification.show(ex.getMessage(), 6000, Notification.Position.TOP_CENTER)
                        .addThemeVariants(NotificationVariant.LUMO_ERROR);
            }
        });
        save.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        d.getFooter().add(cancel, save);
        d.open();
    }

    private void openTrancheDetailDialog(KomparadorTranche t) {
        Dialog d = new Dialog();
        d.setHeaderTitle("Detail Jadwal Tranche — " + t.kodeTranche());
        d.setWidth("780px");
        d.setMaxWidth("96vw");

        int effTenor = t.effectiveTenor();
        int rem = t.remainingInstallments();
        LocalDate estFinish = t.estimatedFinishDate(LocalDate.now());

        Div summaryBox = new Div();
        summaryBox.addClassName("kop-summary-box");
        summaryBox.add(
                summaryRow("Pemberi Modal", t.lenderNama() + " (" + t.lenderJenis().label() + ")"),
                summaryRow("Kode Tranche / Mulai", t.kodeTranche() + " • " + (t.tglMulai() != null ? t.tglMulai().toString() : "—")),
                summaryRow("Status", t.status().label()),
                summaryRow("Pokok Awal / Sisa Pokok",
                        t.hasTrackedPrincipal()
                                ? t.pokokAwal().formatRupiah() + " / " + t.sisaPokok().formatRupiah()
                                : "— (historis belum diisi)"),
                summaryRow("Tenor / Progres",
                        (effTenor > 0 ? effTenor + " bulan" : "Belum diisi") + " • " + t.formattedProgress()),
                summaryRow("Sisa Angsuran",
                        t.status() == TrancheStatus.LUNAS ? "0 kali (Lunas)"
                                : rem >= 0 ? rem + " kali" : "Belum diketahui"),
                summaryRow("Estimasi Lunas",
                        t.status() == TrancheStatus.LUNAS ? "Sudah Lunas"
                                : estFinish != null ? estFinish.format(MONTH_YEAR_FMT) : "— (isi Tenor / Sisa Pokok)")
        );

        VerticalLayout body = new VerticalLayout(summaryBox);
        body.setPadding(false);
        body.setSpacing(true);
        body.setWidthFull();

        H3 schedTitle = new H3("Proyeksi Jadwal Sisa Angsuran");
        schedTitle.getStyle().set("margin", "0.5rem 0 0.25rem 0").set("font-size", "0.92rem");
        body.add(schedTitle);

        List<TrancheScheduleRow> schedule = komparadorService.buildRemainingSchedule(t, LocalDate.now());
        if (t.status() == TrancheStatus.LUNAS) {
            Paragraph doneNote = new Paragraph("Tranche ini sudah berstatus Lunas.");
            doneNote.getStyle().set("color", "var(--kop-success)").set("font-size", "0.84rem").set("margin", "0");
            body.add(doneNote);
        } else if (schedule.isEmpty()) {
            Div missingBox = new Div();
            missingBox.addClassName("kop-hint-box");
            Paragraph missNote = new Paragraph("Tenor dan/atau Sisa Pokok belum diisi untuk tranche historis ini, sehingga estimasi tanggal lunas dan jadwal sisa belum dapat dihitung.");
            missNote.getStyle().set("margin", "0 0 0.5rem 0");
            Button fillBtn = new Button("Isi Tenor / Sisa Pokok", VaadinIcon.EDIT.create(), e -> {
                d.close();
                openEditTrancheDialog(t);
            });
            fillBtn.addThemeVariants(ButtonVariant.LUMO_SMALL, ButtonVariant.LUMO_PRIMARY);
            missingBox.add(missNote, fillBtn);
            body.add(missingBox);
        } else {
            Grid<TrancheScheduleRow> schedGrid = new Grid<>();
            schedGrid.setWidthFull();
            schedGrid.addThemeVariants(GridVariant.LUMO_COMPACT, GridVariant.LUMO_ROW_STRIPES, GridVariant.LUMO_NO_BORDER);
            schedGrid.setHeight("220px");
            schedGrid.addColumn(r -> r.angsuranKe() + "X").setHeader("Angs.").setWidth("70px").setFlexGrow(0);
            schedGrid.addColumn(r -> r.estimasiTanggal().format(MONTH_YEAR_FMT)).setHeader("Estimasi Bulan").setWidth("120px").setFlexGrow(0);
            schedGrid.addColumn(r -> r.pokok().formatPlain()).setHeader("Pokok")
                    .setTextAlign(ColumnTextAlign.END).setPartNameGenerator(r -> "tabular-nums").setWidth("115px").setFlexGrow(0);
            schedGrid.addColumn(r -> r.bunga().formatPlain()).setHeader("Bunga")
                    .setTextAlign(ColumnTextAlign.END).setPartNameGenerator(r -> "tabular-nums").setWidth("110px").setFlexGrow(0);
            schedGrid.addColumn(r -> r.totalBayar().formatRupiah()).setHeader("Total")
                    .setTextAlign(ColumnTextAlign.END).setPartNameGenerator(r -> "tabular-nums").setWidth("130px").setFlexGrow(0);
            if (t.hasTrackedPrincipal()) {
                schedGrid.addColumn(r -> r.proyeksiSisaPokok().formatPlain()).setHeader("Sisa Pokok")
                        .setTextAlign(ColumnTextAlign.END).setPartNameGenerator(r -> "tabular-nums").setWidth("115px").setFlexGrow(0);
            }
            schedGrid.addColumn(TrancheScheduleRow::keterangan).setHeader("Keterangan").setFlexGrow(1);
            schedGrid.setItems(schedule);
            body.add(schedGrid);
        }

        H3 histTitle = new H3("Riwayat Pembayaran Tranche Ini");
        histTitle.getStyle().set("margin", "0.5rem 0 0.25rem 0").set("font-size", "0.92rem");
        body.add(histTitle);

        List<KomparadorPaymentItem> hist = komparadorService.listPaymentsByTranche(t.id());
        if (hist.isEmpty()) {
            Paragraph noHist = new Paragraph("Belum ada pembayaran tercatat untuk tranche ini di aplikasi.");
            noHist.getStyle().set("color", "var(--kop-muted)").set("font-size", "0.82rem").set("margin", "0");
            body.add(noHist);
        } else {
            Grid<KomparadorPaymentItem> hGrid = new Grid<>();
            hGrid.setWidthFull();
            hGrid.addThemeVariants(GridVariant.LUMO_COMPACT, GridVariant.LUMO_ROW_STRIPES, GridVariant.LUMO_NO_BORDER);
            hGrid.setHeight("170px");
            hGrid.addColumn(KomparadorPaymentItem::voucherNo).setHeader("No. Bukti").setWidth("155px").setFlexGrow(0);
            hGrid.addColumn(p -> p.payDate().toString()).setHeader("Tanggal").setWidth("100px").setFlexGrow(0);
            hGrid.addColumn(p -> p.angsuranKe() + "X").setHeader("Angs.").setWidth("65px").setFlexGrow(0);
            hGrid.addColumn(p -> p.bayarPokok().formatPlain()).setHeader("Pokok")
                    .setTextAlign(ColumnTextAlign.END).setWidth("105px").setFlexGrow(0);
            hGrid.addColumn(p -> p.bayarBunga().formatPlain()).setHeader("Bunga")
                    .setTextAlign(ColumnTextAlign.END).setWidth("100px").setFlexGrow(0);
            hGrid.addColumn(p -> p.total().formatRupiah()).setHeader("Total")
                    .setTextAlign(ColumnTextAlign.END).setWidth("125px").setFlexGrow(0);
            hGrid.addComponentColumn(p -> {
                Span b = new Span("POSTED".equals(p.status()) ? "Aktif" : "Dibatalkan");
                b.addClassName("POSTED".equals(p.status()) ? "kop-badge-ok" : "kop-badge-warn");
                return b;
            }).setHeader("Status").setWidth("95px").setFlexGrow(0);
            hGrid.setItems(hist);
            body.add(hGrid);
        }

        d.add(body);
        Button printBtn = new Button("Cetak Perjanjian", VaadinIcon.PRINT.create(), e -> openAgreementDialog(t));
        Button editBtn = new Button("Ubah Tranche", VaadinIcon.EDIT.create(), e -> {
            d.close();
            openEditTrancheDialog(t);
        });
        Button closeBtn = new Button("Tutup", e -> d.close());
        closeBtn.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        d.getFooter().add(printBtn, editBtn, closeBtn);
        d.open();
    }

    private void openAgreementDialog(KomparadorTranche t) {
        KomparadorLender lender = komparadorService.findLenderById(t.lenderId()).orElse(null);
        new KomparadorAgreementDialog(t, lender, pdfWriter).open();
    }

    private void openEditTrancheDialog(KomparadorTranche t) {
        Dialog d = new Dialog();
        d.setHeaderTitle("Ubah Data Tranche — " + t.kodeTranche());
        d.setWidth("480px");

        Paragraph note = new Paragraph("Perbarui jadwal cicilan bulanan atau lengkapi Pokok Awal / Sisa Pokok / Tenor untuk tranche historis hasil import Excel (tidak mengubah jurnal GL).");
        note.getStyle().set("font-size", "0.78rem").set("color", "var(--kop-muted)").set("margin", "0");

        NumberField fPokokAwal = rupiahField("Pokok Awal (Rp)", t.pokokAwal().rupiah());
        NumberField fSisa = rupiahField("Sisa Pokok (Rp)", t.sisaPokok().rupiah());
        NumberField fCicilan = rupiahField("Cicilan Pokok / Bln (Rp)", t.cicilanPokokBulanan().rupiah());
        NumberField fBunga = rupiahField("Bunga / Bln (Rp)", t.bungaBulanan().rupiah());

        IntegerField fAngsKe = new IntegerField("Angsuran Ke");
        fAngsKe.setValue(t.angsuranKe());
        fAngsKe.setMin(0);
        fAngsKe.setWidthFull();

        IntegerField fTenor = new IntegerField("Tenor Total (Bulan)");
        fTenor.setValue(t.tenorBulan());
        fTenor.setMin(0);
        fTenor.setMax(120);
        fTenor.setStepButtonsVisible(true);
        fTenor.setWidthFull();

        ComboBox<TrancheStatus> fStatus = new ComboBox<>("Status");
        fStatus.setItems(TrancheStatus.values());
        fStatus.setItemLabelGenerator(TrancheStatus::label);
        fStatus.setValue(t.status());
        fStatus.setWidthFull();

        Div preview = new Div();
        preview.addClassName("kop-summary-box");
        Runnable upd = () -> {
            KomparadorTranche temp = new KomparadorTranche(
                    t.id(), t.lenderId(), t.lenderNama(), t.lenderJenis(), t.kodeTranche(),
                    Money.of(Math.max(0, Math.round(nz(fPokokAwal)))),
                    Money.of(Math.max(0, Math.round(nz(fCicilan)))),
                    Money.of(Math.max(0, Math.round(nz(fBunga)))),
                    fAngsKe.getValue() == null ? 0 : Math.max(0, fAngsKe.getValue()),
                    Money.of(Math.max(0, Math.round(nz(fSisa)))),
                    fTenor.getValue() == null ? 0 : Math.max(0, fTenor.getValue()),
                    t.tglMulai(),
                    fStatus.getValue() == null ? t.status() : fStatus.getValue()
            );
            int rem = temp.remainingInstallments();
            LocalDate est = temp.estimatedFinishDate(LocalDate.now());
            preview.removeAll();
            preview.add(
                    summaryRow("Sisa Angsuran", rem >= 0 ? rem + " kali" : "Belum diketahui"),
                    summaryRow("Estimasi Lunas", est != null ? est.format(MONTH_YEAR_FMT) : (temp.status() == TrancheStatus.LUNAS ? "Lunas" : "—"))
            );
        };
        fPokokAwal.addValueChangeListener(e -> upd.run());
        fSisa.addValueChangeListener(e -> upd.run());
        fCicilan.addValueChangeListener(e -> upd.run());
        fAngsKe.addValueChangeListener(e -> upd.run());
        fTenor.addValueChangeListener(e -> upd.run());
        fStatus.addValueChangeListener(e -> upd.run());
        upd.run();

        VerticalLayout body = new VerticalLayout(
                note,
                equalRow(fPokokAwal, fSisa),
                equalRow(fCicilan, fBunga),
                equalRow(fAngsKe, fTenor),
                fStatus,
                preview
        );
        body.setPadding(false);
        body.setSpacing(true);
        d.add(body);

        Button cancel = new Button("Batal", e -> d.close());
        Button save = new Button("Simpan Perubahan", e -> {
            try {
                komparadorService.updateTrancheTerms(new UpdateTrancheCmd(
                        t.id(),
                        Money.of(Math.round(nz(fPokokAwal))),
                        Money.of(Math.round(nz(fSisa))),
                        Money.of(Math.round(nz(fCicilan))),
                        Money.of(Math.round(nz(fBunga))),
                        fAngsKe.getValue() == null ? 0 : fAngsKe.getValue(),
                        fTenor.getValue() == null ? 0 : fTenor.getValue(),
                        fStatus.getValue()
                ));
                d.close();
                drafts.remove(t.id());
                Notification.show("Data tranche " + t.kodeTranche() + " diperbarui.", 3500, Notification.Position.TOP_END)
                        .addThemeVariants(NotificationVariant.LUMO_SUCCESS);
                refreshAll();
            } catch (DomainException ex) {
                Notification.show(ex.getMessage(), 5000, Notification.Position.TOP_CENTER)
                        .addThemeVariants(NotificationVariant.LUMO_ERROR);
            }
        });
        save.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        d.getFooter().add(cancel, save);
        d.open();
    }

    private void openVoidPaymentDialog(KomparadorPaymentItem item) {
        Dialog d = new Dialog();
        d.setHeaderTitle("Batalkan Pembayaran Komparador");
        d.setWidth("420px");

        Paragraph p = new Paragraph("Membatalkan voucher " + item.voucherNo()
                + " akan membuat Jurnal Balik untuk seluruh tranche dalam voucher tersebut, "
                + "mengembalikan nomor angsuran, sisa pokok, dan status Aktif.");
        p.getStyle().set("font-size", "0.84rem");

        TextField reason = new TextField("Alasan Pembatalan");
        reason.setPlaceholder("Mis. Salah pilih tranche atau nominal");
        reason.setWidthFull();

        VerticalLayout body = new VerticalLayout(p, reason);
        body.setPadding(false);
        body.setSpacing(true);
        d.add(body);

        Button cancel = new Button("Tutup", e -> d.close());
        Button ok = new Button("Ya, Batalkan", e -> {
            try {
                komparadorService.voidPaymentJournal(item.journalId(), reason.getValue(), currentActor());
                d.close();
                drafts.clear();
                Notification.show("Voucher " + item.voucherNo() + " berhasil dibatalkan.", 4000, Notification.Position.TOP_END)
                        .addThemeVariants(NotificationVariant.LUMO_SUCCESS);
                refreshAll();
            } catch (DomainException ex) {
                Notification.show(ex.getMessage(), 5000, Notification.Position.TOP_CENTER)
                        .addThemeVariants(NotificationVariant.LUMO_ERROR);
            }
        });
        ok.addThemeVariants(ButtonVariant.LUMO_ERROR, ButtonVariant.LUMO_PRIMARY);
        d.getFooter().add(cancel, ok);
        d.open();
    }

    // ==================== HELPERS ====================

    private String formatFinishSummary(KomparadorTranche t) {
        if (t.status() == TrancheStatus.LUNAS) {
            return "Lunas";
        }
        int rem = t.remainingInstallments();
        LocalDate est = t.estimatedFinishDate(LocalDate.now());
        if (est != null && rem > 0) {
            return est.format(MONTH_YEAR_FMT) + " (" + rem + "X)";
        }
        return "— (isi tenor)";
    }

    // ==================== TAB 2: MUTASI BANK BRI ====================

    private Div buildMutasiPanel() {
        Div wrap = new Div();
        wrap.setWidthFull();

        Div kpiGrid = new Div();
        kpiGrid.addClassName("kop-kpi-grid");
        kpiGrid.getStyle().set("margin-bottom", "1rem");
        kpiGrid.add(
                kpiCard("Saldo Kas Tunai (1101)", kpiKasVal, new Div("Kas di tangan Bendahara")),
                kpiCard("Saldo Bank BRI (1102)", kpiBriVal, new Div("Rekening Bank BRI Koperasi")),
                kpiCard("Total Likuiditas", kpiLiqVal, new Div("Kas Tunai + Bank BRI"))
        );

        Div formCard = new Div();
        formCard.addClassName("kop-card");
        formCard.setWidthFull();
        formCard.getStyle().set("margin-bottom", "1rem");

        H3 fTitle = new H3("Mutasi Kas Tunai <-> Bank BRI (Contra)");
        fTitle.getStyle().set("margin", "0 0 0.35rem 0").set("font-size", "0.98rem");
        Paragraph fNote = new Paragraph("Pemindahan dana antar Kas Tunai dan Bank BRI tidak memengaruhi PHU (Laba Rugi) maupun total likuiditas.");
        fNote.getStyle().set("font-size", "0.8rem").set("color", "var(--kop-muted)").set("margin", "0 0 0.7rem 0");

        ComboBox<TransferDirection> dirCombo = new ComboBox<>("Arah Mutasi");
        dirCombo.setItems(TransferDirection.values());
        dirCombo.setItemLabelGenerator(TransferDirection::label);
        dirCombo.setValue(TransferDirection.SETOR_KE_BANK);
        dirCombo.setWidthFull();

        NumberField nomField = rupiahField("Nominal Mutasi (Rp)", 1_000_000);
        DatePicker tglPicker = new DatePicker("Tanggal Mutasi");
        tglPicker.setValue(LocalDate.now());
        tglPicker.setWidthFull();
        tglPicker.addValueChangeListener(e -> notifyInputDate(e.getValue()));

        TextField descField = new TextField("Keterangan (Opsional)");
        descField.setPlaceholder("Mis. Setoran tunai iuran bulanan ke BRI");
        descField.setWidthFull();

        Div preview = new Div();
        preview.addClassName("kop-summary-box");
        Runnable updPreview = () -> {
            Money amt = Money.of(Math.max(0, Math.round(nz(nomField))));
            boolean toBank = dirCombo.getValue() == TransferDirection.SETOR_KE_BANK;
            preview.removeAll();
            preview.add(
                    summaryRow("Dr " + (toBank ? "1102 Bank BRI Koperasi" : "1101 Kas Tunai Bendahara"), amt.formatRupiah()),
                    summaryRow("Cr " + (toBank ? "1101 Kas Tunai Bendahara" : "1102 Bank BRI Koperasi"), amt.formatRupiah()),
                    summaryRow("Dampak PHU (Laba Rugi)", "Rp 0 (Contra)")
            );
        };
        dirCombo.addValueChangeListener(e -> updPreview.run());
        nomField.addValueChangeListener(e -> updPreview.run());
        updPreview.run();

        ProofUploadStrip mutasiProof = new ProofUploadStrip();

        Button submitBtn = new Button("Simpan Mutasi Bank BRI", VaadinIcon.EXCHANGE.create(), e -> {
            try {
                BankTransferItem res = treasuryService.transferKasBank(new TransferCmd(
                        dirCombo.getValue(),
                        Money.of(Math.round(nz(nomField))),
                        tglPicker.getValue(),
                        descField.getValue()
                ), currentActor());
                attachmentService.attachAll(res.journalId(), null, mutasiProof.getStagedUploads(), currentActor());
                mutasiProof.clear();
                descField.clear();
                Notification.show("Mutasi " + res.voucherNo() + " tersimpan! (" + res.nominal().formatRupiah() + ")",
                        4500, Notification.Position.TOP_END)
                        .addThemeVariants(NotificationVariant.LUMO_SUCCESS);
                refreshTreasury();
            } catch (DomainException ex) {
                Notification.show(ex.getMessage(), 5000, Notification.Position.TOP_CENTER)
                        .addThemeVariants(NotificationVariant.LUMO_ERROR);
            }
        });
        submitBtn.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        submitBtn.getStyle().set("margin", "0.75rem 0 0 0");

        formCard.add(fTitle, fNote, equalRow(dirCombo, nomField), equalRow(tglPicker, descField), preview, mutasiProof, submitBtn);

        Div histCard = new Div();
        histCard.addClassName("kop-card");
        histCard.setWidthFull();
        H3 hTitle = new H3("Riwayat Mutasi Bank BRI");
        hTitle.getStyle().set("margin", "0 0 0.65rem 0").set("font-size", "0.98rem");

        transferGrid.setWidthFull();
        transferGrid.addThemeVariants(GridVariant.LUMO_COMPACT, GridVariant.LUMO_ROW_STRIPES, GridVariant.LUMO_NO_BORDER);
        transferGrid.setHeight("300px");
        transferGrid.addColumn(BankTransferItem::voucherNo).setHeader("No. Bukti").setWidth("160px").setFlexGrow(0);
        transferGrid.addColumn(t -> t.transferDate().toString()).setHeader("Tanggal").setWidth("105px").setFlexGrow(0);
        transferGrid.addColumn(t -> t.direction().label()).setHeader("Arah Mutasi").setWidth("240px").setFlexGrow(0);
        transferGrid.addColumn(t -> t.nominal().formatRupiah()).setHeader("Nominal")
                .setTextAlign(ColumnTextAlign.END).setPartNameGenerator(t -> "tabular-nums").setWidth("145px").setFlexGrow(0);
        transferGrid.addColumn(BankTransferItem::description).setHeader("Keterangan").setFlexGrow(1);
        transferGrid.addComponentColumn(t -> {
            Span b = new Span("POSTED".equals(t.status()) ? "Aktif" : "Dibatalkan");
            b.addClassName("POSTED".equals(t.status()) ? "kop-badge-ok" : "kop-badge-warn");
            return b;
        }).setHeader("Status").setWidth("100px").setFlexGrow(0);
        transferGrid.addComponentColumn(t -> proofButton(
                transferAttCounts.getOrDefault(t.journalId(), 0),
                t.voucherNo(),
                t.journalId(),
                null,
                () -> loadTransfers(transferPager.getCurrentPage(), transferPager.getPageSize())
        )).setHeader("Bukti").setWidth("92px").setFlexGrow(0).setTextAlign(ColumnTextAlign.CENTER);
        transferGrid.addComponentColumn(t -> {
            Button voidBtn = new Button("Batalkan", e -> openVoidTransferDialog(t));
            voidBtn.addThemeVariants(ButtonVariant.LUMO_SMALL, ButtonVariant.LUMO_ERROR, ButtonVariant.LUMO_TERTIARY);
            voidBtn.setEnabled("POSTED".equals(t.status()));
            voidBtn.getStyle().set("margin", "0");
            return voidBtn;
        }).setHeader("Aksi").setWidth("95px").setFlexGrow(0);

        histCard.add(hTitle, transferGrid, transferPager);
        wrap.add(kpiGrid, formCard, histCard);
        return wrap;
    }

    // ==================== TAB 3: PENGELUARAN & 7 POS DANA ====================

    private Div buildDanaPanel() {
        Div wrap = new Div();
        wrap.setWidthFull();

        // 1. 7 Pos Dana SHU Strip
        Div fundsCard = new Div();
        fundsCard.addClassName("kop-card");
        fundsCard.setWidthFull();
        fundsCard.getStyle().set("margin-bottom", "1rem");
        H3 fHdr = new H3("Saldo Live 7 Pos Dana SHU");
        fHdr.getStyle().set("margin", "0 0 0.6rem 0").set("font-size", "0.98rem");
        shuFundsStrip.addClassName("kop-mini-grid");
        fundsCard.add(fHdr, shuFundsStrip);

        // 2. Guided Expense / Fund Disbursement Form
        Div formCard = new Div();
        formCard.addClassName("kop-card");
        formCard.setWidthFull();
        formCard.getStyle().set("margin-bottom", "1rem");

        H3 eTitle = new H3("Catat Pengeluaran / Pencairan Dana");
        eTitle.getStyle().set("margin", "0 0 0.6rem 0").set("font-size", "0.98rem");

        ComboBox<TreasuryAccountCategory> catCombo = new ComboBox<>("Kategori");
        catCombo.setItems(TreasuryAccountCategory.values());
        catCombo.setItemLabelGenerator(TreasuryAccountCategory::label);
        catCombo.setValue(TreasuryAccountCategory.BIAYA_OPERASIONAL);
        catCombo.setWidthFull();

        ComboBox<AccountOption> accCombo = new ComboBox<>("Pos Akun Tujuan");
        accCombo.setItemLabelGenerator(AccountOption::label);
        accCombo.setWidthFull();
        List<AccountOption> initOpts = treasuryService.listTargetAccountOptions(TreasuryAccountCategory.BIAYA_OPERASIONAL);
        accCombo.setItems(initOpts);
        if (!initOpts.isEmpty()) accCombo.setValue(initOpts.getFirst());

        catCombo.addValueChangeListener(e -> {
            if (e.getValue() != null) {
                List<AccountOption> opts = treasuryService.listTargetAccountOptions(e.getValue());
                accCombo.setItems(opts);
                if (!opts.isEmpty()) accCombo.setValue(opts.getFirst());
            }
        });

        ComboBox<String> srcCombo = new ComboBox<>("Sumber Dana");
        srcCombo.setItems("Kas Tunai", "Bank BRI");
        srcCombo.setValue("Kas Tunai");
        srcCombo.setWidthFull();

        NumberField nomField = rupiahField("Nominal (Rp)", 150_000);
        DatePicker tglPicker = new DatePicker("Tanggal Transaksi");
        tglPicker.setValue(LocalDate.now());
        tglPicker.setWidthFull();
        tglPicker.addValueChangeListener(e -> notifyInputDate(e.getValue()));

        TextField uraianField = new TextField("Uraian / Keterangan");
        uraianField.setPlaceholder("Mis. ATK & fotokopi rapat bulanan / santunan sosial...");
        uraianField.setWidthFull();

        Span thresholdBadge = new Span();
        Runnable updThreshold = () -> {
            Money threshold = policyService.loadPolicy().batasAccKetua();
            Money nom = Money.of(Math.max(0, Math.round(nz(nomField))));
            boolean over = nom.compareTo(threshold) > 0;
            boolean approver = treasuryService.canApprove(currentUserRole());
            if (over && !approver) {
                thresholdBadge.setText("Di atas batas ACC (" + threshold.formatRupiah()
                        + ") — akan masuk Antrean Persetujuan Ketua / Bendahara");
                thresholdBadge.setClassName("kop-badge-warn");
            } else if (over) {
                thresholdBadge.setText("Di atas batas ACC (" + threshold.formatRupiah()
                        + ") — langsung dicairkan atas wewenang " + currentUserRole().displayName());
                thresholdBadge.setClassName("kop-badge-ok");
            } else {
                thresholdBadge.setText("Di bawah batas ACC (" + threshold.formatRupiah() + ") — langsung dibukukan");
                thresholdBadge.setClassName("kop-badge-ok");
            }
        };
        nomField.addValueChangeListener(e -> updThreshold.run());
        updThreshold.run();

        ProofUploadStrip expenseProof = new ProofUploadStrip();

        Button saveBtn = new Button("Simpan Pengeluaran / Pencairan", VaadinIcon.CHECK.create(), e -> {
            try {
                if (accCombo.getValue() == null) {
                    throw new DomainException("Pilih pos akun tujuan terlebih dahulu.");
                }
                String srcAcc = "Bank BRI".equals(srcCombo.getValue())
                        ? AccountCode.BANK_BRI.code() : AccountCode.KAS_TUNAI.code();
                ExpenseRequest saved = treasuryService.submitExpenseOrFund(new SubmitExpenseCmd(
                        tglPicker.getValue(),
                        accCombo.getValue().code(),
                        srcAcc,
                        Money.of(Math.round(nz(nomField))),
                        uraianField.getValue()
                ), currentActor(), currentUserRole());
                attachmentService.attachAll(saved.journalId(), saved.id(), expenseProof.getStagedUploads(), currentActor());
                expenseProof.clear();
                uraianField.clear();
                String msg = saved.status() == ExpenseRequestStatus.DISETUJUI
                        ? "Pengeluaran " + saved.requestNo() + " dibukukan (" + saved.voucherNo() + ")."
                        : "Pengajuan " + saved.requestNo() + " masuk Antrean Persetujuan Ketua / Bendahara.";
                Notification.show(msg, 4500, Notification.Position.TOP_END)
                        .addThemeVariants(NotificationVariant.LUMO_SUCCESS);
                refreshTreasury();
            } catch (DomainException ex) {
                Notification.show(ex.getMessage(), 5500, Notification.Position.TOP_CENTER)
                        .addThemeVariants(NotificationVariant.LUMO_ERROR);
            }
        });
        saveBtn.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        saveBtn.getStyle().set("margin", "0");

        HorizontalLayout actionRow = new HorizontalLayout(thresholdBadge, saveBtn);
        actionRow.setWidthFull();
        actionRow.setAlignItems(Alignment.CENTER);
        actionRow.expand(thresholdBadge);
        actionRow.getStyle().set("margin-top", "0.75rem").set("flex-wrap", "wrap").set("gap", "0.5rem");

        formCard.add(eTitle, equalRow(catCombo, accCombo), equalRow(srcCombo, nomField), equalRow(tglPicker, uraianField), expenseProof, actionRow);

        // 3. Pending Approval Queue Card (Ketua & Bendahara)
        pendingExpenseCard.addClassName("kop-card");
        pendingExpenseCard.setWidthFull();
        pendingExpenseCard.getStyle().set("margin-bottom", "1rem");
        H3 pTitle = new H3("Antrean Persetujuan Pengeluaran (Ketua / Bendahara)");
        pTitle.getStyle().set("margin", "0 0 0.6rem 0").set("font-size", "0.98rem");

        pendingExpenseGrid.setWidthFull();
        pendingExpenseGrid.addThemeVariants(GridVariant.LUMO_COMPACT, GridVariant.LUMO_ROW_STRIPES, GridVariant.LUMO_NO_BORDER);
        pendingExpenseGrid.setHeight("210px");
        pendingExpenseGrid.addColumn(ExpenseRequest::requestNo).setHeader("No. Req").setWidth("130px").setFlexGrow(0);
        pendingExpenseGrid.addColumn(r -> r.tglTransaksi().toString()).setHeader("Tanggal").setWidth("105px").setFlexGrow(0);
        pendingExpenseGrid.addColumn(r -> r.accountCode() + " " + r.accountName()).setHeader("Pos Tujuan").setWidth("220px").setFlexGrow(0);
        pendingExpenseGrid.addColumn(r -> r.nominal().formatRupiah()).setHeader("Nominal")
                .setTextAlign(ColumnTextAlign.END).setPartNameGenerator(r -> "tabular-nums").setWidth("135px").setFlexGrow(0);
        pendingExpenseGrid.addColumn(ExpenseRequest::uraian).setHeader("Uraian").setFlexGrow(1);
        pendingExpenseGrid.addColumn(ExpenseRequest::requestedBy).setHeader("Pemohon").setWidth("95px").setFlexGrow(0);
        pendingExpenseGrid.addComponentColumn(r -> proofButton(
                pendingAttCounts.getOrDefault(r.id(), 0),
                r.requestNo(),
                r.journalId(),
                r.id(),
                this::refreshTreasury
        )).setHeader("Bukti").setWidth("92px").setFlexGrow(0).setTextAlign(ColumnTextAlign.CENTER);
        pendingExpenseGrid.addComponentColumn(r -> {
            boolean allowed = treasuryService.canApprove(currentUserRole());
            Button accBtn = new Button("Setujui & Cairkan", e -> {
                try {
                    ExpenseRequest approved = treasuryService.approveExpenseRequest(r.id(), currentActor(), currentUserRole());
                    Notification.show("Pengajuan " + approved.requestNo() + " disetujui & dibukukan!",
                            4500, Notification.Position.TOP_END).addThemeVariants(NotificationVariant.LUMO_SUCCESS);
                    refreshTreasury();
                } catch (DomainException ex) {
                    Notification.show(ex.getMessage(), 5000, Notification.Position.TOP_CENTER)
                            .addThemeVariants(NotificationVariant.LUMO_ERROR);
                }
            });
            accBtn.addThemeVariants(ButtonVariant.LUMO_SMALL, ButtonVariant.LUMO_SUCCESS, ButtonVariant.LUMO_PRIMARY);
            accBtn.setEnabled(allowed);
            accBtn.getStyle().set("margin", "0");

            Button rejBtn = new Button("Tolak", e -> openRejectExpenseDialog(r));
            rejBtn.addThemeVariants(ButtonVariant.LUMO_SMALL, ButtonVariant.LUMO_ERROR, ButtonVariant.LUMO_TERTIARY);
            rejBtn.setEnabled(allowed);
            rejBtn.getStyle().set("margin", "0");

            HorizontalLayout box = new HorizontalLayout(accBtn, rejBtn);
            box.setSpacing(false);
            box.getStyle().set("gap", "0.3rem");
            return box;
        }).setHeader("Aksi").setWidth("215px").setFlexGrow(0).setFrozenToEnd(true);
        pendingExpenseCard.add(pTitle, pendingExpenseGrid);

        // 4. Expense History Card
        Div histCard = new Div();
        histCard.addClassName("kop-card");
        histCard.setWidthFull();
        HorizontalLayout histHdr = new HorizontalLayout();
        histHdr.setWidthFull();
        histHdr.setAlignItems(Alignment.CENTER);
        H3 ehTitle = new H3("Riwayat Pengeluaran & Pencairan Dana");
        ehTitle.getStyle().set("margin", "0").set("font-size", "0.98rem");

        expenseStatusFilter.setItems("Semua", "Disetujui", "Menunggu ACC", "Ditolak");
        expenseStatusFilter.setValue("Semua");
        expenseStatusFilter.setWidth("155px");
        expenseStatusFilter.addValueChangeListener(e -> loadExpenses(1, expensePager.getPageSize()));
        histHdr.add(ehTitle, expenseStatusFilter);
        histHdr.expand(ehTitle);
        histHdr.getStyle().set("margin-bottom", "0.65rem");

        expenseGrid.setWidthFull();
        expenseGrid.addThemeVariants(GridVariant.LUMO_COMPACT, GridVariant.LUMO_ROW_STRIPES, GridVariant.LUMO_NO_BORDER);
        expenseGrid.setHeight("300px");
        expenseGrid.addColumn(ExpenseRequest::requestNo).setHeader("No. Req").setWidth("125px").setFlexGrow(0);
        expenseGrid.addColumn(r -> r.tglTransaksi().toString()).setHeader("Tanggal").setWidth("100px").setFlexGrow(0);
        expenseGrid.addColumn(r -> r.accountCode() + " " + r.accountName()).setHeader("Pos Tujuan").setWidth("210px").setFlexGrow(0);
        expenseGrid.addColumn(r -> AccountCode.BANK_BRI.code().equals(r.sourceAccountCode()) ? "Bank BRI" : "Kas Tunai")
                .setHeader("Sumber").setWidth("90px").setFlexGrow(0);
        expenseGrid.addColumn(r -> r.nominal().formatRupiah()).setHeader("Nominal")
                .setTextAlign(ColumnTextAlign.END).setPartNameGenerator(r -> "tabular-nums").setWidth("130px").setFlexGrow(0);
        expenseGrid.addColumn(ExpenseRequest::uraian).setHeader("Uraian").setFlexGrow(1);
        expenseGrid.addComponentColumn(r -> {
            String txt;
            String cls;
            if (r.status() == ExpenseRequestStatus.DISETUJUI && "REVERSED".equals(r.journalStatus())) {
                txt = "Dibatalkan";
                cls = "kop-badge-warn";
            } else {
                txt = r.status().label();
                cls = switch (r.status()) {
                    case DISETUJUI -> "kop-badge-ok";
                    case MENUNGGU_ACC -> "kop-badge-warn";
                    case DITOLAK -> "kop-badge-err";
                };
            }
            Span b = new Span(txt);
            b.addClassName(cls);
            return b;
        }).setHeader("Status").setWidth("115px").setFlexGrow(0);
        expenseGrid.addComponentColumn(r -> proofButton(
                expenseAttCounts.getOrDefault(r.id(), 0),
                r.requestNo(),
                r.journalId(),
                r.id(),
                () -> loadExpenses(expensePager.getCurrentPage(), expensePager.getPageSize())
        )).setHeader("Bukti").setWidth("92px").setFlexGrow(0).setTextAlign(ColumnTextAlign.CENTER);
        expenseGrid.addComponentColumn(r -> {
            Button voidBtn = new Button("Batalkan", e -> openVoidExpenseDialog(r));
            voidBtn.addThemeVariants(ButtonVariant.LUMO_SMALL, ButtonVariant.LUMO_ERROR, ButtonVariant.LUMO_TERTIARY);
            voidBtn.setEnabled(r.status() == ExpenseRequestStatus.DISETUJUI && "POSTED".equals(r.journalStatus()));
            voidBtn.getStyle().set("margin", "0");
            return voidBtn;
        }).setHeader("Aksi").setWidth("95px").setFlexGrow(0).setFrozenToEnd(true);

        histCard.add(histHdr, expenseGrid, expensePager);
        wrap.add(fundsCard, formCard, pendingExpenseCard, histCard);
        return wrap;
    }

    private void refreshTreasury() {
        TreasuryBalances bal = treasuryService.getBalances(FISCAL_YEAR);
        kpiKasVal.setText(bal.kasTunai().formatRupiah());
        kpiBriVal.setText(bal.bankBri().formatRupiah());
        kpiLiqVal.setText(bal.totalLiquidity().formatRupiah());

        shuFundsStrip.removeAll();
        for (FundBalanceItem f : bal.shuFunds()) {
            Div mc = new Div();
            mc.addClassName("kop-mini-card");
            Div lbl = new Div(f.accountName());
            lbl.addClassName("kop-mini-label");
            Div val = new Div(f.balance().formatRupiah());
            val.addClassName("kop-mini-value");
            mc.add(lbl, val);
            shuFundsStrip.add(mc);
        }

        long pendingCount = treasuryService.countPendingExpenses();
        danaTabLabel.setText(pendingCount > 0
                ? "Pengeluaran & 7 Pos Dana (" + pendingCount + ")"
                : "Pengeluaran & 7 Pos Dana");

        List<ExpenseRequest> pendingItems = treasuryService.listExpenseRequestsPage(ExpenseRequestStatus.MENUNGGU_ACC, 1, 50).items();
        pendingAttCounts = attachmentService.countByExpenseRequestIds(
                pendingItems.stream().map(ExpenseRequest::id).toList()
        );
        pendingExpenseGrid.setItems(pendingItems);
        pendingExpenseCard.setVisible(!pendingItems.isEmpty());

        loadTransfers(1, transferPager.getPageSize());
        loadExpenses(1, expensePager.getPageSize());
        if (onDataChanged != null) onDataChanged.run();
    }

    private void loadTransfers(int page, int pageSize) {
        PageResult<BankTransferItem> res = treasuryService.listBankTransfersPage(FISCAL_YEAR, page, pageSize);
        transferAttCounts = attachmentService.countByJournalIds(
                res.items().stream().map(BankTransferItem::journalId).toList()
        );
        transferGrid.setItems(res.items());
        transferPager.update(res);
    }

    private void loadExpenses(int page, int pageSize) {
        ExpenseRequestStatus filter = switch (expenseStatusFilter.getValue() == null ? "Semua" : expenseStatusFilter.getValue()) {
            case "Disetujui" -> ExpenseRequestStatus.DISETUJUI;
            case "Menunggu ACC" -> ExpenseRequestStatus.MENUNGGU_ACC;
            case "Ditolak" -> ExpenseRequestStatus.DITOLAK;
            default -> null;
        };
        PageResult<ExpenseRequest> res = treasuryService.listExpenseRequestsPage(filter, page, pageSize);
        expenseAttCounts = attachmentService.countByExpenseRequestIds(
                res.items().stream().map(ExpenseRequest::id).toList()
        );
        expenseGrid.setItems(res.items());
        expensePager.update(res);
    }

    private Button proofButton(int count, String label, Long journalId, Long expenseId, Runnable onChanged) {
        Button btn = new Button(
                count > 0 ? "Bukti (" + count + ")" : "+ Bukti",
                VaadinIcon.PAPERCLIP.create(),
                e -> new AttachmentViewerDialog(label, journalId, expenseId, attachmentService, true, currentActor(), onChanged).open()
        );
        btn.addThemeVariants(ButtonVariant.LUMO_SMALL);
        if (count > 0) {
            btn.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        } else {
            btn.addThemeVariants(ButtonVariant.LUMO_TERTIARY);
        }
        btn.getStyle().set("margin", "0");
        return btn;
    }

    private void openVoidTransferDialog(BankTransferItem item) {
        Dialog d = new Dialog();
        d.setHeaderTitle("Batalkan Mutasi Bank BRI");
        d.setWidth("420px");
        Paragraph p = new Paragraph("Membatalkan mutasi " + item.voucherNo() + " (" + item.nominal().formatRupiah()
                + ") akan membuat Jurnal Balik dan mengembalikan saldo Kas Tunai & Bank BRI.");
        p.getStyle().set("font-size", "0.84rem");
        TextField reason = new TextField("Alasan Pembatalan");
        reason.setWidthFull();
        d.add(new VerticalLayout(p, reason));
        Button cancel = new Button("Tutup", e -> d.close());
        Button ok = new Button("Ya, Batalkan", e -> {
            try {
                treasuryService.voidBankTransfer(item.journalId(), reason.getValue(), currentActor());
                d.close();
                Notification.show("Mutasi " + item.voucherNo() + " dibatalkan.", 4000, Notification.Position.TOP_END)
                        .addThemeVariants(NotificationVariant.LUMO_SUCCESS);
                refreshTreasury();
            } catch (DomainException ex) {
                Notification.show(ex.getMessage(), 5000, Notification.Position.TOP_CENTER)
                        .addThemeVariants(NotificationVariant.LUMO_ERROR);
            }
        });
        ok.addThemeVariants(ButtonVariant.LUMO_ERROR, ButtonVariant.LUMO_PRIMARY);
        d.getFooter().add(cancel, ok);
        d.open();
    }

    private void openRejectExpenseDialog(ExpenseRequest req) {
        Dialog d = new Dialog();
        d.setHeaderTitle("Tolak Pengajuan — " + req.requestNo());
        d.setWidth("400px");
        TextArea reason = new TextArea("Alasan Penolakan");
        reason.setWidthFull();
        d.add(reason);
        Button cancel = new Button("Batal", e -> d.close());
        Button reject = new Button("Ya, Tolak", e -> {
            try {
                treasuryService.rejectExpenseRequest(req.id(), reason.getValue(), currentActor(), currentUserRole());
                d.close();
                Notification.show("Pengajuan " + req.requestNo() + " ditolak.", 3500, Notification.Position.TOP_END);
                refreshTreasury();
            } catch (DomainException ex) {
                Notification.show(ex.getMessage(), 5000, Notification.Position.TOP_CENTER)
                        .addThemeVariants(NotificationVariant.LUMO_ERROR);
            }
        });
        reject.addThemeVariants(ButtonVariant.LUMO_ERROR, ButtonVariant.LUMO_PRIMARY);
        d.getFooter().add(cancel, reject);
        d.open();
    }

    private void openVoidExpenseDialog(ExpenseRequest req) {
        Dialog d = new Dialog();
        d.setHeaderTitle("Batalkan Pengeluaran — " + req.requestNo());
        d.setWidth("420px");
        Paragraph p = new Paragraph("Membatalkan " + req.requestNo() + " (" + req.nominal().formatRupiah()
                + ") akan membuat Jurnal Balik dan memulihkan saldo kas/bank serta pos dana.");
        p.getStyle().set("font-size", "0.84rem");
        TextField reason = new TextField("Alasan Pembatalan");
        reason.setWidthFull();
        d.add(new VerticalLayout(p, reason));
        Button cancel = new Button("Tutup", e -> d.close());
        Button ok = new Button("Ya, Batalkan", e -> {
            try {
                treasuryService.voidExpense(req.id(), reason.getValue(), currentActor());
                d.close();
                Notification.show("Pengeluaran " + req.requestNo() + " dibatalkan.", 4000, Notification.Position.TOP_END)
                        .addThemeVariants(NotificationVariant.LUMO_SUCCESS);
                refreshTreasury();
            } catch (DomainException ex) {
                Notification.show(ex.getMessage(), 5000, Notification.Position.TOP_CENTER)
                        .addThemeVariants(NotificationVariant.LUMO_ERROR);
            }
        });
        ok.addThemeVariants(ButtonVariant.LUMO_ERROR, ButtonVariant.LUMO_PRIMARY);
        d.getFooter().add(cancel, ok);
        d.open();
    }

    private Div kpiCard(String label, Div valueEl, Div subEl) {
        Div card = new Div();
        card.addClassName("kop-card");
        Div l = new Div(label);
        l.addClassName("kop-kpi-label");
        valueEl.addClassName("kop-kpi-value");
        subEl.addClassName("kop-kpi-sub");
        card.add(l, valueEl, subEl);
        return card;
    }

    private TrancheDraft getOrCreateDraft(KomparadorTranche t) {
        return drafts.computeIfAbsent(t.id(), id -> new TrancheDraft(
                false, t.cicilanPokokBulanan().rupiah(), t.bungaBulanan().rupiah(), false
        ));
    }

    private HorizontalLayout equalRow(Component a, Component b) {
        HorizontalLayout row = new HorizontalLayout(a, b);
        row.setWidthFull();
        row.setSpacing(true);
        row.setFlexGrow(1, a, b);
        return row;
    }

    private NumberField rupiahField(String label, long initial) {
        NumberField f = new NumberField(label);
        f.setValue((double) initial);
        f.setMin(0);
        f.setStep(100_000);
        f.setWidthFull();
        f.setValueChangeMode(ValueChangeMode.EAGER);
        f.setValueChangeTimeout(200);
        f.getStyle().set("min-width", "0");
        return f;
    }

    private Div summaryRow(String label, String value) {
        Div row = new Div();
        row.getStyle().set("display", "flex").set("justify-content", "space-between").set("gap", "0.5rem")
                .set("font-size", "0.82rem").set("padding", "0.18rem 0");
        Span l = new Span(label);
        l.getStyle().set("color", "var(--kop-muted)");
        Span v = new Span(value);
        v.getStyle().set("font-weight", "700").set("font-variant-numeric", "tabular-nums");
        row.add(l, v);
        return row;
    }

    private double nz(NumberField f) {
        return f == null || f.getValue() == null ? 0.0 : f.getValue();
    }

    private String currentActor() {
        return authContext.getAuthenticatedUser(UserDetails.class)
                .map(UserDetails::getUsername).orElse("system");
    }

    private UserRole currentUserRole() {
        var maybe = authContext.getAuthenticatedUser(UserDetails.class);
        if (maybe.isEmpty()) return UserRole.KASIR;
        AppUser u = userRepository.findByUsername(maybe.get().getUsername()).orElse(null);
        return u == null ? UserRole.KASIR : u.role();
    }

    private static final class TrancheDraft {
        boolean selected;
        long pokok;
        long bunga;
        boolean markLunas;

        TrancheDraft(boolean selected, long pokok, long bunga, boolean markLunas) {
            this.selected = selected;
            this.pokok = pokok;
            this.bunga = bunga;
            this.markLunas = markLunas;
        }
    }
}
