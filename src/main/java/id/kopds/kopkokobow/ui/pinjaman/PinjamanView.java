package id.kopds.kopkokobow.ui.pinjaman;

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
import com.vaadin.flow.router.BeforeEnterEvent;
import com.vaadin.flow.router.BeforeEnterObserver;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.QueryParameters;
import com.vaadin.flow.router.Route;
import com.vaadin.flow.spring.security.AuthenticationContext;
import id.kopds.kopkokobow.accounting.domain.AccountCode;
import id.kopds.kopkokobow.lending.application.LendingService;
import id.kopds.kopkokobow.lending.application.LendingService.ApproveRealizeCmd;
import id.kopds.kopkokobow.lending.application.LendingService.SubmitLoanCmd;
import id.kopds.kopkokobow.lending.application.LendingService.UpdateAsuransiCmd;
import id.kopds.kopkokobow.lending.domain.LoanApplication;
import id.kopds.kopkokobow.lending.domain.LoanDeductionBreakdown;
import id.kopds.kopkokobow.lending.domain.LoanStatus;
import id.kopds.kopkokobow.lending.domain.LoanType;
import id.kopds.kopkokobow.membership.application.MembershipService;
import id.kopds.kopkokobow.membership.domain.Member;
import id.kopds.kopkokobow.membership.domain.MemberStatus;
import id.kopds.kopkokobow.reporting.application.DashboardSummaryQueryService.MemberSearchBy;
import id.kopds.kopkokobow.settings.application.PolicySettingsService;
import id.kopds.kopkokobow.settings.domain.AppUser;
import id.kopds.kopkokobow.settings.domain.KoperasiPolicy;
import id.kopds.kopkokobow.settings.domain.UserRepository;
import id.kopds.kopkokobow.settings.domain.UserRole;
import id.kopds.kopkokobow.shared.domain.DomainException;
import id.kopds.kopkokobow.reporting.infrastructure.PdfReportWriter;
import id.kopds.kopkokobow.reporting.infrastructure.ThermalPrinterService;
import id.kopds.kopkokobow.shared.domain.Money;
import id.kopds.kopkokobow.shared.domain.PageResult;
import id.kopds.kopkokobow.ui.components.LoanApplicationFormDialog;
import id.kopds.kopkokobow.ui.components.PaginationBar;
import id.kopds.kopkokobow.ui.components.ThermalReceiptDialog;
import id.kopds.kopkokobow.ui.components.ThermalReceiptDialog.DefaultSlipTab;
import id.kopds.kopkokobow.ui.layout.MainLayout;
import id.kopds.kopkokobow.ui.loket.LoketAnggotaView;
import jakarta.annotation.security.PermitAll;
import org.springframework.security.core.userdetails.UserDetails;

import java.time.LocalDate;
import java.util.List;
import java.util.function.IntConsumer;

@Route(value = "pinjaman", layout = MainLayout.class)
@PageTitle("Pinjaman Anggota | Koperasi DHS")
@PermitAll
public class PinjamanView extends VerticalLayout implements BeforeEnterObserver {

    private final transient LendingService lendingService;
    private final transient MembershipService membershipService;
    private final transient PolicySettingsService policyService;
    private final transient ThermalPrinterService thermalPrinterService;
    private final transient PdfReportWriter pdfWriter;
    private final transient UserRepository userRepository;
    private final transient AuthenticationContext authContext;

    private final Tab tabPengajuan = new Tab(VaadinIcon.PLUS_CIRCLE.create(), new Span("Pengajuan Baru"));
    private final Span pendingTabLabel = new Span("Antrean Persetujuan (0)");
    private final Tab tabAntrean = new Tab(VaadinIcon.CLOCK.create(), pendingTabLabel);
    private final Tab tabDaftar = new Tab(VaadinIcon.LIST.create(), new Span("Daftar Pinjaman"));
    private final Tabs tabs;

    // Tab 1: Pengajuan Baru
    private final ComboBox<MemberSearchBy> formSearchBy = new ComboBox<>();
    private final TextField formSearchField = new TextField();
    private final ComboBox<Member> formQuickSelect = new ComboBox<>();
    private final Div formWorkspace = new Div();
    private Member selectedMember;
    private List<LoanApplication> memberActiveLoans = List.of();
    private IntConsumer onOpenLoket;
    private Runnable onDataChanged;

    private ComboBox<LoanType> loanTypeCombo;
    private NumberField pokokField;
    private IntegerField tenorField;
    private NumberField bungaField;
    private DatePicker tanggalPicker;
    private ComboBox<String> cashMethodCombo;
    private TextArea catatanField;

    private NumberField swkPctField;
    private NumberField asuransiPctField;
    private NumberField admPctField;
    private Span swkAmountHint;
    private Span asuransiAmountHint;
    private Span admAmountHint;

    private Checkbox topupCheck;
    private ComboBox<LoanApplication> topupLoanCombo;
    private NumberField topupBungaField;
    private Div summaryLines;
    private Span netCashValue;
    private boolean updatingAutoFields = false;

    // Tab 2: Antrean Persetujuan
    private final Grid<LoanApplication> pendingGrid = new Grid<>();
    private final PaginationBar pendingPager;

    // Tab 3: Daftar Pinjaman
    private final ComboBox<MemberSearchBy> listSearchBy = new ComboBox<>();
    private final TextField listSearchField = new TextField();
    private final ComboBox<String> listStatusFilter = new ComboBox<>();
    private final Grid<LoanApplication> listGrid = new Grid<>();
    private final PaginationBar listPager;

    public PinjamanView(
            LendingService lendingService,
            MembershipService membershipService,
            PolicySettingsService policyService,
            ThermalPrinterService thermalPrinterService,
            PdfReportWriter pdfWriter,
            UserRepository userRepository,
            AuthenticationContext authContext
    ) {
        this.lendingService = lendingService;
        this.membershipService = membershipService;
        this.policyService = policyService;
        this.thermalPrinterService = thermalPrinterService;
        this.pdfWriter = pdfWriter;
        this.userRepository = userRepository;
        this.authContext = authContext;

        addClassName("kop-page");
        setSpacing(true);
        setPadding(false);

        this.pendingPager = new PaginationBar((page, size) -> loadPending(page, size));
        this.listPager = new PaginationBar((page, size) -> loadList(page, size));

        this.tabs = new Tabs(tabPengajuan, tabAntrean, tabDaftar);
        tabs.setWidthFull();

        Div panelPengajuan = buildPengajuanPanel();
        Div panelAntrean = buildAntreanPanel();
        Div panelDaftar = buildDaftarPanel();
        panelAntrean.setVisible(false);
        panelDaftar.setVisible(false);

        tabs.addSelectedChangeListener(e -> {
            Tab sel = e.getSelectedTab();
            panelPengajuan.setVisible(sel == tabPengajuan);
            panelAntrean.setVisible(sel == tabAntrean);
            panelDaftar.setVisible(sel == tabDaftar);
            if (sel == tabAntrean) loadPending(1, pendingPager.getPageSize());
            if (sel == tabDaftar) loadList(1, listPager.getPageSize());
        });

        add(tabs, panelPengajuan, panelAntrean, panelDaftar);

        refreshPendingBadge();
        renderEmptyFormState();
    }

    public void enableEmbeddedMode(IntConsumer onOpenLoket, Runnable onDataChanged) {
        this.onOpenLoket = onOpenLoket;
        this.onDataChanged = onDataChanged;
        removeClassName("kop-page");
    }

    public void selectMemberByNo(int noAnggota) {
        tabs.setSelectedTab(tabPengajuan);
        membershipService.findByNoAnggota(noAnggota).ifPresent(m -> {
            formSearchBy.setValue(MemberSearchBy.NO_ANGGOTA);
            formSearchField.setValue(String.valueOf(noAnggota));
            formQuickSelect.setItems(List.of(m));
            formQuickSelect.setValue(m);
            selectMemberForLoan(m);
        });
    }

    @Override
    public void beforeEnter(BeforeEnterEvent event) {
        List<String> noParams = event.getLocation().getQueryParameters().getParameters().get("no");
        if (noParams != null && !noParams.isEmpty()) {
            String raw = noParams.getFirst().trim();
            if (raw.matches("\\d+")) {
                membershipService.findByNoAnggota(Integer.parseInt(raw)).ifPresent(m -> {
                    tabs.setSelectedTab(tabPengajuan);
                    formSearchBy.setValue(MemberSearchBy.NO_ANGGOTA);
                    formSearchField.setValue(raw);
                    formQuickSelect.setItems(List.of(m));
                    formQuickSelect.setValue(m);
                    selectMemberForLoan(m);
                });
            }
        }
    }

    // ==================== TAB 1: PENGAJUAN BARU ====================

    private Div buildPengajuanPanel() {
        Div wrap = new Div();
        wrap.setWidthFull();

        Div finder = new Div();
        finder.addClassName("kop-card");
        finder.setWidthFull();
        finder.getStyle().set("padding", "0.9rem 1.15rem").set("margin-bottom", "1rem");

        formSearchBy.setItems(MemberSearchBy.values());
        formSearchBy.setItemLabelGenerator(MemberSearchBy::label);
        formSearchBy.setValue(MemberSearchBy.NAMA);
        formSearchBy.setWidth("145px");

        formSearchField.setPlaceholder("Ketik nama anggota...");
        formSearchField.setPrefixComponent(VaadinIcon.SEARCH.create());
        formSearchField.setClearButtonVisible(true);
        formSearchField.setWidth("250px");
        formSearchField.setValueChangeMode(ValueChangeMode.EAGER);
        formSearchField.setValueChangeTimeout(200);

        formQuickSelect.setPlaceholder("Pilih anggota aktif...");
        formQuickSelect.setItemLabelGenerator(m -> "#" + m.noAnggota().formatted()
                + (m.noUrut() != null ? " (Urut " + m.noUrut() + ")" : "")
                + " — " + m.nama());
        formQuickSelect.setWidthFull();
        formQuickSelect.getStyle().set("min-width", "240px");

        Runnable doSearch = () -> {
            MemberSearchBy mode = formSearchBy.getValue() == null ? MemberSearchBy.NAMA : formSearchBy.getValue();
            List<Member> found = membershipService.searchMembers(
                    formSearchField.getValue(), mode, MemberStatus.AKTIF, 1, 25
            ).items();
            formQuickSelect.setItems(found);
            if (found.size() == 1 && formSearchField.getValue() != null && !formSearchField.getValue().isBlank()) {
                formQuickSelect.setValue(found.getFirst());
                selectMemberForLoan(found.getFirst());
            }
        };

        formSearchBy.addValueChangeListener(e -> {
            MemberSearchBy mode = e.getValue() == null ? MemberSearchBy.NAMA : e.getValue();
            formSearchField.setPlaceholder(switch (mode) {
                case NO_URUT -> "No. Urut persis (mis. 1)...";
                case NO_ANGGOTA -> "No. Anggota persis (mis. 001)...";
                case NAMA -> "Ketik nama anggota...";
            });
            doSearch.run();
        });
        formSearchField.addValueChangeListener(e -> doSearch.run());
        formQuickSelect.addValueChangeListener(e -> {
            if (e.isFromClient() && e.getValue() != null) {
                selectMemberForLoan(e.getValue());
            }
        });

        formQuickSelect.setItems(membershipService.searchMembers("", MemberSearchBy.NAMA, MemberStatus.AKTIF, 1, 25).items());

        HorizontalLayout row = new HorizontalLayout(formSearchBy, formSearchField, formQuickSelect);
        row.setWidthFull();
        row.setSpacing(true);
        row.setAlignItems(Alignment.CENTER);
        row.expand(formQuickSelect);
        row.getStyle().set("flex-wrap", "wrap").set("row-gap", "0.5rem");
        finder.add(row);

        formWorkspace.setWidthFull();
        wrap.add(finder, formWorkspace);
        return wrap;
    }

    private void renderEmptyFormState() {
        formWorkspace.removeAll();
        Div card = new Div();
        card.addClassName("kop-card");
        card.setWidthFull();
        card.getStyle().set("text-align", "center").set("padding", "2.75rem 1.5rem");
        H3 h = new H3("Pilih anggota aktif untuk membuat pengajuan pinjaman");
        h.getStyle().set("margin", "0 0 0.4rem 0");
        Paragraph p = new Paragraph("Bendahara dapat mengisi potongan pinjaman (SWK 1%, Asuransi Perlindungan Pinj. Uang 1% bebas disesuaikan, dan Administrasi Pinjaman 1%–4% sesuai tenor ÷ 10) serta Top-Up pelunasan pinjaman lama.");
        p.getStyle().set("color", "var(--kop-muted)").set("max-width", "600px").set("margin", "0 auto");
        card.add(h, p);
        formWorkspace.add(card);
    }

    private void selectMemberForLoan(Member member) {
        this.selectedMember = member;
        this.memberActiveLoans = lendingService.findByMember(member.id()).stream()
                .filter(l -> l.status() == LoanStatus.BERJALAN)
                .toList();
        renderLoanForm();
    }

    private void renderLoanForm() {
        formWorkspace.removeAll();
        if (selectedMember == null) {
            renderEmptyFormState();
            return;
        }
        KoperasiPolicy policy = policyService.loadPolicy();

        Div split = new Div();
        split.addClassName("kop-split-loket");
        split.setWidthFull();

        VerticalLayout left = new VerticalLayout();
        left.setPadding(false);
        left.setSpacing(true);
        left.setWidthFull();
        left.getStyle().set("min-width", "0");

        // Member Banner
        Div mCard = new Div();
        mCard.addClassName("kop-card");
        mCard.setWidthFull();
        HorizontalLayout mRow = new HorizontalLayout();
        mRow.setWidthFull();
        mRow.setAlignItems(Alignment.CENTER);
        Div mInfo = new Div();
        Div mTag = new Div("#" + selectedMember.noAnggota().formatted()
                + (selectedMember.noUrut() != null ? " • No. Urut " + selectedMember.noUrut() : ""));
        mTag.getStyle().set("font-size", "0.78rem").set("font-weight", "600").set("color", "var(--kop-primary)");
        H3 mName = new H3(selectedMember.nama());
        mName.getStyle().set("margin", "0.1rem 0 0 0").set("font-size", "1.18rem");
        mInfo.add(mTag, mName);

        Div mStats = new Div();
        mStats.getStyle().set("text-align", "right").set("font-size", "0.82rem").set("font-variant-numeric", "tabular-nums");
        mStats.add(
                statLine("SWK Saat Ini: ", selectedMember.savings().swk().formatRupiah(), "var(--kop-text)"),
                statLine("Sukarela Saat Ini: ", selectedMember.savings().simpananSukarela().formatRupiah(), "var(--kop-text)"),
                statLine("Sisa Pinjaman Aktif: ", selectedMember.activeLoanPrincipal().formatRupiah(),
                        selectedMember.activeLoanPrincipal().isPositive() ? "var(--kop-warning)" : "var(--kop-success)")
        );
        mRow.add(mInfo, mStats);
        mRow.expand(mInfo);
        mCard.add(mRow);
        left.add(mCard);

        // Card 1: Detail Pinjaman
        Div detailCard = new Div();
        detailCard.addClassName("kop-card");
        detailCard.setWidthFull();
        H3 dTitle = new H3("1. Detail Pinjaman");
        dTitle.getStyle().set("margin", "0 0 0.65rem 0").set("font-size", "0.98rem");

        loanTypeCombo = new ComboBox<>("Jenis Pinjaman");
        loanTypeCombo.setItems(LoanType.values());
        loanTypeCombo.setItemLabelGenerator(LoanType::label);
        loanTypeCombo.setValue(LoanType.REGULER);
        loanTypeCombo.setWidthFull();
        loanTypeCombo.getStyle().set("min-width", "0");

        pokokField = rupiahField("Pokok Pinjaman (Rp)", 20_000_000);
        pokokField.setWidthFull();
        pokokField.getStyle().set("min-width", "0");

        tenorField = new IntegerField("Tenor (Bulan)");
        tenorField.setValue(20);
        tenorField.setMin(1);
        tenorField.setMax(120);
        tenorField.setStepButtonsVisible(true);
        tenorField.setWidthFull();
        tenorField.getStyle().set("min-width", "0");

        bungaField = pctField("Suku Bunga (%/bln)", policy.bungaRegulerPersen());
        bungaField.setWidthFull();
        bungaField.getStyle().set("min-width", "0");

        tanggalPicker = new DatePicker("Tanggal Pengajuan / Realisasi");
        tanggalPicker.setValue(LocalDate.now());
        tanggalPicker.setWidthFull();
        tanggalPicker.getStyle().set("min-width", "0");

        cashMethodCombo = new ComboBox<>("Sumber Dana Pencairan");
        cashMethodCombo.setItems("Kas Tunai", "Bank BRI");
        cashMethodCombo.setValue("Kas Tunai");
        cashMethodCombo.setWidthFull();
        cashMethodCombo.getStyle().set("min-width", "0");

        catatanField = new TextArea("Catatan / Keperluan (Opsional)");
        catatanField.setPlaceholder("Mis. Modal usaha, biaya pendidikan, top-up pinjaman lama...");
        catatanField.setWidthFull();
        catatanField.setMaxHeight("88px");

        HorizontalLayout tenorPresets = new HorizontalLayout();
        tenorPresets.setWidthFull();
        tenorPresets.setSpacing(false);
        tenorPresets.getStyle().set("flex-wrap", "wrap").set("gap", "0.35rem").set("margin", "0.15rem 0 0.5rem 0");
        for (int t : new int[]{1, 3, 6, 10, 15, 20, 30, 40}) {
            Button chip = new Button(t + "X", e -> {
                tenorField.setValue(t);
                if (t <= 6) {
                    loanTypeCombo.setValue(LoanType.JANGKA_PENDEK);
                } else {
                    loanTypeCombo.setValue(LoanType.REGULER);
                }
                applyAutoDeductions();
            });
            chip.addThemeVariants(ButtonVariant.LUMO_SMALL);
            chip.getStyle().set("margin", "0");
            tenorPresets.add(chip);
        }

        HorizontalLayout row1 = equalRow(loanTypeCombo, pokokField);
        HorizontalLayout row2 = equalRow(tenorField, bungaField);
        HorizontalLayout row3 = equalRow(tanggalPicker, cashMethodCombo);

        detailCard.add(dTitle, row1, row2, tenorPresets, row3, catatanField);
        left.add(detailCard);

        // Card 2: Asuransi & Potongan Pinjaman (Diisi Bendahara)
        Div insCard = new Div();
        insCard.addClassName("kop-card");
        insCard.setWidthFull();

        HorizontalLayout insHdr = new HorizontalLayout();
        insHdr.setWidthFull();
        insHdr.setAlignItems(Alignment.CENTER);
        H3 insTitle = new H3("2. Asuransi & Potongan Pinjaman (Diisi Bendahara)");
        insTitle.getStyle().set("margin", "0").set("font-size", "0.98rem");

        Button btnAuto = new Button("Hitung Otomatis", VaadinIcon.REFRESH.create(), e -> applyAutoDeductions());
        btnAuto.addThemeVariants(ButtonVariant.LUMO_SMALL, ButtonVariant.LUMO_PRIMARY);
        btnAuto.getStyle().set("margin", "0");

        Button btnZero = new Button("Bebas Potongan (0%)", e -> {
            updatingAutoFields = true;
            swkPctField.setValue(0.0);
            asuransiPctField.setValue(0.0);
            admPctField.setValue(0.0);
            updatingAutoFields = false;
            refreshSummary();
        });
        btnZero.addThemeVariants(ButtonVariant.LUMO_SMALL, ButtonVariant.LUMO_TERTIARY);
        btnZero.getStyle().set("margin", "0");

        HorizontalLayout insActions = new HorizontalLayout(btnAuto, btnZero);
        insActions.setSpacing(false);
        insActions.getStyle().set("gap", "0.35rem");
        insHdr.add(insTitle, insActions);
        insHdr.expand(insTitle);

        Paragraph insNote = new Paragraph("Pinjaman Reguler otomatis: ADM Pinj 1%, SWK 1%, Asuransi Perlind P.U.K = Tenor ÷ 10 (1%–6%). Pinjaman Jangka Pendek (Sementara) otomatis 0%. Semua persentase tetap dapat disesuaikan Bendahara.");
        insNote.getStyle().set("font-size", "0.78rem").set("color", "var(--kop-muted)").set("margin", "0.35rem 0 0.65rem 0");

        admPctField = pctField("ADM Pinjaman (%)", policy.admPinjamanPersen());
        swkPctField = pctField("SWK (%)", policy.swkPinjamanPersen());
        asuransiPctField = pctField("Asuransi Perlind P.U.K (%)", policy.calculateCrppuPercent(20));

        admAmountHint = amountHint();
        swkAmountHint = amountHint();
        asuransiAmountHint = amountHint();

        Div admHelper = new Div("Default Reguler: 1% (0% untuk Jangka Pendek)");
        admHelper.getStyle().set("font-size", "0.72rem").set("color", "var(--kop-muted)").set("margin-top", "0.15rem");
        Div admWrap = wrapFieldWithHint(admPctField, admAmountHint);
        admWrap.add(admHelper);

        Div swkHelper = new Div("Default Reguler: 1% (0% untuk Jangka Pendek)");
        swkHelper.getStyle().set("font-size", "0.72rem").set("color", "var(--kop-muted)").set("margin-top", "0.15rem");
        Div swkWrap = wrapFieldWithHint(swkPctField, swkAmountHint);
        swkWrap.add(swkHelper);

        Div asuransiHelper = new Div("Otomatis Reguler: Tenor ÷ 10 (10X→1%, 20X→2%, 40X→4%, maks 6%), bebas diubah");
        asuransiHelper.getStyle().set("font-size", "0.72rem").set("color", "var(--kop-muted)").set("margin-top", "0.15rem");

        HorizontalLayout asuransiChips = new HorizontalLayout();
        asuransiChips.setWidthFull();
        asuransiChips.setSpacing(false);
        asuransiChips.getStyle().set("flex-wrap", "wrap").set("gap", "0.28rem").set("margin-top", "0.3rem");
        for (double pct : new double[]{0.0, 1.0, 2.0, 3.0, 4.0, 5.0, 6.0}) {
            String lbl = (int) pct + "%";
            Button chip = new Button(lbl, e -> {
                asuransiPctField.setValue(pct);
                refreshSummary();
            });
            chip.addThemeVariants(ButtonVariant.LUMO_SMALL);
            chip.getStyle().set("margin", "0");
            asuransiChips.add(chip);
        }

        Div asuransiWrap = wrapFieldWithHint(asuransiPctField, asuransiAmountHint);
        asuransiWrap.add(asuransiHelper, asuransiChips);

        HorizontalLayout insRow1 = equalRow(admWrap, swkWrap);
        HorizontalLayout insRow2 = new HorizontalLayout(asuransiWrap);
        insRow2.setWidthFull();
        insRow2.getStyle().set("max-width", "calc(50% - 0.5rem)");

        insCard.add(insHdr, insNote, insRow1, insRow2);
        left.add(insCard);

        // Card 3: Top-Up (only if member has active loans)
        topupCheck = new Checkbox("Top-Up / Lunasi Pinjaman Lama dari Pencairan Ini");
        topupLoanCombo = new ComboBox<>("Pinjaman Lama yang Dilunasi");
        topupBungaField = rupiahField("Bunga Bulan Terakhir (Rp)", 0);

        if (!memberActiveLoans.isEmpty()) {
            Div topupCard = new Div();
            topupCard.addClassName("kop-card");
            topupCard.setWidthFull();
            H3 tTitle = new H3("3. Top-Up / Pelunasan Pinjaman Lama");
            tTitle.getStyle().set("margin", "0 0 0.45rem 0").set("font-size", "0.98rem");

            topupLoanCombo.setItems(memberActiveLoans);
            topupLoanCombo.setItemLabelGenerator(l -> l.noPk() + " — Sisa Pokok " + l.sisaPokok().formatRupiah());
            topupLoanCombo.setValue(memberActiveLoans.getFirst());
            topupLoanCombo.setWidthFull();
            topupLoanCombo.setEnabled(false);

            topupBungaField.setWidthFull();
            topupBungaField.setEnabled(false);
            topupBungaField.setValue((double) memberActiveLoans.getFirst().monthlyInterest(policy.metodeBunga()).rupiah());

            topupCheck.addValueChangeListener(e -> {
                boolean on = Boolean.TRUE.equals(e.getValue());
                topupLoanCombo.setEnabled(on);
                topupBungaField.setEnabled(on);
                refreshSummary();
            });
            topupLoanCombo.addValueChangeListener(e -> {
                if (e.getValue() != null) {
                    topupBungaField.setValue((double) e.getValue().monthlyInterest(policy.metodeBunga()).rupiah());
                }
                refreshSummary();
            });
            topupBungaField.addValueChangeListener(e -> refreshSummary());

            topupCard.add(tTitle, topupCheck, equalRow(topupLoanCombo, topupBungaField));
            left.add(topupCard);
        }

        // Right sticky pane: Ringkasan Pencairan
        VerticalLayout right = new VerticalLayout();
        right.setPadding(false);
        right.setSpacing(true);
        right.setWidthFull();
        right.getStyle().set("position", "sticky").set("top", "1rem").set("min-width", "0");

        Div summaryCard = new Div();
        summaryCard.addClassName("kop-receipt-card");
        summaryCard.setWidthFull();

        Div shdr = new Div();
        shdr.getStyle().set("text-align", "center").set("margin-bottom", "0.6rem");
        H3 stitle = new H3("RINGKASAN PENCAIRAN PINJAMAN");
        stitle.getStyle().set("margin", "0").set("font-size", "0.94rem").set("letter-spacing", "0.02em");
        Div ssub = new Div("#" + selectedMember.noAnggota().formatted() + " " + selectedMember.nama());
        ssub.getStyle().set("font-size", "0.8rem").set("color", "var(--kop-muted)");
        shdr.add(stitle, ssub);

        summaryLines = new Div();
        Div netBox = new Div();
        netBox.getStyle().set("display", "flex").set("justify-content", "space-between").set("align-items", "center")
                .set("padding", "0.55rem 0.7rem").set("background", "var(--kop-primary-soft)").set("border-radius", "8px");
        Span netLbl = new Span("UANG DITERIMA BERSIH");
        netLbl.getStyle().set("font-size", "0.76rem").set("font-weight", "700").set("color", "var(--kop-primary)");
        netCashValue = new Span("Rp 0");
        netCashValue.getStyle().set("font-size", "1.15rem").set("font-weight", "800")
                .set("color", "var(--kop-primary)").set("font-variant-numeric", "tabular-nums");
        netBox.add(netLbl, netCashValue);

        summaryCard.add(shdr, new Hr(), summaryLines, new Hr(), netBox);

        Button submitBtn = new Button("Ajukan (Menunggu ACC)", VaadinIcon.PAPERPLANE.create(), e -> handleSubmit(false));
        submitBtn.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        submitBtn.setWidthFull();
        submitBtn.getStyle().set("margin", "0");

        Button realizeBtn = new Button("Setujui & Cairkan Sekarang", VaadinIcon.CHECK_CIRCLE.create(), e -> handleSubmit(true));
        realizeBtn.addThemeVariants(ButtonVariant.LUMO_SUCCESS, ButtonVariant.LUMO_PRIMARY);
        realizeBtn.setWidthFull();
        realizeBtn.getStyle().set("margin", "0");
        realizeBtn.setEnabled(canApprove());
        if (!canApprove()) {
            realizeBtn.getElement().setAttribute("title", "Hanya Bendahara atau Ketua yang dapat langsung mencairkan.");
        }

        VerticalLayout actionBtns = new VerticalLayout(submitBtn, realizeBtn);
        actionBtns.setPadding(false);
        actionBtns.setSpacing(true);
        actionBtns.setWidthFull();

        right.add(summaryCard, actionBtns);

        // Wire live recalculations
        loanTypeCombo.addValueChangeListener(e -> {
            if (!updatingAutoFields && e.getValue() != null) {
                KoperasiPolicy pol = policyService.loadPolicy();
                bungaField.setValue(e.getValue() == LoanType.JANGKA_PENDEK
                        ? pol.bungaJangkaPendekPersen() : pol.bungaRegulerPersen());
                applyAutoDeductions();
            }
        });
        pokokField.addValueChangeListener(e -> refreshSummary());
        tenorField.addValueChangeListener(e -> {
            if (!updatingAutoFields) {
                applyAutoAsuransiOnly();
            }
        });
        bungaField.addValueChangeListener(e -> refreshSummary());
        swkPctField.addValueChangeListener(e -> refreshSummary());
        asuransiPctField.addValueChangeListener(e -> refreshSummary());
        admPctField.addValueChangeListener(e -> refreshSummary());

        split.add(left, right);
        formWorkspace.add(split);

        applyAutoDeductions();
    }

    private void applyAutoDeductions() {
        if (tenorField == null || pokokField == null) return;
        int tenor = tenorField.getValue() == null ? 1 : Math.max(1, tenorField.getValue());
        Money pokok = Money.of(Math.round(nz(pokokField)));
        LoanType type = loanTypeCombo.getValue() == null ? LoanType.REGULER : loanTypeCombo.getValue();
        LoanDeductionBreakdown def = lendingService.defaultDeductions(pokok, tenor, type);

        updatingAutoFields = true;
        swkPctField.setValue(def.swkPersen());
        asuransiPctField.setValue(def.asuransiPersen());
        admPctField.setValue(def.admPersen());
        updatingAutoFields = false;
        refreshSummary();
    }

    private void applyAutoAsuransiOnly() {
        if (tenorField == null || asuransiPctField == null) return;
        LoanType type = loanTypeCombo.getValue() == null ? LoanType.REGULER : loanTypeCombo.getValue();
        int tenor = tenorField.getValue() == null ? 1 : Math.max(1, tenorField.getValue());
        double pct = type == LoanType.JANGKA_PENDEK ? 0.0 : policyService.loadPolicy().calculateCrppuPercent(tenor);
        updatingAutoFields = true;
        asuransiPctField.setValue(pct);
        updatingAutoFields = false;
        refreshSummary();
    }

    private void refreshSummary() {
        if (summaryLines == null || pokokField == null) return;
        Money pokok = Money.of(Math.max(0, Math.round(nz(pokokField))));
        int tenor = tenorField.getValue() == null ? 1 : Math.max(1, tenorField.getValue());
        double bungaPct = Math.max(0, nz(bungaField));

        LoanDeductionBreakdown d = LoanDeductionBreakdown.fromPercentages(
                pokok,
                Math.max(0, nz(swkPctField)),
                Math.max(0, nz(asuransiPctField)),
                0.0,
                Math.max(0, nz(admPctField))
        );

        swkAmountHint.setText("= " + d.potonganSwk().formatRupiah());
        asuransiAmountHint.setText("= " + d.potonganAsuransi().formatRupiah());
        admAmountHint.setText("= " + d.potonganAdm().formatRupiah());

        Money atb = Money.of(Math.round((double) pokok.rupiah() / tenor));
        Money bungaBln = Money.of(Math.round(pokok.rupiah() * bungaPct / 100.0));

        Money topupPokok = Money.ZERO;
        Money topupBunga = Money.ZERO;
        String topupPk = null;
        if (topupCheck != null && Boolean.TRUE.equals(topupCheck.getValue()) && topupLoanCombo.getValue() != null) {
            LoanApplication old = topupLoanCombo.getValue();
            topupPokok = old.sisaPokok();
            topupBunga = Money.of(Math.max(0, Math.round(nz(topupBungaField))));
            topupPk = old.noPk();
        }

        Money net = pokok.minus(d.totalPotongan()).minus(topupPokok).minus(topupBunga);

        summaryLines.removeAll();
        if (loanTypeCombo.getValue() == LoanType.JANGKA_PENDEK) {
            Money totalBunga = Money.of(bungaBln.rupiah() * tenor);
            summaryLines.add(
                    summaryRow("Pokok Pinjaman (Gross)", pokok.formatRupiah(), "var(--kop-text)", true),
                    summaryRow("Bunga / bln (" + bungaPct + "%)", bungaBln.formatRupiah(), "var(--kop-muted)", false),
                    summaryRow("Total Bunga (" + tenor + " bln)", totalBunga.formatRupiah(), "var(--kop-muted)", false),
                    summaryRow("Total Pelunasan (" + tenor + " bln)", pokok.plus(totalBunga).formatRupiah(), "var(--kop-text)", true),
                    new Hr(),
                    summaryRow("SWK (" + d.swkPersen() + "%)", "− " + d.potonganSwk().formatRupiah(), "var(--kop-text)", false),
                    summaryRow("Asuransi Pinj. Uang (" + d.asuransiPersen() + "%)", "− " + d.potonganAsuransi().formatRupiah(), "var(--kop-text)", false),
                    summaryRow("Administrasi Pinjaman (" + d.admPersen() + "%)", "− " + d.potonganAdm().formatRupiah(), "var(--kop-text)", false)
            );
        } else {
            summaryLines.add(
                    summaryRow("Pokok Pinjaman (Gross)", pokok.formatRupiah(), "var(--kop-text)", true),
                    summaryRow("Cicilan Pokok / bln (" + tenor + "X)", atb.formatRupiah(), "var(--kop-muted)", false),
                    summaryRow("Bunga / bln (" + bungaPct + "%)", bungaBln.formatRupiah(), "var(--kop-muted)", false),
                    new Hr(),
                    summaryRow("SWK (" + d.swkPersen() + "%)", "− " + d.potonganSwk().formatRupiah(), "var(--kop-text)", false),
                    summaryRow("Asuransi Pinj. Uang (" + d.asuransiPersen() + "%)", "− " + d.potonganAsuransi().formatRupiah(), "var(--kop-text)", false),
                    summaryRow("Administrasi Pinjaman (" + d.admPersen() + "%)", "− " + d.potonganAdm().formatRupiah(), "var(--kop-text)", false)
            );
        }
        summaryLines.add(summaryRow("Total Potongan (" + d.totalPersen() + "%)", "− " + d.totalPotongan().formatRupiah(), "var(--kop-warning)", true));

        if (topupPk != null) {
            summaryLines.add(new Hr());
            summaryLines.add(summaryRow("Pelunasan Pokok " + topupPk, "− " + topupPokok.formatRupiah(), "var(--kop-danger)", false));
            if (topupBunga.isPositive()) {
                summaryLines.add(summaryRow("Bunga Akhir " + topupPk, "− " + topupBunga.formatRupiah(), "var(--kop-danger)", false));
            }
        }

        netCashValue.setText(net.formatRupiah());
        netCashValue.getStyle().set("color", net.isNegative() ? "var(--kop-danger)" : "var(--kop-primary)");
    }

    private void handleSubmit(boolean realizeNow) {
        if (selectedMember == null) return;
        try {
            Long parentId = null;
            Money topupBunga = Money.ZERO;
            if (topupCheck != null && Boolean.TRUE.equals(topupCheck.getValue()) && topupLoanCombo.getValue() != null) {
                parentId = topupLoanCombo.getValue().id();
                topupBunga = Money.of(Math.round(nz(topupBungaField)));
            }
            String cashAcc = "Bank BRI".equals(cashMethodCombo.getValue())
                    ? AccountCode.BANK_BRI.code() : AccountCode.KAS_TUNAI.code();

            SubmitLoanCmd cmd = new SubmitLoanCmd(
                    selectedMember.id(),
                    loanTypeCombo.getValue(),
                    Money.of(Math.round(nz(pokokField))),
                    tanggalPicker.getValue(),
                    tenorField.getValue() == null ? 0 : tenorField.getValue(),
                    nz(bungaField),
                    nz(swkPctField),
                    nz(asuransiPctField),
                    0.0,
                    nz(admPctField),
                    parentId,
                    topupBunga,
                    cashAcc,
                    catatanField.getValue()
            );

            LoanApplication result = realizeNow
                    ? lendingService.submitAndRealizeImmediately(cmd, currentActor())
                    : lendingService.submitApplication(cmd, currentActor());

            String msg = realizeNow
                    ? "Pinjaman " + result.noPk() + " dicairkan! Bersih diterima: " + result.netCashHanded().formatRupiah()
                    : "Pengajuan " + result.noPk() + " masuk ke Antrean Persetujuan.";
            Notification.show(msg, 5500, Notification.Position.TOP_END)
                    .addThemeVariants(NotificationVariant.LUMO_SUCCESS);

            refreshPendingBadge();
            if (onDataChanged != null) onDataChanged.run();
            // Refresh member snapshot & active loans
            selectMemberForLoan(membershipService.getMemberDetail(selectedMember.id()));
            if (realizeNow) {
                openLoanThermalDialog(result);
            } else {
                openLoanApplicationFormDialog(result);
            }
        } catch (DomainException ex) {
            Notification.show(ex.getMessage(), 6000, Notification.Position.TOP_CENTER)
                    .addThemeVariants(NotificationVariant.LUMO_ERROR);
        }
    }

    // ==================== TAB 2: ANTREAN PERSETUJUAN ====================

    private Div buildAntreanPanel() {
        Div card = new Div();
        card.addClassName("kop-card");
        card.setWidthFull();

        H3 h = new H3("Antrean Persetujuan Pinjaman");
        h.getStyle().set("margin", "0 0 0.65rem 0").set("font-size", "1rem");

        pendingGrid.setWidthFull();
        pendingGrid.addThemeVariants(GridVariant.LUMO_COMPACT, GridVariant.LUMO_ROW_STRIPES, GridVariant.LUMO_NO_BORDER);
        pendingGrid.setHeight("380px");
        pendingGrid.addColumn(LoanApplication::noPk).setHeader("No. PK").setWidth("130px").setFlexGrow(0);
        pendingGrid.addColumn(l -> String.format("%03d", l.noAnggota())).setHeader("No. Agt").setWidth("80px").setFlexGrow(0);
        pendingGrid.addColumn(LoanApplication::memberNama).setHeader("Nama Anggota").setFlexGrow(1).setAutoWidth(true);
        pendingGrid.addColumn(l -> l.pokokAwal().formatRupiah()).setHeader("Pokok")
                .setTextAlign(ColumnTextAlign.END).setPartNameGenerator(l -> "tabular-nums").setWidth("135px").setFlexGrow(0);
        pendingGrid.addColumn(l -> l.tenorBulan() + "X").setHeader("Tenor").setWidth("68px").setFlexGrow(0);
        pendingGrid.addColumn(l -> l.deductions().potonganSwk().formatPlain() + " (" + l.deductions().swkPersen() + "%)")
                .setHeader("SWK").setTextAlign(ColumnTextAlign.END).setWidth("120px").setFlexGrow(0);
        pendingGrid.addColumn(l -> l.deductions().potonganAsuransi().formatPlain() + " (" + l.deductions().asuransiPersen() + "%)")
                .setHeader("Asuransi").setTextAlign(ColumnTextAlign.END).setWidth("125px").setFlexGrow(0);
        pendingGrid.addColumn(l -> l.deductions().potonganAdm().formatPlain() + " (" + l.deductions().admPersen() + "%)")
                .setHeader("Adm Pinj").setTextAlign(ColumnTextAlign.END).setWidth("125px").setFlexGrow(0);
        pendingGrid.addComponentColumn(l -> {
            Button formBtn = new Button("Formulir PDF", VaadinIcon.FILE_TEXT_O.create(), e -> openLoanApplicationFormDialog(l));
            formBtn.addThemeVariants(ButtonVariant.LUMO_SMALL, ButtonVariant.LUMO_TERTIARY);

            Button editBtn = new Button("Ubah Asuransi", e -> openEditAsuransiDialog(l));
            editBtn.addThemeVariants(ButtonVariant.LUMO_SMALL);

            Button accBtn = new Button("Setujui & Cairkan", e -> openApproveDialog(l));
            accBtn.addThemeVariants(ButtonVariant.LUMO_SMALL, ButtonVariant.LUMO_SUCCESS, ButtonVariant.LUMO_PRIMARY);
            accBtn.setEnabled(canApprove());

            Button tolBtn = new Button("Tolak", e -> openRejectDialog(l));
            tolBtn.addThemeVariants(ButtonVariant.LUMO_SMALL, ButtonVariant.LUMO_ERROR, ButtonVariant.LUMO_TERTIARY);
            tolBtn.setEnabled(canApprove());

            HorizontalLayout box = new HorizontalLayout(formBtn, editBtn, accBtn, tolBtn);
            box.setSpacing(false);
            box.getStyle().set("gap", "0.3rem");
            return box;
        }).setHeader("Aksi").setWidth("405px").setFlexGrow(0);

        card.add(h, pendingGrid, pendingPager);
        return card;
    }

    private void loadPending(int page, int pageSize) {
        PageResult<LoanApplication> res = lendingService.searchPage("", MemberSearchBy.NAMA, LoanStatus.MENUNGGU_ACC, page, pageSize);
        pendingGrid.setItems(res.items());
        pendingPager.update(res);
        pendingTabLabel.setText("Antrean Persetujuan (" + res.totalItems() + ")");
    }

    private void openEditAsuransiDialog(LoanApplication loan) {
        Dialog d = new Dialog();
        d.setHeaderTitle("Isi / Ubah Asuransi Pinjaman — " + loan.noPk());
        d.setWidth("480px");

        NumberField fSwk = pctField("SWK (%)", loan.deductions().swkPersen());
        NumberField fAsr = pctField("Asuransi Perlindungan Pinj. Uang (%)", loan.deductions().asuransiPersen());
        NumberField fAdm = pctField("Administrasi Pinjaman (%)", loan.deductions().admPersen());
        NumberField fTopupBunga = rupiahField("Bunga Pelunasan Top-Up (Rp)", loan.topupPayoffBunga().rupiah());
        fTopupBunga.setVisible(loan.parentTopupLoanId() != null);

        ComboBox<String> fCash = new ComboBox<>("Sumber Dana");
        fCash.setItems("Kas Tunai", "Bank BRI");
        fCash.setValue(AccountCode.BANK_BRI.code().equals(loan.cashAccountCode()) ? "Bank BRI" : "Kas Tunai");
        fCash.setWidthFull();

        TextArea fCatatan = new TextArea("Catatan");
        fCatatan.setValue(loan.catatan() == null ? "" : loan.catatan());
        fCatatan.setWidthFull();

        Div preview = new Div();
        preview.addClassName("kop-summary-box");
        Runnable upd = () -> {
            LoanDeductionBreakdown b = LoanDeductionBreakdown.fromPercentages(
                    loan.pokokAwal(), Math.max(0, nz(fSwk)), Math.max(0, nz(fAsr)),
                    0.0, Math.max(0, nz(fAdm))
            );
            Money tb = loan.parentTopupLoanId() != null ? Money.of(Math.max(0, Math.round(nz(fTopupBunga)))) : Money.ZERO;
            Money net = loan.pokokAwal().minus(b.totalPotongan()).minus(loan.topupPayoffPokok()).minus(tb);
            preview.removeAll();
            preview.add(
                    summaryRow("Total Potongan (" + b.totalPersen() + "%)", b.totalPotongan().formatRupiah(), "var(--kop-warning)", true),
                    summaryRow("Uang Diterima Bersih", net.formatRupiah(), net.isNegative() ? "var(--kop-danger)" : "var(--kop-primary)", true)
            );
        };
        for (NumberField nf : new NumberField[]{fSwk, fAsr, fAdm, fTopupBunga}) {
            nf.addValueChangeListener(e -> upd.run());
        }
        upd.run();

        VerticalLayout body = new VerticalLayout(
                equalRow(fSwk, fAsr),
                fAdm,
                fTopupBunga,
                fCash,
                fCatatan,
                preview
        );
        body.setPadding(false);
        body.setSpacing(true);
        d.add(body);

        Button cancel = new Button("Batal", e -> d.close());
        Button save = new Button("Simpan Asuransi", e -> {
            try {
                String cashAcc = "Bank BRI".equals(fCash.getValue()) ? AccountCode.BANK_BRI.code() : AccountCode.KAS_TUNAI.code();
                lendingService.updateAsuransiPinjaman(loan.id(), new UpdateAsuransiCmd(
                        nz(fSwk), nz(fAsr), 0.0, nz(fAdm),
                        Money.of(Math.round(nz(fTopupBunga))), cashAcc, fCatatan.getValue()
                ), currentActor());
                d.close();
                Notification.show("Asuransi pinjaman " + loan.noPk() + " diperbarui.", 3500, Notification.Position.TOP_END)
                        .addThemeVariants(NotificationVariant.LUMO_SUCCESS);
                loadPending(pendingPager.getCurrentPage(), pendingPager.getPageSize());
            } catch (DomainException ex) {
                Notification.show(ex.getMessage(), 5000, Notification.Position.TOP_CENTER)
                        .addThemeVariants(NotificationVariant.LUMO_ERROR);
            }
        });
        save.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        d.getFooter().add(cancel, save);
        d.open();
    }

    private void openApproveDialog(LoanApplication loan) {
        Dialog d = new Dialog();
        d.setHeaderTitle("Setujui & Cairkan Pinjaman — " + loan.noPk());
        d.setWidth("440px");

        DatePicker realDate = new DatePicker("Tanggal Realisasi");
        realDate.setValue(LocalDate.now());
        realDate.setWidthFull();

        ComboBox<String> cash = new ComboBox<>("Sumber Dana");
        cash.setItems("Kas Tunai", "Bank BRI");
        cash.setValue(AccountCode.BANK_BRI.code().equals(loan.cashAccountCode()) ? "Bank BRI" : "Kas Tunai");
        cash.setWidthFull();

        NumberField fAsr = pctField("Asuransi Perlindungan Pinj. Uang (%)", loan.deductions().asuransiPersen());
        fAsr.setWidthFull();
        Div fAsrHelper = new Div("Diisi bebas oleh Bendahara (mis. 1, 1.5, 2, 3, 4%)");
        fAsrHelper.getStyle().set("font-size", "0.72rem").set("color", "var(--kop-muted)");

        Div info = new Div();
        info.addClassName("kop-summary-box");
        Runnable updApproveInfo = () -> {
            LoanDeductionBreakdown b = LoanDeductionBreakdown.fromPercentages(
                    loan.pokokAwal(),
                    loan.deductions().swkPersen(),
                    Math.max(0, nz(fAsr)),
                    loan.deductions().sukarelaPersen(),
                    loan.deductions().admPersen()
            );
            Money net = loan.pokokAwal().minus(b.totalPotongan())
                    .minus(loan.topupPayoffPokok() == null ? Money.ZERO : loan.topupPayoffPokok())
                    .minus(loan.topupPayoffBunga() == null ? Money.ZERO : loan.topupPayoffBunga());
            info.removeAll();
            info.add(
                    summaryRow("Anggota", loan.memberNama(), "var(--kop-text)", true),
                    summaryRow("Pokok Gross", loan.pokokAwal().formatRupiah(), "var(--kop-text)", false),
                    summaryRow("Asuransi Pinj. Uang (" + b.asuransiPersen() + "%)", "− " + b.potonganAsuransi().formatRupiah(), "var(--kop-text)", false),
                    summaryRow("Total Potongan", "− " + b.totalPotongan().formatRupiah(), "var(--kop-warning)", false),
                    summaryRow("Uang Diterima Bersih", net.formatRupiah(), net.isNegative() ? "var(--kop-danger)" : "var(--kop-primary)", true)
            );
        };
        fAsr.addValueChangeListener(e -> updApproveInfo.run());
        updApproveInfo.run();

        VerticalLayout body = new VerticalLayout(fAsr, fAsrHelper, info, realDate, cash);
        body.setPadding(false);
        body.setSpacing(true);
        d.add(body);

        Button cancel = new Button("Batal", e -> d.close());
        Button ok = new Button("Ya, Cairkan Sekarang", e -> {
            try {
                String cashAcc = "Bank BRI".equals(cash.getValue()) ? AccountCode.BANK_BRI.code() : AccountCode.KAS_TUNAI.code();
                LoanApplication realized = lendingService.approveAndRealize(new ApproveRealizeCmd(
                        loan.id(), realDate.getValue(), cashAcc,
                        null, nz(fAsr), null, null, null, null
                ), currentActor());
                d.close();
                Notification.show("Pinjaman " + realized.noPk() + " berhasil dicairkan!", 4500, Notification.Position.TOP_END)
                        .addThemeVariants(NotificationVariant.LUMO_SUCCESS);
                loadPending(1, pendingPager.getPageSize());
                refreshPendingBadge();
                openLoanThermalDialog(realized);
            } catch (DomainException ex) {
                Notification.show(ex.getMessage(), 5000, Notification.Position.TOP_CENTER)
                        .addThemeVariants(NotificationVariant.LUMO_ERROR);
            }
        });
        ok.addThemeVariants(ButtonVariant.LUMO_SUCCESS, ButtonVariant.LUMO_PRIMARY);
        d.getFooter().add(cancel, ok);
        d.open();
    }

    private void openRejectDialog(LoanApplication loan) {
        Dialog d = new Dialog();
        d.setHeaderTitle("Tolak Pengajuan — " + loan.noPk());
        d.setWidth("400px");

        TextArea reason = new TextArea("Alasan Penolakan");
        reason.setPlaceholder("Mis. Sisa pinjaman lama terlalu tinggi");
        reason.setWidthFull();
        d.add(reason);

        Button cancel = new Button("Batal", e -> d.close());
        Button reject = new Button("Ya, Tolak", e -> {
            try {
                lendingService.rejectApplication(loan.id(), reason.getValue(), currentActor());
                d.close();
                Notification.show("Pengajuan " + loan.noPk() + " ditolak.", 3500, Notification.Position.TOP_END);
                loadPending(1, pendingPager.getPageSize());
                refreshPendingBadge();
            } catch (DomainException ex) {
                Notification.show(ex.getMessage(), 5000, Notification.Position.TOP_CENTER)
                        .addThemeVariants(NotificationVariant.LUMO_ERROR);
            }
        });
        reject.addThemeVariants(ButtonVariant.LUMO_ERROR, ButtonVariant.LUMO_PRIMARY);
        d.getFooter().add(cancel, reject);
        d.open();
    }

    // ==================== TAB 3: DAFTAR PINJAMAN ====================

    private Div buildDaftarPanel() {
        Div card = new Div();
        card.addClassName("kop-card");
        card.setWidthFull();

        listSearchBy.setItems(MemberSearchBy.values());
        listSearchBy.setItemLabelGenerator(MemberSearchBy::label);
        listSearchBy.setValue(MemberSearchBy.NAMA);
        listSearchBy.setWidth("145px");

        listSearchField.setPlaceholder("Cari nama anggota / No. PK...");
        listSearchField.setPrefixComponent(VaadinIcon.SEARCH.create());
        listSearchField.setClearButtonVisible(true);
        listSearchField.setWidth("260px");
        listSearchField.setValueChangeMode(ValueChangeMode.EAGER);
        listSearchField.setValueChangeTimeout(250);

        listStatusFilter.setItems("Semua", "Berjalan", "Menunggu ACC", "Lunas", "Ditolak");
        listStatusFilter.setValue("Semua");
        listStatusFilter.setWidth("155px");

        Runnable reload = () -> loadList(1, listPager.getPageSize());
        listSearchBy.addValueChangeListener(e -> reload.run());
        listSearchField.addValueChangeListener(e -> reload.run());
        listStatusFilter.addValueChangeListener(e -> reload.run());

        HorizontalLayout bar = new HorizontalLayout(listSearchBy, listSearchField, listStatusFilter);
        bar.setWidthFull();
        bar.setAlignItems(Alignment.CENTER);
        bar.getStyle().set("flex-wrap", "wrap").set("margin-bottom", "0.75rem");

        listGrid.setWidthFull();
        listGrid.addThemeVariants(GridVariant.LUMO_COMPACT, GridVariant.LUMO_ROW_STRIPES, GridVariant.LUMO_NO_BORDER);
        listGrid.setHeight("440px");
        listGrid.addColumn(LoanApplication::noPk).setHeader("No. PK").setWidth("130px").setFlexGrow(0);
        listGrid.addColumn(l -> String.format("%03d", l.noAnggota())).setHeader("No. Agt").setWidth("75px").setFlexGrow(0);
        listGrid.addColumn(LoanApplication::memberNama).setHeader("Nama Anggota").setFlexGrow(1).setAutoWidth(true);
        listGrid.addColumn(l -> l.pokokAwal().formatPlain()).setHeader("Pokok")
                .setTextAlign(ColumnTextAlign.END).setPartNameGenerator(l -> "tabular-nums").setWidth("115px").setFlexGrow(0);
        listGrid.addColumn(l -> l.tenorBulan() + "X").setHeader("Tenor").setWidth("65px").setFlexGrow(0);
        listGrid.addColumn(l -> l.deductions().potonganSwk().formatPlain()).setHeader("SWK")
                .setTextAlign(ColumnTextAlign.END).setWidth("95px").setFlexGrow(0);
        listGrid.addColumn(l -> l.deductions().potonganAsuransi().formatPlain()).setHeader("Asuransi")
                .setTextAlign(ColumnTextAlign.END).setWidth("95px").setFlexGrow(0);
        listGrid.addColumn(l -> l.deductions().potonganAdm().formatPlain()).setHeader("Adm Pinj")
                .setTextAlign(ColumnTextAlign.END).setWidth("95px").setFlexGrow(0);
        listGrid.addColumn(l -> l.sisaPokok().formatPlain()).setHeader("Sisa Pokok")
                .setTextAlign(ColumnTextAlign.END).setPartNameGenerator(l -> "tabular-nums").setWidth("115px").setFlexGrow(0);
        listGrid.addComponentColumn(l -> {
            Span b = new Span(l.status().label());
            String cls = switch (l.status()) {
                case BERJALAN -> "kop-badge-ok";
                case MENUNGGU_ACC -> "kop-badge-warn";
                case DITOLAK -> "kop-badge-err";
                default -> "kop-badge-ok";
            };
            b.addClassName(cls);
            return b;
        }).setHeader("Status").setWidth("120px").setFlexGrow(0);
        listGrid.addComponentColumn(l -> {
            Button detailBtn = new Button("Detail", e -> openDetailDialog(l));
            detailBtn.addThemeVariants(ButtonVariant.LUMO_SMALL, ButtonVariant.LUMO_TERTIARY);

            Button formBtn = new Button("Formulir", VaadinIcon.FILE_TEXT_O.create(), e -> openLoanApplicationFormDialog(l));
            formBtn.addThemeVariants(ButtonVariant.LUMO_SMALL, ButtonVariant.LUMO_TERTIARY);

            Button strukBtn = new Button("Struk", VaadinIcon.PRINT.create(), e ->
                    openLoanThermalDialog(l));
            strukBtn.addThemeVariants(ButtonVariant.LUMO_SMALL, ButtonVariant.LUMO_TERTIARY);
            strukBtn.setEnabled(l.status() == LoanStatus.BERJALAN || l.status() == LoanStatus.LUNAS);

            HorizontalLayout acts = new HorizontalLayout(detailBtn, formBtn, strukBtn);
            acts.setSpacing(false);
            acts.getStyle().set("gap", "0.2rem");
            return acts;
        }).setHeader("Aksi").setWidth("245px").setFlexGrow(0);

        card.add(bar, listGrid, listPager);
        return card;
    }

    private void loadList(int page, int pageSize) {
        LoanStatus filter = switch (listStatusFilter.getValue() == null ? "Semua" : listStatusFilter.getValue()) {
            case "Berjalan" -> LoanStatus.BERJALAN;
            case "Menunggu ACC" -> LoanStatus.MENUNGGU_ACC;
            case "Lunas" -> LoanStatus.LUNAS;
            case "Ditolak" -> LoanStatus.DITOLAK;
            default -> null;
        };
        MemberSearchBy mode = listSearchBy.getValue() == null ? MemberSearchBy.NAMA : listSearchBy.getValue();
        PageResult<LoanApplication> res = lendingService.searchPage(listSearchField.getValue(), mode, filter, page, pageSize);
        listGrid.setItems(res.items());
        listPager.update(res);
    }

    private void openDetailDialog(LoanApplication l) {
        Dialog d = new Dialog();
        d.setHeaderTitle("Detail Pinjaman — " + l.noPk());
        d.setWidth("440px");

        Div box = new Div();
        box.addClassName("kop-summary-box");
        box.add(
                summaryRow("Anggota", "#" + String.format("%03d", l.noAnggota()) + " " + l.memberNama(), "var(--kop-text)", true),
                summaryRow("Jenis / Tenor", l.loanType().label() + " • " + l.tenorBulan() + "X (" + l.sukuBungaPersen() + "%)", "var(--kop-text)", false),
                summaryRow("Status", l.status().label(), "var(--kop-primary)", true),
                summaryRow("Pokok Awal", l.pokokAwal().formatRupiah(), "var(--kop-text)", false),
                summaryRow("Sisa Pokok", l.sisaPokok().formatRupiah(), "var(--kop-warning)", true),
                new Hr(),
                summaryRow("SWK (" + l.deductions().swkPersen() + "%)", l.deductions().potonganSwk().formatRupiah(), "var(--kop-text)", false),
                summaryRow("Asuransi Pinj. Uang (" + l.deductions().asuransiPersen() + "%)", l.deductions().potonganAsuransi().formatRupiah(), "var(--kop-text)", false),
                summaryRow("Administrasi Pinjaman (" + l.deductions().admPersen() + "%)", l.deductions().potonganAdm().formatRupiah(), "var(--kop-text)", false),
                summaryRow("Uang Diterima Bersih", l.netCashHanded().formatRupiah(), "var(--kop-primary)", true)
        );
        d.add(box);

        Button formBtn = new Button("Formulir Permohonan (PDF)", VaadinIcon.FILE_TEXT_O.create(), e ->
                openLoanApplicationFormDialog(l));

        Button strukBtn = new Button("Cetak Struk 80mm", VaadinIcon.PRINT.create(), e ->
                openLoanThermalDialog(l));
        strukBtn.setEnabled(l.status() == LoanStatus.BERJALAN || l.status() == LoanStatus.LUNAS);

        Button loketBtn = new Button("Buka di Loket Harian", VaadinIcon.MONEY_DEPOSIT.create(), e -> {
            d.close();
            if (onOpenLoket != null) {
                onOpenLoket.accept(l.noAnggota());
            } else {
                UI.getCurrent().navigate(LoketAnggotaView.class, QueryParameters.of("no", String.valueOf(l.noAnggota())));
            }
        });
        loketBtn.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        Button close = new Button("Tutup", e -> d.close());
        d.getFooter().add(formBtn, strukBtn, loketBtn, close);
        d.open();
    }

    // ==================== HELPERS ====================

    private void openLoanApplicationFormDialog(LoanApplication loan) {
        Member member = membershipService.getMemberDetail(loan.memberId());
        new LoanApplicationFormDialog(
                loan,
                member,
                membershipService,
                pdfWriter,
                () -> {
                    if (selectedMember != null && selectedMember.id().equals(loan.memberId())) {
                        selectedMember = membershipService.getMemberDetail(loan.memberId());
                    }
                }
        ).open();
    }

    private void openLoanThermalDialog(LoanApplication loan) {
        new ThermalReceiptDialog(
                thermalPrinterService.fromLoanDisbursement(loan),
                List.of(thermalPrinterService.fromLoanDisbursementKk(loan)),
                DefaultSlipTab.KK,
                thermalPrinterService,
                pdfWriter
        ).open();
    }

    private void refreshPendingBadge() {
        long count = lendingService.countPendingApproval();
        pendingTabLabel.setText("Antrean Persetujuan (" + count + ")");
        if (onDataChanged != null) onDataChanged.run();
    }

    private boolean canApprove() {
        var maybe = authContext.getAuthenticatedUser(UserDetails.class);
        if (maybe.isEmpty()) return false;
        AppUser u = userRepository.findByUsername(maybe.get().getUsername()).orElse(null);
        return u != null && (u.role() == UserRole.BENDAHARA || u.role() == UserRole.KETUA);
    }

    private String currentActor() {
        return authContext.getAuthenticatedUser(UserDetails.class)
                .map(UserDetails::getUsername).orElse("system");
    }

    private HorizontalLayout equalRow(com.vaadin.flow.component.Component a, com.vaadin.flow.component.Component b) {
        HorizontalLayout row = new HorizontalLayout(a, b);
        row.setWidthFull();
        row.setSpacing(true);
        row.setFlexGrow(1, a, b);
        return row;
    }

    private Div wrapFieldWithHint(NumberField field, Span hint) {
        field.setWidthFull();
        field.getStyle().set("min-width", "0");
        Div wrap = new Div(field, hint);
        wrap.setWidthFull();
        wrap.getStyle().set("min-width", "0");
        return wrap;
    }

    private Span amountHint() {
        Span s = new Span("= Rp 0");
        s.getStyle().set("display", "block").set("font-size", "0.75rem").set("font-weight", "600")
                .set("color", "var(--kop-primary)").set("margin-top", "0.18rem")
                .set("font-variant-numeric", "tabular-nums");
        return s;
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

    private Div summaryRow(String label, String value, String color, boolean bold) {
        Div row = new Div();
        row.getStyle().set("display", "flex").set("justify-content", "space-between").set("gap", "0.75rem")
                .set("font-size", bold ? "0.84rem" : "0.8rem").set("padding", "0.22rem 0");
        Span l = new Span(label);
        l.getStyle().set("color", bold ? "var(--kop-text)" : "var(--kop-muted)");
        if (bold) l.getStyle().set("font-weight", "600");
        Span v = new Span(value);
        v.getStyle().set("font-weight", bold ? "700" : "600").set("color", color)
                .set("font-variant-numeric", "tabular-nums").set("white-space", "nowrap");
        row.add(l, v);
        return row;
    }

    private NumberField rupiahField(String label, long initial) {
        NumberField f = new NumberField(label);
        f.setValue((double) initial);
        f.setMin(0);
        f.setStep(100_000);
        f.setValueChangeMode(ValueChangeMode.EAGER);
        f.setValueChangeTimeout(200);
        return f;
    }

    private NumberField pctField(String label, double initial) {
        NumberField f = new NumberField(label);
        f.setValue(initial);
        f.setMin(0);
        f.setStep(0.1);
        f.setSuffixComponent(new Span("%"));
        f.setValueChangeMode(ValueChangeMode.EAGER);
        f.setValueChangeTimeout(200);
        return f;
    }

    private double nz(NumberField f) {
        return f == null || f.getValue() == null ? 0.0 : f.getValue();
    }
}
