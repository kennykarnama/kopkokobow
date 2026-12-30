package id.kopds.kopkokobow.ui.anggota;

import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.checkbox.Checkbox;
import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.component.datepicker.DatePicker;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.formlayout.FormLayout;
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
import com.vaadin.flow.component.textfield.IntegerField;
import com.vaadin.flow.component.textfield.NumberField;
import com.vaadin.flow.component.textfield.TextArea;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.component.upload.Upload;
import com.vaadin.flow.data.value.ValueChangeMode;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.router.BeforeEnterEvent;
import com.vaadin.flow.router.BeforeEnterObserver;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.QueryParameters;
import com.vaadin.flow.router.Route;
import com.vaadin.flow.server.streams.UploadHandler;
import com.vaadin.flow.server.streams.UploadMetadata;
import id.kopds.kopkokobow.ui.loket.LoketAnggotaView;
import id.kopds.kopkokobow.ui.pinjaman.PinjamanView;
import com.vaadin.flow.spring.security.AuthenticationContext;
import id.kopds.kopkokobow.accounting.domain.AccountCode;
import id.kopds.kopkokobow.membership.application.MembershipService;
import id.kopds.kopkokobow.membership.application.MembershipService.DeathClaimCmd;
import id.kopds.kopkokobow.membership.application.MembershipService.MemberActionResult;
import id.kopds.kopkokobow.membership.application.MembershipService.NextMemberNumbers;
import id.kopds.kopkokobow.membership.application.MembershipService.RegisterMemberCmd;
import id.kopds.kopkokobow.membership.application.MembershipService.ResignMemberCmd;
import id.kopds.kopkokobow.membership.application.MembershipService.WithdrawSukarelaCmd;
import id.kopds.kopkokobow.membership.domain.Member;
import id.kopds.kopkokobow.membership.domain.MemberExitInvoiceData;
import id.kopds.kopkokobow.membership.domain.MemberJournalItem;
import id.kopds.kopkokobow.membership.domain.MemberStatus;
import id.kopds.kopkokobow.reporting.application.DashboardSummaryQueryService.MemberSearchBy;
import id.kopds.kopkokobow.reporting.infrastructure.PdfReportWriter;
import id.kopds.kopkokobow.reporting.infrastructure.ThermalPrinterService;
import id.kopds.kopkokobow.settings.application.PolicySettingsService;
import id.kopds.kopkokobow.settings.domain.KoperasiPolicy;
import id.kopds.kopkokobow.shared.application.ProfilePhotoService;
import id.kopds.kopkokobow.shared.domain.DomainException;
import id.kopds.kopkokobow.shared.domain.Money;
import id.kopds.kopkokobow.shared.domain.PageResult;
import id.kopds.kopkokobow.shared.domain.ProfilePhoto.OwnerType;
import id.kopds.kopkokobow.ui.components.MemberExitInvoiceDialog;
import id.kopds.kopkokobow.ui.components.PaginationBar;
import id.kopds.kopkokobow.ui.components.ProfileAvatar;
import id.kopds.kopkokobow.ui.components.ProfilePhotoDialog;
import id.kopds.kopkokobow.ui.layout.MainLayout;
import jakarta.annotation.security.PermitAll;
import org.springframework.security.core.userdetails.UserDetails;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.function.IntConsumer;

@Route(value = "anggota", layout = MainLayout.class)
@PageTitle("Anggota | Koperasi DHS")
@PermitAll
public class AnggotaView extends VerticalLayout implements BeforeEnterObserver {

    private final transient MembershipService membershipService;
    private final transient PolicySettingsService policyService;
    private final transient PdfReportWriter pdfWriter;
    private final transient ThermalPrinterService thermalPrinterService;
    private final transient ProfilePhotoService profilePhotoService;
    private final transient AuthenticationContext authContext;

    private final ComboBox<MemberSearchBy> searchBy = new ComboBox<>();
    private final TextField searchField = new TextField();
    private final ComboBox<String> statusFilter = new ComboBox<>();
    private final Grid<Member> listGrid = new Grid<>();
    private final PaginationBar pager;
    private final Div detailPane = new Div();

    private Member selectedMember;
    private IntConsumer onOpenLoket;
    private IntConsumer onOpenPinjaman;
    private Runnable onDataChanged;

    public AnggotaView(
            MembershipService membershipService,
            PolicySettingsService policyService,
            PdfReportWriter pdfWriter,
            ThermalPrinterService thermalPrinterService,
            ProfilePhotoService profilePhotoService,
            AuthenticationContext authContext
    ) {
        this.membershipService = membershipService;
        this.policyService = policyService;
        this.pdfWriter = pdfWriter;
        this.thermalPrinterService = thermalPrinterService;
        this.profilePhotoService = profilePhotoService;
        this.authContext = authContext;

        addClassName("kop-page");
        setSpacing(true);
        setPadding(false);

        this.pager = new PaginationBar((page, pageSize) -> loadList(page, pageSize));

        add(buildToolbar());

        Div split = new Div();
        split.addClassName("kop-split-anggota");
        split.add(buildLeftListCard(), detailPane);
        add(split);

        loadList(1, pager.getPageSize());
        renderEmptyDetail();
    }

    public void enableEmbeddedMode(IntConsumer onOpenLoket, IntConsumer onOpenPinjaman, Runnable onDataChanged) {
        this.onOpenLoket = onOpenLoket;
        this.onOpenPinjaman = onOpenPinjaman;
        this.onDataChanged = onDataChanged;
        removeClassName("kop-page");
    }

    @Override
    public void beforeEnter(BeforeEnterEvent event) {
        List<String> noParams = event.getLocation().getQueryParameters().getParameters().get("no");
        if (noParams != null && !noParams.isEmpty()) {
            String raw = noParams.getFirst().trim();
            if (raw.matches("\\d+")) {
                membershipService.findByNoAnggota(Integer.parseInt(raw)).ifPresent(m -> {
                    searchBy.setValue(MemberSearchBy.NO_ANGGOTA);
                    searchField.setValue(raw);
                    statusFilter.setValue("Semua");
                    selectMember(m.id());
                });
            }
        }
    }

    private Div buildToolbar() {
        Div bar = new Div();
        bar.addClassName("kop-card");
        bar.setWidthFull();
        bar.getStyle().set("padding", "0.9rem 1.15rem");

        searchBy.setItems(MemberSearchBy.values());
        searchBy.setItemLabelGenerator(MemberSearchBy::label);
        searchBy.setValue(MemberSearchBy.NAMA);
        searchBy.setWidth("145px");

        searchField.setPlaceholder("Ketik nama anggota...");
        searchField.setPrefixComponent(VaadinIcon.SEARCH.create());
        searchField.setClearButtonVisible(true);
        searchField.setWidth("270px");
        searchField.setValueChangeMode(ValueChangeMode.EAGER);
        searchField.setValueChangeTimeout(200);

        statusFilter.setItems("Semua", "Aktif", "Keluar", "Meninggal");
        statusFilter.setValue("Semua");
        statusFilter.setWidth("140px");

        searchBy.addValueChangeListener(e -> {
            MemberSearchBy mode = e.getValue() == null ? MemberSearchBy.NAMA : e.getValue();
            searchField.setPlaceholder(switch (mode) {
                case NO_URUT -> "No. Urut persis (mis. 1)...";
                case NO_ANGGOTA -> "No. Anggota persis (mis. 001)...";
                case NAMA -> "Ketik nama anggota...";
            });
            pager.resetToFirstPage();
        });
        searchField.addValueChangeListener(e -> pager.resetToFirstPage());
        statusFilter.addValueChangeListener(e -> pager.resetToFirstPage());

        Button registerBtn = new Button("Daftar Anggota Baru", VaadinIcon.PLUS.create(), e -> openRegisterDialog());
        registerBtn.addThemeVariants(ButtonVariant.LUMO_PRIMARY);

        HorizontalLayout left = new HorizontalLayout(searchBy, searchField, statusFilter);
        left.setAlignItems(Alignment.CENTER);
        left.setSpacing(true);

        HorizontalLayout row = new HorizontalLayout(left, registerBtn);
        row.setWidthFull();
        row.setAlignItems(Alignment.CENTER);
        row.expand(left);
        bar.add(row);
        return bar;
    }

    private Div buildLeftListCard() {
        Div card = new Div();
        card.addClassName("kop-card");
        card.setWidthFull();

        listGrid.addThemeVariants(GridVariant.LUMO_ROW_STRIPES, GridVariant.LUMO_NO_BORDER, GridVariant.LUMO_COMPACT);
        listGrid.setHeight("540px");
        listGrid.addColumn(m -> m.noUrut() == null ? "-" : String.valueOf(m.noUrut()))
                .setHeader("Urut").setWidth("64px").setFlexGrow(0);
        listGrid.addColumn(m -> m.noAnggota().formatted())
                .setHeader("No. Agt").setWidth("76px").setFlexGrow(0);
        listGrid.addComponentColumn(m -> {
                    HorizontalLayout cell = new HorizontalLayout(ProfileAvatar.forMember(m, 30), new Span(m.nama()));
                    cell.setAlignItems(Alignment.CENTER);
                    cell.setPadding(false);
                    cell.setSpacing(false);
                    cell.getStyle().set("gap", "0.5rem");
                    return cell;
                })
                .setHeader("Nama Anggota").setFlexGrow(1);
        listGrid.addColumn(m -> m.savings().totalAll().formatPlain())
                .setHeader("Simpanan (Rp)")
                .setTextAlign(ColumnTextAlign.END)
                .setPartNameGenerator(m -> "tabular-nums")
                .setWidth("125px").setFlexGrow(0);
        listGrid.addComponentColumn(this::statusBadge)
                .setHeader("Status").setWidth("96px").setFlexGrow(0);

        listGrid.addSelectionListener(e -> e.getFirstSelectedItem().ifPresent(m -> selectMember(m.id())));

        card.add(listGrid, pager);
        return card;
    }

    private void loadList(int page, int pageSize) {
        MemberSearchBy mode = searchBy.getValue() == null ? MemberSearchBy.NAMA : searchBy.getValue();
        MemberStatus status = switch (statusFilter.getValue() == null ? "Semua" : statusFilter.getValue()) {
            case "Aktif" -> MemberStatus.AKTIF;
            case "Keluar" -> MemberStatus.KELUAR;
            case "Meninggal" -> MemberStatus.MENINGGAL;
            default -> null;
        };
        PageResult<Member> res = membershipService.searchMembers(searchField.getValue(), mode, status, page, pageSize);
        listGrid.setItems(res.items());
        pager.update(res);
    }

    private void selectMember(Long memberId) {
        this.selectedMember = membershipService.getMemberDetail(memberId);
        renderDetail(selectedMember);
    }

    private void renderEmptyDetail() {
        detailPane.removeAll();
        Div card = new Div();
        card.addClassName("kop-card");
        card.getStyle().set("text-align", "center").set("padding", "3rem 1.5rem");
        H3 h = new H3("Pilih salah satu anggota di daftar kiri");
        h.getStyle().set("margin", "0 0 0.4rem 0").set("color", "var(--kop-text)");
        Paragraph p = new Paragraph("Anda dapat melihat rincian simpanan, sisa pinjaman, riwayat transaksi, menarik Simpanan Sukarela, memproses anggota keluar, atau mencatat klaim meninggal.");
        p.getStyle().set("color", "var(--kop-muted)").set("max-width", "420px").set("margin", "0 auto");
        card.add(h, p);
        detailPane.add(card);
    }

    private void renderDetail(Member m) {
        detailPane.removeAll();
        Div card = new Div();
        card.addClassName("kop-card");
        card.setWidthFull();

        // Header
        HorizontalLayout hdr = new HorizontalLayout();
        hdr.setWidthFull();
        hdr.setAlignItems(Alignment.CENTER);
        hdr.getStyle().set("gap", "0.9rem");

        ProfileAvatar detailAvatar = ProfileAvatar.forMember(m, 64);
        detailAvatar.getStyle().set("cursor", "pointer");
        detailAvatar.getElement().setAttribute("title", "Klik untuk ubah foto profil");
        detailAvatar.getElement().addEventListener("click", e -> openPhotoDialog(m));

        Div titleWrap = new Div();
        Div metaRow = new Div();
        metaRow.getStyle().set("display", "flex").set("align-items", "center").set("gap", "0.5rem").set("margin-bottom", "0.25rem");
        Span idChip = new Span("#" + m.noAnggota().formatted() + (m.noUrut() != null ? " • Urut " + m.noUrut() : ""));
        idChip.getStyle().set("font-size", "0.78rem").set("font-weight", "600").set("color", "var(--kop-primary)");
        metaRow.add(idChip, statusBadge(m));

        H3 nameEl = new H3(m.nama());
        nameEl.getStyle().set("margin", "0").set("font-size", "1.25rem");
        String joinText = m.tglGabung() == null ? "-" : m.tglGabung().toString();
        String exitText = m.tglKeluar() == null ? "" : " • Non-aktif: " + m.tglKeluar();
        Div subMeta = new Div("Bergabung: " + joinText + exitText);
        subMeta.getStyle().set("font-size", "0.8rem").set("color", "var(--kop-muted)").set("margin-top", "0.15rem");
        String phoneText = (m.noHp() == null || m.noHp().isBlank()) ? "-" : m.noHp();
        String addrText = (m.tempatTinggal() == null || m.tempatTinggal().isBlank()) ? "-" : m.tempatTinggal();
        Div contactMeta = new Div("No. HP: " + phoneText + " • Tempat Tinggal: " + addrText);
        contactMeta.getStyle().set("font-size", "0.8rem").set("color", "var(--kop-muted)").set("margin-top", "0.15rem");
        titleWrap.add(metaRow, nameEl, subMeta, contactMeta);

        String jobText = (m.pekerjaan() == null || m.pekerjaan().isBlank()) ? null : m.pekerjaan();
        String genderText = (m.jenisKelamin() == null || m.jenisKelamin().isBlank()) ? null : m.jenisKelamin();
        if (jobText != null || genderText != null) {
            StringBuilder extra = new StringBuilder();
            if (jobText != null) extra.append("Pekerjaan: ").append(jobText);
            if (genderText != null) {
                if (!extra.isEmpty()) extra.append(" • ");
                extra.append("Jenis Kelamin: ").append(genderText);
            }
            Div extraMeta = new Div(extra.toString());
            extraMeta.getStyle().set("font-size", "0.8rem").set("color", "var(--kop-muted)").set("margin-top", "0.15rem");
            titleWrap.add(extraMeta);
        }

        if (m.catatan() != null && !m.catatan().isBlank()) {
            Div noteEl = new Div("Catatan: " + m.catatan());
            noteEl.getStyle().set("font-size", "0.78rem").set("color", "#475569").set("margin-top", "0.25rem");
            titleWrap.add(noteEl);
        }

        hdr.add(detailAvatar, titleWrap);
        hdr.expand(titleWrap);

        // Action Buttons
        boolean isActive = m.status() == MemberStatus.AKTIF;
        Button loketBtn = new Button("Terima Bayar di Loket", VaadinIcon.MONEY_DEPOSIT.create(), e -> {
            int no = m.noAnggota().value();
            if (onOpenLoket != null) {
                onOpenLoket.accept(no);
            } else {
                UI.getCurrent().navigate(LoketAnggotaView.class, QueryParameters.of("no", String.valueOf(no)));
            }
        });
        loketBtn.addThemeVariants(ButtonVariant.LUMO_SMALL, ButtonVariant.LUMO_SUCCESS, ButtonVariant.LUMO_PRIMARY);
        loketBtn.setEnabled(isActive);

        Button pinjamanBtn = new Button("+ Ajukan Pinjaman", VaadinIcon.PLUS_CIRCLE.create(), e -> {
            int no = m.noAnggota().value();
            if (onOpenPinjaman != null) {
                onOpenPinjaman.accept(no);
            } else {
                UI.getCurrent().navigate(PinjamanView.class, QueryParameters.of("no", String.valueOf(no)));
            }
        });
        pinjamanBtn.addThemeVariants(ButtonVariant.LUMO_SMALL, ButtonVariant.LUMO_PRIMARY);
        pinjamanBtn.setEnabled(isActive);

        Button editBtn = new Button("Edit Profil", VaadinIcon.EDIT.create(), e -> openEditDialog(m));
        editBtn.addThemeVariants(ButtonVariant.LUMO_SMALL);

        Button photoBtn = new Button("Foto Profil", VaadinIcon.CAMERA.create(), e -> openPhotoDialog(m));
        photoBtn.addThemeVariants(ButtonVariant.LUMO_SMALL);

        Button tarikBtn = new Button("Tarik Sukarela", VaadinIcon.MONEY_WITHDRAW.create(), e -> openWithdrawDialog(m));
        tarikBtn.addThemeVariants(ButtonVariant.LUMO_SMALL, ButtonVariant.LUMO_PRIMARY);
        tarikBtn.setEnabled(isActive);

        Button keluarBtn = new Button("Anggota Keluar", VaadinIcon.EXIT.create(), e -> openResignDialog(m));
        keluarBtn.addThemeVariants(ButtonVariant.LUMO_SMALL, ButtonVariant.LUMO_CONTRAST);
        keluarBtn.setEnabled(isActive);

        Button klaimBtn = new Button("Klaim Meninggal", VaadinIcon.HEART_O.create(), e -> openDeathClaimDialog(m));
        klaimBtn.addThemeVariants(ButtonVariant.LUMO_SMALL, ButtonVariant.LUMO_ERROR);
        klaimBtn.setEnabled(isActive);

        HorizontalLayout actions = new HorizontalLayout(loketBtn, pinjamanBtn, editBtn, photoBtn, tarikBtn, keluarBtn, klaimBtn);
        if (m.status() == MemberStatus.KELUAR) {
            Button buktiKeluarBtn = new Button("Bukti Keluar (PDF / Struk)", VaadinIcon.PRINT.create(),
                    e -> openExitInvoiceDialog(m.id()));
            buktiKeluarBtn.addThemeVariants(ButtonVariant.LUMO_SMALL, ButtonVariant.LUMO_PRIMARY);
            actions.add(buktiKeluarBtn);
        }
        actions.getStyle().set("flex-wrap", "wrap").set("margin", "0.9rem 0");

        // Savings 5 Mini Cards
        Div miniGrid = new Div();
        miniGrid.addClassName("kop-mini-grid");
        miniGrid.add(
                miniCard("Simpanan Pokok", m.savings().simpananPokok().formatRupiah()),
                miniCard("Simpanan Wajib", m.savings().simpananWajib().formatRupiah()),
                miniCard("SWK", m.savings().swk().formatRupiah()),
                miniCard("Simpanan Sukarela", m.savings().simpananSukarela().formatRupiah()),
                miniCard("CRPJAK / DAUK", m.savings().crpjakDauk().formatRupiah())
        );

        Div totalStrip = new Div();
        totalStrip.getStyle()
                .set("display", "flex").set("justify-content", "space-between")
                .set("padding", "0.65rem 0.9rem").set("margin-top", "0.65rem")
                .set("background", "var(--kop-primary-soft)").set("border-radius", "10px")
                .set("font-size", "0.9rem").set("font-weight", "700").set("color", "var(--kop-primary)")
                .set("font-variant-numeric", "tabular-nums");
        totalStrip.add(new Span("Total Seluruh Simpanan"), new Span(m.savings().totalAll().formatRupiah()));

        card.add(hdr, actions, miniGrid, totalStrip);

        if (m.activeLoanPrincipal().isPositive()) {
            Div loanBanner = new Div();
            loanBanner.addClassName("kop-loan-banner");
            loanBanner.getStyle().set("margin-top", "0.65rem");
            Div lt = new Div("Sisa Pinjaman Aktif (" + m.activeLoanCount() + " pinjaman berjalan)");
            lt.getStyle().set("font-size", "0.85rem").set("font-weight", "600").set("color", "#92400e");
            Span lv = new Span(m.activeLoanPrincipal().formatRupiah());
            lv.getStyle().set("font-size", "1rem").set("font-weight", "700").set("color", "#b45309").set("font-variant-numeric", "tabular-nums");
            loanBanner.add(lt, lv);
            card.add(loanBanner);
        }

        // Member Journal History
        H3 histTitle = new H3("Riwayat Transaksi Anggota");
        histTitle.getStyle().set("font-size", "0.95rem").set("margin", "1.1rem 0 0.5rem 0");
        Grid<MemberJournalItem> histGrid = new Grid<>();
        histGrid.addThemeVariants(GridVariant.LUMO_COMPACT, GridVariant.LUMO_ROW_STRIPES, GridVariant.LUMO_NO_BORDER);
        histGrid.setHeight("240px");
        histGrid.addColumn(MemberJournalItem::voucherNo).setHeader("No. Bukti").setWidth("155px").setFlexGrow(0);
        histGrid.addColumn(i -> i.entryDate().toString()).setHeader("Tanggal").setWidth("105px").setFlexGrow(0);
        histGrid.addColumn(i -> i.accountCode() + " " + i.accountName()).setHeader("Akun").setFlexGrow(1);
        histGrid.addColumn(i -> i.debit().isPositive() ? i.debit().formatPlain() : "")
                .setHeader("Debit").setTextAlign(ColumnTextAlign.END).setPartNameGenerator(i -> "tabular-nums").setWidth("110px").setFlexGrow(0);
        histGrid.addColumn(i -> i.credit().isPositive() ? i.credit().formatPlain() : "")
                .setHeader("Kredit").setTextAlign(ColumnTextAlign.END).setPartNameGenerator(i -> "tabular-nums").setWidth("110px").setFlexGrow(0);

        List<MemberJournalItem> history = membershipService.getMemberHistory(m.id());
        histGrid.setItems(history);

        card.add(histTitle, histGrid);
        detailPane.add(card);
    }

    private void openRegisterDialog() {
        KoperasiPolicy policy = policyService.loadPolicy();
        NextMemberNumbers next = membershipService.getNextNumbers();

        Dialog dialog = new Dialog();
        dialog.setHeaderTitle("Daftar Anggota Baru");
        dialog.setWidth("540px");

        IntegerField noAgt = new IntegerField("No. Anggota (permanen)");
        noAgt.setValue(next.nextNoAnggota());
        noAgt.setMin(1);

        IntegerField noUrut = new IntegerField("No. Urut");
        noUrut.setValue(next.nextNoUrut());
        noUrut.setMin(1);

        TextField nama = new TextField("Nama Lengkap Anggota");
        nama.setRequiredIndicatorVisible(true);
        nama.setValueChangeMode(ValueChangeMode.EAGER);

        // Optional profile photo strip with live initial preview
        final String[] pendingPhotoName = {null};
        final String[] pendingPhotoType = {null};
        final byte[][] pendingPhotoBytes = {null};

        ProfileAvatar regPreview = ProfileAvatar.forPreview("", null, 56);
        nama.addValueChangeListener(e -> {
            if (pendingPhotoBytes[0] == null) {
                regPreview.updateInitials(e.getValue());
            }
        });

        UploadHandler regPhotoHandler = UploadHandler.inMemory((UploadMetadata meta, byte[] data) -> {
            UI ui = dialog.getUI().orElse(UI.getCurrent());
            com.vaadin.flow.server.Command apply = () -> {
                pendingPhotoName[0] = meta.fileName();
                pendingPhotoType[0] = meta.contentType();
                pendingPhotoBytes[0] = data;
                regPreview.setPreviewBytes(data, meta.contentType());
            };
            if (ui != null) {
                ui.access(apply);
            } else {
                apply.execute();
            }
        });
        Upload regPhotoUpload = new Upload(regPhotoHandler);
        regPhotoUpload.setMaxFiles(1);
        regPhotoUpload.setMaxFileSize((int) ProfilePhotoService.MAX_RAW_BYTES);
        regPhotoUpload.setAcceptedFileTypes("image/jpeg", "image/png", "image/webp", ".jpg", ".jpeg", ".png", ".webp");
        Button regPhotoBtn = new Button("Pilih Foto Profil (Opsional)", VaadinIcon.CAMERA.create());
        regPhotoBtn.addThemeVariants(ButtonVariant.LUMO_SMALL);
        regPhotoUpload.setUploadButton(regPhotoBtn);
        regPhotoUpload.setDropLabel(new Span("Kosongkan untuk pakai inisial"));

        Button resetPhotoBtn = new Button("Reset Inisial", e -> {
            pendingPhotoName[0] = null;
            pendingPhotoType[0] = null;
            pendingPhotoBytes[0] = null;
            regPhotoUpload.clearFileList();
            regPreview.clearImage();
            regPreview.updateInitials(nama.getValue());
        });
        resetPhotoBtn.addThemeVariants(ButtonVariant.LUMO_TERTIARY_INLINE, ButtonVariant.LUMO_SMALL);

        VerticalLayout regPhotoControls = new VerticalLayout(regPhotoUpload, resetPhotoBtn);
        regPhotoControls.setPadding(false);
        regPhotoControls.setSpacing(false);
        regPhotoControls.getStyle().set("gap", "0.2rem");

        HorizontalLayout regPhotoStrip = new HorizontalLayout(regPreview, regPhotoControls);
        regPhotoStrip.setAlignItems(Alignment.CENTER);
        regPhotoStrip.setWidthFull();
        regPhotoStrip.getStyle()
                .set("padding", "0.55rem 0.75rem")
                .set("margin-bottom", "0.65rem")
                .set("background", "#f8fafc")
                .set("border", "1px dashed var(--kop-border)")
                .set("border-radius", "10px");
        regPhotoStrip.expand(regPhotoControls);

        TextField noHp = new TextField("No. HP");
        noHp.setRequiredIndicatorVisible(true);
        noHp.setPlaceholder("Contoh: 081234567890");

        DatePicker tglGabung = new DatePicker("Tanggal Bergabung");
        tglGabung.setValue(LocalDate.now());

        TextField tempatTinggal = new TextField("Tempat Tinggal");
        tempatTinggal.setRequiredIndicatorVisible(true);
        tempatTinggal.setPlaceholder("Contoh: Jl. Raya Puputan No. 10, Denpasar");

        TextField pekerjaan = new TextField("Pekerjaan (opsional)");
        pekerjaan.setPlaceholder("Mis. PNS, Wiraswasta, Petani");

        ComboBox<String> jenisKelamin = new ComboBox<>("Jenis Kelamin (opsional)");
        jenisKelamin.setItems("Laki-laki", "Perempuan");
        jenisKelamin.setClearButtonVisible(true);
        jenisKelamin.setAllowCustomValue(false);

        NumberField pokok = rupiahField("Simpanan Pokok (Rp)", policy.simpananPokok().rupiah());
        NumberField wajib = rupiahField("Simpanan Wajib Awal (Rp)", policy.wajibBulanan().rupiah());
        NumberField dauk = rupiahField("APJAK / DAUK Awal (Rp)", policy.daukBulanan().rupiah());
        NumberField sukarela = rupiahField("Simpanan Sukarela Awal (Rp)", 0);

        ComboBox<String> cashAcc = cashAccountCombo("Terima Uang Ke");
        TextArea catatan = new TextArea("Catatan (opsional)");
        catatan.setWidthFull();

        Div sumBox = new Div();
        sumBox.addClassName("kop-summary-box");
        Runnable refreshSum = () -> {
            long total = Math.round(nz(pokok) + nz(wajib) + nz(dauk) + nz(sukarela));
            sumBox.removeAll();
            sumBox.add(summaryLine("Total Setoran Awal", Money.of(total).formatRupiah()));
        };
        for (NumberField nf : new NumberField[]{pokok, wajib, dauk, sukarela}) {
            nf.addValueChangeListener(e -> refreshSum.run());
        }
        refreshSum.run();

        FormLayout form = new FormLayout(noAgt, noUrut, nama, noHp, tglGabung, tempatTinggal, pekerjaan, jenisKelamin, pokok, wajib, dauk, sukarela, cashAcc);
        form.setColspan(nama, 2);
        form.setColspan(tempatTinggal, 2);
        dialog.add(regPhotoStrip, form, catatan, sumBox);

        Button cancelBtn = new Button("Batal", e -> dialog.close());
        Button saveBtn = new Button("Simpan & Catat Setoran", VaadinIcon.CHECK.create(), e -> {
            try {
                MemberActionResult res = membershipService.registerMember(new RegisterMemberCmd(
                        noAgt.getValue() == null ? 0 : noAgt.getValue(),
                        noUrut.getValue() == null ? 0 : noUrut.getValue(),
                        nama.getValue(),
                        noHp.getValue(),
                        tempatTinggal.getValue(),
                        tglGabung.getValue(),
                        Money.of(Math.round(nz(pokok))),
                        Money.of(Math.round(nz(wajib))),
                        Money.of(Math.round(nz(dauk))),
                        Money.of(Math.round(nz(sukarela))),
                        cashAccountCode(cashAcc.getValue()),
                        catatan.getValue(),
                        pekerjaan.getValue(),
                        jenisKelamin.getValue()
                ), currentActor());
                if (pendingPhotoBytes[0] != null && pendingPhotoBytes[0].length > 0) {
                    try {
                        profilePhotoService.saveMemberPhoto(
                                res.member().id(),
                                pendingPhotoName[0],
                                pendingPhotoType[0],
                                pendingPhotoBytes[0],
                                currentActor()
                        );
                    } catch (DomainException photoEx) {
                        showError("Anggota terdaftar, tetapi foto gagal disimpan: " + photoEx.getMessage());
                    }
                }
                dialog.close();
                showSuccess(res.message());
                loadList(1, pager.getPageSize());
                selectMember(res.member().id());
                if (onDataChanged != null) onDataChanged.run();
            } catch (DomainException ex) {
                showError(ex.getMessage());
            }
        });
        saveBtn.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        dialog.getFooter().add(cancelBtn, saveBtn);
        dialog.open();
    }

    private void openEditDialog(Member m) {
        Dialog dialog = new Dialog();
        dialog.setHeaderTitle("Edit Profil Anggota #" + m.noAnggota().formatted());
        dialog.setWidth("440px");

        TextField nama = new TextField("Nama Lengkap");
        nama.setValue(m.nama());
        nama.setWidthFull();

        TextField noHp = new TextField("No. HP");
        noHp.setValue(m.noHp() == null ? "" : m.noHp());
        noHp.setPlaceholder("Contoh: 081234567890");
        noHp.setWidthFull();

        TextField tempatTinggal = new TextField("Tempat Tinggal");
        tempatTinggal.setValue(m.tempatTinggal() == null ? "" : m.tempatTinggal());
        tempatTinggal.setPlaceholder("Contoh: Jl. Raya Puputan No. 10, Denpasar");
        tempatTinggal.setWidthFull();

        TextField pekerjaan = new TextField("Pekerjaan");
        pekerjaan.setValue(m.pekerjaan() == null ? "" : m.pekerjaan());
        pekerjaan.setPlaceholder("Mis. PNS, Wiraswasta, Petani");
        pekerjaan.setWidthFull();

        ComboBox<String> jenisKelamin = new ComboBox<>("Jenis Kelamin");
        jenisKelamin.setItems("Laki-laki", "Perempuan");
        jenisKelamin.setClearButtonVisible(true);
        jenisKelamin.setAllowCustomValue(false);
        if (m.jenisKelamin() != null && !m.jenisKelamin().isBlank()) {
            jenisKelamin.setValue(m.jenisKelamin());
        }
        jenisKelamin.setWidthFull();

        DatePicker tglGabung = new DatePicker("Tanggal Bergabung");
        tglGabung.setValue(m.tglGabung());
        tglGabung.setWidthFull();

        TextArea catatan = new TextArea("Catatan");
        catatan.setValue(m.catatan() == null ? "" : m.catatan());
        catatan.setWidthFull();

        ProfileAvatar editAvatar = ProfileAvatar.forMember(m, 48);
        Button changePhotoBtn = new Button("Ubah / Hapus Foto", VaadinIcon.CAMERA.create(), e -> openPhotoDialog(m));
        changePhotoBtn.addThemeVariants(ButtonVariant.LUMO_SMALL);
        HorizontalLayout photoRow = new HorizontalLayout(editAvatar, changePhotoBtn);
        photoRow.setAlignItems(Alignment.CENTER);
        photoRow.setPadding(false);

        dialog.add(new VerticalLayout(photoRow, nama, noHp, tempatTinggal, pekerjaan, jenisKelamin, tglGabung, catatan));

        Button cancelBtn = new Button("Batal", e -> dialog.close());
        Button saveBtn = new Button("Simpan Perubahan", e -> {
            try {
                Member updated = membershipService.updateProfile(
                        m.id(), nama.getValue(), noHp.getValue(), tempatTinggal.getValue(),
                        pekerjaan.getValue(), jenisKelamin.getValue(),
                        tglGabung.getValue(), catatan.getValue()
                );
                dialog.close();
                showSuccess("Profil anggota berhasil diperbarui.");
                loadList(pager.getCurrentPage(), pager.getPageSize());
                renderDetail(updated);
            } catch (DomainException ex) {
                showError(ex.getMessage());
            }
        });
        saveBtn.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        dialog.getFooter().add(cancelBtn, saveBtn);
        dialog.open();
    }

    private void openWithdrawDialog(Member m) {
        KoperasiPolicy policy = policyService.loadPolicy();

        Dialog dialog = new Dialog();
        dialog.setHeaderTitle("Tarik Simpanan Sukarela — " + m.nama());
        dialog.setWidth("460px");

        NumberField amount = rupiahField("Nominal Penarikan (Rp)", 0);
        DatePicker tgl = new DatePicker("Tanggal Transaksi");
        tgl.setValue(LocalDate.now());
        ComboBox<String> cashAcc = cashAccountCombo("Sumber Dana");
        TextField note = new TextField("Keterangan (opsional)");
        note.setWidthFull();

        Div sumBox = new Div();
        sumBox.addClassName("kop-summary-box");
        Runnable refresh = () -> {
            long req = Math.round(nz(amount));
            long fee = policy.admPenarikanSukarela().rupiah();
            long sisa = m.savings().simpananSukarela().rupiah() - req;
            long bersih = Math.max(0L, req - fee);
            sumBox.removeAll();
            sumBox.add(
                    summaryLine("Saldo Sukarela Saat Ini", m.savings().simpananSukarela().formatRupiah()),
                    summaryLine("Saldo Minimum Mengendap", policy.minSaldoSukarela().formatRupiah()),
                    summaryLine("Sisa Saldo Setelah Tarik", Money.of(sisa).formatRupiah()),
                    summaryLine("Biaya Admin", Money.of(fee).formatRupiah()),
                    summaryLine("Uang Bersih Diserahkan", Money.of(bersih).formatRupiah())
            );
        };
        amount.addValueChangeListener(e -> refresh.run());
        refresh.run();

        VerticalLayout body = new VerticalLayout(amount, tgl, cashAcc, note, sumBox);
        body.setPadding(false);
        dialog.add(body);

        Button cancelBtn = new Button("Batal", e -> dialog.close());
        Button saveBtn = new Button("Proses Penarikan", VaadinIcon.CHECK.create(), e -> {
            try {
                MemberActionResult res = membershipService.withdrawSukarela(new WithdrawSukarelaCmd(
                        m.id(), Money.of(Math.round(nz(amount))), tgl.getValue(),
                        cashAccountCode(cashAcc.getValue()), note.getValue()
                ), currentActor());
                dialog.close();
                showSuccess(res.message());
                loadList(pager.getCurrentPage(), pager.getPageSize());
                selectMember(res.member().id());
                if (onDataChanged != null) onDataChanged.run();
            } catch (DomainException ex) {
                showError(ex.getMessage());
            }
        });
        saveBtn.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        dialog.getFooter().add(cancelBtn, saveBtn);
        dialog.open();
    }

    private void openPhotoDialog(Member m) {
        new ProfilePhotoDialog(
                OwnerType.MEMBER,
                m.id(),
                m.nama(),
                m.avatarUrl(),
                profilePhotoService,
                currentActor(),
                () -> {
                    loadList(pager.getCurrentPage(), pager.getPageSize());
                    selectMember(m.id());
                }
        ).open();
    }

    private void openExitInvoiceDialog(Long memberId) {
        String bendahara = thermalPrinterService.loadConfig().namaBendahara();
        membershipService.getExitInvoiceData(memberId, bendahara).ifPresentOrElse(
                inv -> new MemberExitInvoiceDialog(inv, thermalPrinterService, pdfWriter).open(),
                () -> showError("Data bukti penyelesaian anggota keluar tidak ditemukan.")
        );
    }

    private void openResignDialog(Member m) {
        Dialog dialog = new Dialog();
        dialog.setHeaderTitle("Proses Anggota Keluar — " + m.nama());
        dialog.setWidth("540px");
        dialog.setMaxWidth("96vw");

        DatePicker tgl = new DatePicker("Tanggal Keluar");
        tgl.setValue(LocalDate.now());
        tgl.setWidthFull();

        boolean hasActiveLoan = m.activeLoanPrincipal().isPositive();
        Checkbox offsetLoan = new Checkbox("Lunasi sisa pinjaman aktif dari simpanan (+ tambahan jika kurang)");
        offsetLoan.setValue(hasActiveLoan);
        offsetLoan.setVisible(hasActiveLoan);

        NumberField bungaField = rupiahField("Bunga Pelunasan (Rp)", 0);
        bungaField.setWidthFull();
        Button fillOneMonthBungaBtn = new Button("Isi Bunga 1 Bln", e -> {
            Money est = membershipService.estimateOneMonthLoanInterest(m.id());
            bungaField.setValue((double) est.rupiah());
        });
        fillOneMonthBungaBtn.addThemeVariants(ButtonVariant.LUMO_SMALL);
        fillOneMonthBungaBtn.getStyle().set("margin", "0");

        HorizontalLayout bungaRow = new HorizontalLayout(bungaField, fillOneMonthBungaBtn);
        bungaRow.setWidthFull();
        bungaRow.setAlignItems(Alignment.END);
        bungaRow.expand(bungaField);
        bungaRow.setVisible(hasActiveLoan);

        Checkbox includeCrpjak = new Checkbox("Sertakan pengembalian saldo APJAK / CRPJAK");
        includeCrpjak.setValue(true);

        ComboBox<String> cashAcc = cashAccountCombo("Dibayar Dari");
        TextArea alasan = new TextArea("Alasan Keluar (opsional)");
        alasan.setWidthFull();

        Checkbox confirmTopUp = new Checkbox();
        confirmTopUp.setVisible(false);

        Div sumBox = new Div();
        sumBox.addClassName("kop-summary-box");

        Button saveBtn = new Button("Konfirmasi Anggota Keluar");
        saveBtn.addThemeVariants(ButtonVariant.LUMO_PRIMARY, ButtonVariant.LUMO_ERROR);

        long[] currentTopUp = {0L};
        Runnable refresh = () -> {
            boolean doOffset = Boolean.TRUE.equals(offsetLoan.getValue()) && hasActiveLoan;
            Money totalSimp = m.savings().totalRefundable(Boolean.TRUE.equals(includeCrpjak.getValue()));
            Money loanPokok = doOffset ? m.activeLoanPrincipal() : Money.ZERO;
            Money bunga = doOffset ? Money.of(Math.max(0L, Math.round(nz(bungaField)))) : Money.ZERO;
            Money totalLoanDue = loanPokok.plus(bunga);
            long diff = totalSimp.rupiah() - totalLoanDue.rupiah();
            boolean needTopUp = doOffset && diff < 0;
            currentTopUp[0] = needTopUp ? -diff : 0L;

            sumBox.removeAll();
            sumBox.add(
                    summaryLine("Total Simpanan Dikembalikan (A)", totalSimp.formatRupiah()),
                    summaryLine("Sisa Pokok Pinjaman Aktif", m.activeLoanPrincipal().formatRupiah())
            );
            if (doOffset) {
                sumBox.add(
                        summaryLine("Bunga Pelunasan", bunga.formatRupiah()),
                        summaryLine("Total Pelunasan Pinjaman (B)", totalLoanDue.formatRupiah())
                );
            }
            if (needTopUp) {
                Money topUp = Money.of(-diff);
                Div topUpBanner = summaryLine("Kekurangan Dibayar Anggota (Top-Up)", topUp.formatRupiah());
                topUpBanner.getStyle().set("background", "#fffbeb").set("color", "#92400e")
                        .set("padding", "0.35rem 0.5rem").set("border-radius", "6px")
                        .set("border", "1px solid #fde68a").set("margin-top", "0.25rem").set("font-weight", "700");
                sumBox.add(topUpBanner);
                cashAcc.setLabel("Top-Up Diterima Via");
                confirmTopUp.setLabel("Saya konfirmasi anggota telah menyetor tambahan (top-up) sebesar " + topUp.formatRupiah());
                confirmTopUp.setVisible(true);
                saveBtn.setEnabled(Boolean.TRUE.equals(confirmTopUp.getValue()));
            } else {
                Money bersih = Money.of(Math.max(0L, diff));
                Div refundBanner = summaryLine(
                        diff == 0 && doOffset ? "Penyelesaian Akhir (Impas)" : "Uang Bersih Dibayarkan ke Anggota",
                        bersih.formatRupiah()
                );
                refundBanner.getStyle().set("background", "#ecfdf5").set("color", "#065f46")
                        .set("padding", "0.35rem 0.5rem").set("border-radius", "6px")
                        .set("border", "1px solid #a7f3d0").set("margin-top", "0.25rem").set("font-weight", "700");
                sumBox.add(refundBanner);
                cashAcc.setLabel("Dibayar Dari");
                confirmTopUp.setValue(false);
                confirmTopUp.setVisible(false);
                saveBtn.setEnabled(true);
            }
            bungaRow.setVisible(doOffset);
        };
        offsetLoan.addValueChangeListener(e -> refresh.run());
        includeCrpjak.addValueChangeListener(e -> refresh.run());
        bungaField.addValueChangeListener(e -> refresh.run());
        confirmTopUp.addValueChangeListener(e -> refresh.run());
        refresh.run();

        VerticalLayout body = new VerticalLayout(tgl, includeCrpjak, offsetLoan, bungaRow, cashAcc, alasan, sumBox, confirmTopUp);
        body.setPadding(false);
        body.setSpacing(true);
        dialog.add(body);

        Button cancelBtn = new Button("Batal", e -> dialog.close());
        saveBtn.addClickListener(e -> {
            try {
                boolean doOffset = Boolean.TRUE.equals(offsetLoan.getValue()) && hasActiveLoan;
                Money bunga = doOffset ? Money.of(Math.max(0L, Math.round(nz(bungaField)))) : Money.ZERO;
                MemberActionResult res = membershipService.processResignation(new ResignMemberCmd(
                        m.id(), tgl.getValue(),
                        doOffset,
                        Boolean.TRUE.equals(includeCrpjak.getValue()),
                        cashAccountCode(cashAcc.getValue()),
                        alasan.getValue(),
                        bunga,
                        Money.of(currentTopUp[0])
                ), currentActor());
                dialog.close();
                showSuccess(res.message());
                loadList(pager.getCurrentPage(), pager.getPageSize());
                selectMember(res.member().id());
                if (onDataChanged != null) onDataChanged.run();
                openExitInvoiceDialog(res.member().id());
            } catch (DomainException ex) {
                showError(ex.getMessage());
            }
        });
        dialog.getFooter().add(cancelBtn, saveBtn);
        dialog.open();
    }

    private void openDeathClaimDialog(Member m) {
        Dialog dialog = new Dialog();
        dialog.setHeaderTitle("Klaim Meninggal / Perlindungan Jiwa — " + m.nama());
        dialog.setWidth("520px");

        DatePicker tgl = new DatePicker("Tanggal Klaim");
        tgl.setValue(LocalDate.now());
        tgl.setWidthFull();

        NumberField santunan = rupiahField("Santunan Jiwa dari CRPJAK / DAUK (Rp)", 7_000_000L);
        santunan.setWidthFull();

        Checkbox coverLoan = new Checkbox("Tutup sisa pinjaman aktif dari Cadangan Risiko Pinjaman (CRPPU)");
        coverLoan.setValue(m.activeLoanPrincipal().isPositive());
        coverLoan.setVisible(m.activeLoanPrincipal().isPositive());

        ComboBox<String> cashAcc = cashAccountCombo("Dibayar Dari");
        TextField ahliWaris = new TextField("Nama Ahli Waris Penerima");
        ahliWaris.setWidthFull();
        TextArea catatan = new TextArea("Catatan Klaim (opsional)");
        catatan.setWidthFull();

        Div sumBox = new Div();
        sumBox.addClassName("kop-summary-box");
        Runnable refresh = () -> {
            Money simp = m.savings().totalCoreSavings();
            Money sant = Money.of(Math.round(nz(santunan)));
            Money cover = Boolean.TRUE.equals(coverLoan.getValue()) ? m.activeLoanPrincipal() : Money.ZERO;
            Money totalCash = simp.plus(sant);
            sumBox.removeAll();
            sumBox.add(
                    summaryLine("Pengembalian Simpanan (Pokok+Wajib+SWK+Sukarela)", simp.formatRupiah()),
                    summaryLine("Santunan CRPJAK / DAUK", sant.formatRupiah()),
                    summaryLine("Pelunasan Utang oleh CRPPU", cover.formatRupiah()),
                    summaryLine("Total Tunai ke Ahli Waris", totalCash.formatRupiah())
            );
        };
        santunan.addValueChangeListener(e -> refresh.run());
        coverLoan.addValueChangeListener(e -> refresh.run());
        refresh.run();

        VerticalLayout body = new VerticalLayout(tgl, santunan, coverLoan, cashAcc, ahliWaris, catatan, sumBox);
        body.setPadding(false);
        dialog.add(body);

        Button cancelBtn = new Button("Batal", e -> dialog.close());
        Button saveBtn = new Button("Proses Klaim Meninggal", e -> {
            try {
                MemberActionResult res = membershipService.processDeathClaim(new DeathClaimCmd(
                        m.id(), tgl.getValue(),
                        Money.of(Math.round(nz(santunan))),
                        Boolean.TRUE.equals(coverLoan.getValue()),
                        cashAccountCode(cashAcc.getValue()),
                        ahliWaris.getValue(),
                        catatan.getValue()
                ), currentActor());
                dialog.close();
                showSuccess(res.message());
                loadList(pager.getCurrentPage(), pager.getPageSize());
                selectMember(res.member().id());
                if (onDataChanged != null) onDataChanged.run();
            } catch (DomainException ex) {
                showError(ex.getMessage());
            }
        });
        saveBtn.addThemeVariants(ButtonVariant.LUMO_PRIMARY, ButtonVariant.LUMO_ERROR);
        dialog.getFooter().add(cancelBtn, saveBtn);
        dialog.open();
    }

    private Span statusBadge(Member m) {
        Span badge = new Span(m.status().label());
        badge.addClassName(switch (m.status()) {
            case AKTIF -> "kop-badge-ok";
            case KELUAR -> "kop-badge-warn";
            case MENINGGAL -> "kop-badge-err";
        });
        return badge;
    }

    private Div miniCard(String label, String value) {
        Div c = new Div();
        c.addClassName("kop-mini-card");
        Div l = new Div(label);
        l.addClassName("kop-mini-label");
        Div v = new Div(value);
        v.addClassName("kop-mini-value");
        c.add(l, v);
        return c;
    }

    private Div summaryLine(String label, String value) {
        Div row = new Div();
        row.getStyle()
                .set("display", "flex").set("justify-content", "space-between")
                .set("padding", "0.25rem 0").set("font-size", "0.84rem");
        Span v = new Span(value);
        v.getStyle().set("font-weight", "700").set("font-variant-numeric", "tabular-nums");
        row.add(new Span(label), v);
        return row;
    }

    private ComboBox<String> cashAccountCombo(String label) {
        ComboBox<String> cb = new ComboBox<>(label);
        cb.setItems("Kas Tunai", "Bank BRI");
        cb.setValue("Kas Tunai");
        cb.setWidthFull();
        return cb;
    }

    private String cashAccountCode(String selectedLabel) {
        return "Bank BRI".equals(selectedLabel) ? AccountCode.BANK_BRI.code() : AccountCode.KAS_TUNAI.code();
    }

    private NumberField rupiahField(String label, long initial) {
        NumberField f = new NumberField(label);
        f.setValue((double) initial);
        f.setMin(0);
        f.setStep(1000);
        return f;
    }

    private double nz(NumberField f) {
        return f.getValue() == null ? 0.0 : f.getValue();
    }

    private String currentActor() {
        return authContext.getAuthenticatedUser(UserDetails.class)
                .map(UserDetails::getUsername).orElse("system");
    }

    private void showSuccess(String msg) {
        Notification.show(msg, 4500, Notification.Position.TOP_END)
                .addThemeVariants(NotificationVariant.LUMO_SUCCESS);
    }

    private void showError(String msg) {
        Notification.show(msg, 6000, Notification.Position.TOP_CENTER)
                .addThemeVariants(NotificationVariant.LUMO_ERROR);
    }
}
