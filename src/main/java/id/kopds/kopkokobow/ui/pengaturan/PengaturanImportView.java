package id.kopds.kopkokobow.ui.pengaturan;

import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.checkbox.Checkbox;
import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.component.formlayout.FormLayout;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.grid.GridVariant;
import com.vaadin.flow.component.html.Anchor;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.H3;
import com.vaadin.flow.component.html.H4;
import com.vaadin.flow.component.html.Paragraph;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.notification.NotificationVariant;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.radiobutton.RadioButtonGroup;
import com.vaadin.flow.component.tabs.Tab;
import com.vaadin.flow.component.tabs.Tabs;
import com.vaadin.flow.component.textfield.IntegerField;
import com.vaadin.flow.component.textfield.NumberField;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.component.upload.Upload;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import com.vaadin.flow.server.streams.DownloadHandler;
import com.vaadin.flow.server.streams.UploadHandler;
import com.vaadin.flow.server.streams.UploadMetadata;
import com.vaadin.flow.spring.security.AuthenticationContext;
import id.kopds.kopkokobow.reporting.application.ExcelMigrationService;
import id.kopds.kopkokobow.reporting.domain.MigrationAnomaly;
import id.kopds.kopkokobow.reporting.domain.MigrationDryRunReport;
import id.kopds.kopkokobow.reporting.domain.MigrationExecutionResult;
import id.kopds.kopkokobow.reporting.domain.MigrationMode;
import id.kopds.kopkokobow.reporting.domain.MigrationVerificationReport;
import id.kopds.kopkokobow.reporting.domain.MigrationVerificationReport.CheckResult;
import id.kopds.kopkokobow.reporting.domain.ThermalPrinterConfig;
import id.kopds.kopkokobow.reporting.domain.ThermalPrinterConfig.ConnectionMode;
import id.kopds.kopkokobow.reporting.infrastructure.CutoverSupplementTemplateWriter;
import id.kopds.kopkokobow.reporting.infrastructure.ThermalPrinterService;
import id.kopds.kopkokobow.settings.application.DatabaseBackupService;
import id.kopds.kopkokobow.settings.application.LicenseService;
import id.kopds.kopkokobow.settings.application.PolicySettingsService;
import id.kopds.kopkokobow.settings.application.SingleDeviceSessionService;
import id.kopds.kopkokobow.settings.application.SingleDeviceSessionService.ActiveSessionInfo;
import id.kopds.kopkokobow.settings.domain.AppUser;
import id.kopds.kopkokobow.settings.domain.KoperasiPolicy;
import id.kopds.kopkokobow.settings.domain.LicenseState;
import id.kopds.kopkokobow.settings.domain.LicenseState.RegisteredDevice;
import id.kopds.kopkokobow.settings.domain.UserRepository;
import id.kopds.kopkokobow.settings.domain.UserRole;
import id.kopds.kopkokobow.shared.application.ProfilePhotoService;
import id.kopds.kopkokobow.shared.domain.DomainException;
import id.kopds.kopkokobow.shared.domain.Money;
import id.kopds.kopkokobow.shared.domain.ProfilePhoto.OwnerType;
import id.kopds.kopkokobow.telemetry.application.TelemetryBundleService;
import id.kopds.kopkokobow.telemetry.application.TelemetryBundleService.FileStat;
import id.kopds.kopkokobow.telemetry.application.TelemetryBundleService.TelemetryStatusSummary;
import id.kopds.kopkokobow.telemetry.infrastructure.DeviceIdentityStore;
import id.kopds.kopkokobow.ui.components.ProfileAvatar;
import id.kopds.kopkokobow.ui.components.ProfilePhotoDialog;
import id.kopds.kopkokobow.ui.layout.MainLayout;
import jakarta.annotation.security.PermitAll;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.userdetails.UserDetails;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Route(value = "pengaturan", layout = MainLayout.class)
@PageTitle("Pengaturan & Import | Koperasi DHS")
@PermitAll
public class PengaturanImportView extends VerticalLayout {

    private static final String[] MONTHS_ID = {
            "Januari", "Februari", "Maret", "April", "Mei", "Juni",
            "Juli", "Agustus", "September", "Oktober", "November", "Desember"
    };

    private final transient PolicySettingsService policyService;
    private final transient ExcelMigrationService migrationService;
    private final transient CutoverSupplementTemplateWriter templateWriter;
    private final transient DatabaseBackupService backupService;
    private final transient ThermalPrinterService thermalPrinterService;
    private final transient TelemetryBundleService telemetryBundleService;
    private final transient DeviceIdentityStore deviceIdentityStore;
    private final transient UserRepository userRepository;
    private final transient SingleDeviceSessionService singleDeviceSessionService;
    private final transient LicenseService licenseService;
    private final transient ProfilePhotoService profilePhotoService;
    private final transient AuthenticationContext authContext;
    private final String defaultExcelDir;

    public PengaturanImportView(
            PolicySettingsService policyService,
            ExcelMigrationService migrationService,
            CutoverSupplementTemplateWriter templateWriter,
            DatabaseBackupService backupService,
            ThermalPrinterService thermalPrinterService,
            TelemetryBundleService telemetryBundleService,
            DeviceIdentityStore deviceIdentityStore,
            UserRepository userRepository,
            SingleDeviceSessionService singleDeviceSessionService,
            LicenseService licenseService,
            ProfilePhotoService profilePhotoService,
            AuthenticationContext authContext,
            @Value("${kopkokobow.default-excel-dir}") String defaultExcelDir
    ) {
        this.policyService = policyService;
        this.migrationService = migrationService;
        this.templateWriter = templateWriter;
        this.backupService = backupService;
        this.thermalPrinterService = thermalPrinterService;
        this.telemetryBundleService = telemetryBundleService;
        this.deviceIdentityStore = deviceIdentityStore;
        this.userRepository = userRepository;
        this.singleDeviceSessionService = singleDeviceSessionService;
        this.licenseService = licenseService;
        this.profilePhotoService = profilePhotoService;
        this.authContext = authContext;
        this.defaultExcelDir = defaultExcelDir;

        addClassName("kop-page");
        setSpacing(true);
        setPadding(false);

        Tab tabAturan = new Tab(VaadinIcon.SLIDERS.create(), new Span("Aturan Koperasi"));
        Tab tabPengguna = new Tab(VaadinIcon.USERS.create(), new Span("Pengguna"));
        Tab tabPrinter = new Tab(VaadinIcon.PRINT.create(), new Span("Printer Thermal (80mm)"));
        Tab tabSaldoAwal = new Tab(VaadinIcon.SCALE.create(), new Span("Saldo Awal (Neraca)"));
        Tab tabImport = new Tab(VaadinIcon.FILE_TABLE.create(), new Span("Import Data Excel 2026"));
        Tab tabBackup = new Tab(VaadinIcon.DATABASE.create(), new Span("Backup Database"));
        Tab tabTelemetry = new Tab(VaadinIcon.CHART_LINE.create(), new Span("Telemetri (OTel)"));

        Tabs tabs = new Tabs(tabAturan, tabPengguna, tabPrinter, tabSaldoAwal, tabImport, tabBackup, tabTelemetry);
        tabs.setWidthFull();

        Div content = new Div();
        content.setWidthFull();

        Div panelAturan = buildAturanPanel();
        Div panelPengguna = buildUsersPanel();
        Div panelPrinter = buildPrinterPanel();
        Div panelSaldoAwal = buildSaldoAwalPanel();
        Div panelImport = buildImportPanel();
        Div panelBackup = buildBackupPanel();
        Div panelTelemetry = buildTelemetryPanel();
        panelPengguna.setVisible(false);
        panelPrinter.setVisible(false);
        panelSaldoAwal.setVisible(false);
        panelImport.setVisible(false);
        panelBackup.setVisible(false);
        panelTelemetry.setVisible(false);

        content.add(panelAturan, panelPengguna, panelPrinter, panelSaldoAwal, panelImport, panelBackup, panelTelemetry);

        tabs.addSelectedChangeListener(e -> {
            panelAturan.setVisible(e.getSelectedTab() == tabAturan);
            panelPengguna.setVisible(e.getSelectedTab() == tabPengguna);
            panelPrinter.setVisible(e.getSelectedTab() == tabPrinter);
            panelSaldoAwal.setVisible(e.getSelectedTab() == tabSaldoAwal);
            panelImport.setVisible(e.getSelectedTab() == tabImport);
            panelBackup.setVisible(e.getSelectedTab() == tabBackup);
            panelTelemetry.setVisible(e.getSelectedTab() == tabTelemetry);
        });

        add(tabs, content);
    }

    private Div buildAturanPanel() {
        KoperasiPolicy p = policyService.loadPolicy();
        Div wrapper = new Div();
        wrapper.setWidthFull();

        // Card 1: Iuran & CRPJAK
        Div cIuran = new Div();
        cIuran.addClassName("kop-card");
        cIuran.getStyle().set("margin-bottom", "1rem");
        H3 h1 = new H3("1. Iuran Bulanan & CRPJAK / DAUK");
        h1.getStyle().set("margin", "0 0 0.75rem 0").set("font-size", "1rem");

        NumberField simpananPokok = rupiahNumber("Simpanan Pokok Anggota Baru (Rp)", p.simpananPokok().rupiah());
        NumberField wajibBulanan = rupiahNumber("Simpanan Wajib / Bulan (Rp)", p.wajibBulanan().rupiah());
        NumberField daukBulanan = rupiahNumber("APJAK / DAUK / Bulan (Rp)", p.daukBulanan().rupiah());
        NumberField minSukarela = rupiahNumber("Saldo Minimum Sukarela (Rp)", p.minSaldoSukarela().rupiah());
        NumberField admTarik = rupiahNumber("Biaya Adm Penarikan Sukarela (Rp)", p.admPenarikanSukarela().rupiah());
        ComboBox<String> crpjakMode = new ComboBox<>("Mode Perhitungan CRPJAK");
        crpjakMode.setItems("EQUAL_POOL_SHARE", "AKUMULASI_INDIVIDU");
        crpjakMode.setValue(p.crpjakMode());

        FormLayout f1 = new FormLayout(simpananPokok, wajibBulanan, daukBulanan, minSukarela, admTarik, crpjakMode);
        f1.setResponsiveSteps(new FormLayout.ResponsiveStep("0", 1), new FormLayout.ResponsiveStep("600px", 3));
        cIuran.add(h1, f1);

        // Card 2: Pinjaman, Asuransi Pinjaman & CRPPU
        Div cLoan = new Div();
        cLoan.addClassName("kop-card");
        cLoan.getStyle().set("margin-bottom", "1rem");
        H3 h2 = new H3("2. Pinjaman, Suku Bunga & Asuransi Pinjaman");
        h2.getStyle().set("margin", "0 0 0.75rem 0").set("font-size", "1rem");

        NumberField bungaReg = pctNumber("Bunga Reguler (%/bln)", p.bungaRegulerPersen());
        NumberField bungaPendek = pctNumber("Bunga Pinjaman Sementara / Jangka Pendek (%/bln)", p.bungaJangkaPendekPersen());
        ComboBox<String> metodeBunga = new ComboBox<>("Metode Bunga");
        metodeBunga.setItems("FLAT", "MENURUN");
        metodeBunga.setValue(p.metodeBunga());
        NumberField admPct = pctNumber("ADM Pinjaman Reguler (%)", p.admPinjamanPersen());
        NumberField swkPct = pctNumber("SWK Reguler (%)", p.swkPinjamanPersen());
        NumberField asuransiPct = pctNumber("Asuransi P.U.K Default (%)", p.asuransiPinjamanPersen());
        NumberField admPerBln = pctNumber("Adm per Bulan Tenor (legacy %)", p.admPerBulanPersen());
        NumberField admMin = pctNumber("Adm Minimum (legacy %)", p.admMinPersen());
        NumberField admMax = pctNumber("Adm Maksimum (legacy %)", p.admMaxPersen());
        NumberField crppuPerBln = pctNumber("Asuransi Perlind P.U.K per Bulan Tenor (%, tenor ÷ 10)", p.crppuPerBulanPersen());
        NumberField crppuMin = pctNumber("Asuransi P.U.K Minimum (%)", p.crppuMinPersen());
        NumberField crppuMax = pctNumber("Asuransi P.U.K Maksimum (%)", p.crppuMaxPersen());
        NumberField batasAcc = rupiahNumber("Batas Pengeluaran Wajib ACC Ketua (Rp)", p.batasAccKetua().rupiah());

        FormLayout f2 = new FormLayout(
                bungaReg, bungaPendek, metodeBunga,
                admPct, swkPct, batasAcc,
                crppuPerBln, crppuMin, crppuMax,
                asuransiPct, admPerBln, admMin, admMax
        );
        f2.setResponsiveSteps(new FormLayout.ResponsiveStep("0", 1), new FormLayout.ResponsiveStep("600px", 3));
        cLoan.add(h2, f2);

        // Card 3: 9 Komponen SHU RAT
        Div cShu = new Div();
        cShu.addClassName("kop-card");
        cShu.getStyle().set("margin-bottom", "1rem");
        HorizontalLayout shuHdr = new HorizontalLayout();
        shuHdr.setWidthFull();
        shuHdr.setAlignItems(Alignment.CENTER);
        H3 h3 = new H3("3. Rasio Pembagian SHU RAT (9 Komponen — Total wajib 100%)");
        h3.getStyle().set("margin", "0").set("font-size", "1rem");
        Span totalBadge = new Span();
        shuHdr.add(h3, totalBadge);
        shuHdr.expand(h3);

        NumberField shuModal = pctNumber("Jasa Modal / Simpanan (%)", p.shuJasaModal());
        NumberField shuAnggota = pctNumber("Jasa Anggota / Pinjaman (%)", p.shuJasaAnggota());
        NumberField shuCadangan = pctNumber("Dana Cadangan Koperasi (%)", p.shuDanaCadangan());
        NumberField shuPengurus = pctNumber("Dana Pengurus (%)", p.shuDanaPengurus());
        NumberField shuKaryawan = pctNumber("Dana Karyawan (%)", p.shuDanaKaryawan());
        NumberField shuPendidikan = pctNumber("Dana Pendidikan (%)", p.shuDanaPendidikan());
        NumberField shuSosial = pctNumber("Dana Sosial (%)", p.shuDanaSosial());
        NumberField shuDaerah = pctNumber("Dana Pemb. Daerah Kerja (%)", p.shuDanaPembDaerah());
        NumberField shuInsentif = pctNumber("Penyisihan Insentif P & BP (%)", p.shuPenyisihanInsentif());
        NumberField shuPphFinal = pctNumber("Tarif PPh Final UMKM (%) — Provisi Pra-SHU", p.shuPphFinalPersen());
        NumberField shuInsentifPp = pctNumber("Tarif Insentif Pengurus & Pengawas (% Kas Masuk) — Pra-SHU", p.shuInsentifPpPersen());

        Runnable refreshShuTotal = () -> {
            double total = nz(shuModal) + nz(shuAnggota) + nz(shuCadangan) + nz(shuPengurus)
                    + nz(shuKaryawan) + nz(shuPendidikan) + nz(shuSosial) + nz(shuDaerah) + nz(shuInsentif);
            boolean ok = Math.abs(total - 100.0) <= 0.01;
            totalBadge.setText(String.format("Total: %.2f%%", total));
            totalBadge.setClassName(ok ? "kop-badge-ok" : "kop-badge-err");
        };
        for (NumberField nf : new NumberField[]{shuModal, shuAnggota, shuCadangan, shuPengurus, shuKaryawan, shuPendidikan, shuSosial, shuDaerah, shuInsentif}) {
            nf.addValueChangeListener(e -> refreshShuTotal.run());
        }
        refreshShuTotal.run();

        FormLayout f3 = new FormLayout(shuModal, shuAnggota, shuCadangan, shuPengurus, shuKaryawan, shuPendidikan, shuSosial, shuDaerah, shuInsentif);
        f3.setResponsiveSteps(new FormLayout.ResponsiveStep("0", 1), new FormLayout.ResponsiveStep("600px", 3));
        Paragraph provNote = new Paragraph("Provisi Pra-SHU (dihitung sebelum SHU Bersih, tidak termasuk total 100% pembagian SHU):");
        provNote.getStyle().set("font-size", "0.82rem").set("color", "var(--kop-muted)").set("margin", "0.85rem 0 0.25rem 0");
        FormLayout f3Prov = new FormLayout(shuPphFinal, shuInsentifPp);
        f3Prov.setResponsiveSteps(new FormLayout.ResponsiveStep("0", 1), new FormLayout.ResponsiveStep("600px", 2));
        cShu.add(shuHdr, f3, provNote, f3Prov);

        Button saveBtn = new Button("Simpan Semua Aturan Koperasi", VaadinIcon.CHECK.create(), e -> {
            try {
                KoperasiPolicy updated = new KoperasiPolicy(
                        Money.of(Math.round(nz(simpananPokok))),
                        Money.of(Math.round(nz(wajibBulanan))),
                        Money.of(Math.round(nz(daukBulanan))),
                        Money.of(Math.round(nz(minSukarela))),
                        Money.of(Math.round(nz(admTarik))),
                        crpjakMode.getValue(),
                        nz(bungaReg),
                        nz(bungaPendek),
                        metodeBunga.getValue(),
                        nz(admPct),
                        nz(swkPct),
                        nz(asuransiPct),
                        nz(admPerBln),
                        nz(admMin),
                        nz(admMax),
                        nz(crppuPerBln),
                        nz(crppuMin),
                        nz(crppuMax),
                        Money.of(Math.round(nz(batasAcc))),
                        nz(shuModal),
                        nz(shuAnggota),
                        nz(shuCadangan),
                        nz(shuPengurus),
                        nz(shuKaryawan),
                        nz(shuPendidikan),
                        nz(shuSosial),
                        nz(shuDaerah),
                        nz(shuInsentif),
                        nz(shuPphFinal),
                        nz(shuInsentifPp)
                );
                policyService.savePolicy(updated);
                Notification.show("Aturan Koperasi berhasil disimpan!", 3500, Notification.Position.TOP_END)
                        .addThemeVariants(NotificationVariant.LUMO_SUCCESS);
            } catch (DomainException ex) {
                Notification.show(ex.getMessage(), 5000, Notification.Position.TOP_CENTER)
                        .addThemeVariants(NotificationVariant.LUMO_ERROR);
            }
        });
        saveBtn.addThemeVariants(ButtonVariant.LUMO_PRIMARY);

        wrapper.add(cIuran, cLoan, cShu, saveBtn);
        return wrapper;
    }

    private Div buildImportPanel() {
        Div wrapper = new Div();
        wrapper.setWidthFull();

        final String srcFolder = "Folder Lokal di Komputer";
        final String srcUpload = "Unggah File Excel (.xlsx) dari Browser";
        final Map<String, byte[]> uploadedFiles = new ConcurrentHashMap<>();
        final MigrationDryRunReport[] lastDryRun = {null};
        final Path[] activeSourceDir = {null};

        // Top Card: Status Guardrail & Template Download
        Div headerCard = new Div();
        headerCard.addClassName("kop-card");
        headerCard.getStyle().set("margin-bottom", "1rem");

        H3 title = new H3("Wizard Migrasi Ground-Truth dari File Excel Lama");
        title.getStyle().set("margin", "0 0 0.35rem 0");
        Paragraph desc = new Paragraph(
                "3 langkah terpandu: (1) Dry-Run & deteksi anomali rumus/desimal, "
                        + "(2) Eksekusi migrasi atomik (Mode A atau Mode B), dan "
                        + "(3) Verifikasi otomatis 7/7 laporan (Selisih Rp 0) dengan laporan HTML/CSV."
        );
        desc.getStyle().set("color", "var(--kop-muted)").set("font-size", "0.85rem").set("margin", "0 0 0.75rem 0");

        boolean dbReady = migrationService.canRunMigration();
        Span readinessBadge = new Span(dbReady
                ? "Siap Migrasi — Belum ada transaksi operasional"
                : "Migrasi Terkunci — Database sudah memiliki transaksi operasional (gunakan schema baru)");
        readinessBadge.setClassName(dbReady ? "kop-badge-ok" : "kop-badge-err");

        IntegerField fiscalYearField = new IntegerField("Tahun Buku");
        fiscalYearField.setValue(2026);
        fiscalYearField.setMin(2020);
        fiscalYearField.setMax(2100);
        fiscalYearField.setWidth("130px");

        DownloadHandler templateDl = event -> {
            int fy = fiscalYearField.getValue() == null ? 2026 : fiscalYearField.getValue();
            byte[] bytes = templateWriter.generateTemplateBytes(fy);
            event.attachment("Cutover_Supplement_Template_" + fy + ".xlsx");
            event.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
            event.setContentLength(bytes.length);
            event.getOutputStream().write(bytes);
        };
        Anchor templateAnchor = new Anchor(templateDl, "");
        Button templateBtn = new Button("Unduh Template Suplemen Cutover (.xlsx)", VaadinIcon.DOWNLOAD.create());
        templateBtn.addThemeVariants(ButtonVariant.LUMO_CONTRAST);
        templateAnchor.add(templateBtn);

        HorizontalLayout topRow = new HorizontalLayout(readinessBadge, templateAnchor);
        topRow.setWidthFull();
        topRow.setJustifyContentMode(JustifyContentMode.BETWEEN);
        topRow.setAlignItems(Alignment.CENTER);
        topRow.getStyle().set("flex-wrap", "wrap").set("gap", "0.75rem");
        headerCard.add(title, desc, topRow);

        // Step 1 Card: Input Source & Parameters
        Div step1Card = new Div();
        step1Card.addClassName("kop-card");
        step1Card.getStyle().set("margin-bottom", "1rem");
        H4 s1Title = new H4("Langkah 1 — Pilih Sumber File, Parameter & Dry-Run Anomali");
        s1Title.getStyle().set("margin", "0 0 0.75rem 0").set("font-size", "0.98rem");

        RadioButtonGroup<String> sourceMode = new RadioButtonGroup<>("Sumber File Excel");
        sourceMode.setItems(srcFolder, srcUpload);
        sourceMode.setValue(srcFolder);

        TextField folderField = new TextField("Folder File Excel (.xlsx)");
        folderField.setValue(defaultExcelDir);
        folderField.setWidthFull();

        Div uploadBox = new Div();
        uploadBox.setVisible(false);
        uploadBox.getStyle()
                .set("padding", "0.75rem")
                .set("background", "#f8fafc")
                .set("border", "1px dashed var(--kop-border)")
                .set("border-radius", "8px")
                .set("margin-top", "0.35rem");

        HorizontalLayout fileChips = new HorizontalLayout();
        fileChips.getStyle().set("flex-wrap", "wrap").set("gap", "0.4rem").set("margin-top", "0.5rem");

        Runnable renderUploadedChips = () -> {
            fileChips.removeAll();
            List<String> names = new ArrayList<>(uploadedFiles.keySet());
            names.sort(String::compareToIgnoreCase);
            for (String fn : names) {
                long kb = Math.max(1L, Math.round(uploadedFiles.get(fn).length / 1024.0));
                Span chip = new Span(fn + " (" + kb + " KB)");
                chip.setClassName("kop-badge-ok");
                fileChips.add(chip);
            }
        };

        UploadHandler uploadHandler = UploadHandler.inMemory((UploadMetadata meta, byte[] data) -> {
            var ui = getUI().orElse(null);
            if (ui != null) {
                ui.access(() -> {
                    uploadedFiles.put(meta.fileName(), data);
                    renderUploadedChips.run();
                });
            } else {
                uploadedFiles.put(meta.fileName(), data);
            }
        });
        Upload multiUpload = new Upload(uploadHandler);
        multiUpload.setMaxFiles(10);
        multiUpload.setMaxFileSize(25 * 1024 * 1024);
        multiUpload.setAcceptedFileTypes(
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", ".xlsx");
        multiUpload.setWidthFull();
        Button chooseFilesBtn = new Button("Pilih File Excel (.xlsx)", VaadinIcon.UPLOAD.create());
        chooseFilesBtn.addThemeVariants(ButtonVariant.LUMO_SMALL);
        multiUpload.setUploadButton(chooseFilesBtn);
        multiUpload.setDropLabel(new Span("Tarik hingga 10 file .xlsx ke sini (termasuk Cutover_Supplement_Template.xlsx)"));

        Button clearFilesBtn = new Button("Hapus Semua File", VaadinIcon.TRASH.create(), e -> {
            uploadedFiles.clear();
            multiUpload.clearFileList();
            renderUploadedChips.run();
        });
        clearFilesBtn.addThemeVariants(ButtonVariant.LUMO_TERTIARY, ButtonVariant.LUMO_ERROR, ButtonVariant.LUMO_SMALL);
        uploadBox.add(multiUpload, fileChips, clearFilesBtn);

        sourceMode.addValueChangeListener(e -> {
            boolean useUpload = srcUpload.equals(e.getValue());
            folderField.setVisible(!useUpload);
            uploadBox.setVisible(useUpload);
        });

        ComboBox<Integer> cutoverMonthCombo = new ComboBox<>("Bulan Cutover (s/d)");
        cutoverMonthCombo.setItems(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12);
        cutoverMonthCombo.setItemLabelGenerator(m -> m + " — " + MONTHS_ID[m - 1]);
        cutoverMonthCombo.setValue(4);
        cutoverMonthCombo.setWidth("200px");

        ComboBox<MigrationMode> modeCombo = new ComboBox<>("Mode Migrasi");
        modeCombo.setItems(MigrationMode.values());
        modeCombo.setItemLabelGenerator(MigrationMode::label);
        modeCombo.setValue(MigrationMode.FULL_YTD_REPLAY);
        modeCombo.setWidthFull();

        HorizontalLayout paramsRow = new HorizontalLayout(fiscalYearField, cutoverMonthCombo, modeCombo);
        paramsRow.setWidthFull();
        paramsRow.setAlignItems(Alignment.END);
        paramsRow.expand(modeCombo);
        paramsRow.getStyle().set("flex-wrap", "wrap").set("margin-top", "0.75rem");

        Div dryRunResultArea = new Div();
        dryRunResultArea.getStyle().set("margin-top", "1rem");

        // Step 2 Card: Execute
        Div step2Card = new Div();
        step2Card.addClassName("kop-card");
        step2Card.getStyle().set("margin-bottom", "1rem");
        H4 s2Title = new H4("Langkah 2 — Eksekusi Migrasi & Verifikasi Ground-Truth");
        s2Title.getStyle().set("margin", "0 0 0.5rem 0").set("font-size", "0.98rem");

        Checkbox autoLockCb = new Checkbox(
                "Kunci otomatis bulan termigrasi (1..M) sebagai snapshot v1 setelah 7/7 verifikasi PASS");
        autoLockCb.setValue(true);

        Button executeBtn = new Button("Langkah 2: Eksekusi Migrasi & Verifikasi Ground-Truth", VaadinIcon.PLAY.create());
        executeBtn.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        executeBtn.setEnabled(false);

        modeCombo.addValueChangeListener(e -> {
            boolean isModeA = e.getValue() == MigrationMode.FULL_YTD_REPLAY;
            autoLockCb.setVisible(isModeA);
            executeBtn.setEnabled(false);
        });

        Div step3Area = new Div();
        step3Area.setWidthFull();

        Button dryRunBtn = new Button("Langkah 1: Jalankan Dry-Run & Cek Anomali", VaadinIcon.SEARCH.create());
        dryRunBtn.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        dryRunBtn.getStyle().set("margin-top", "0.75rem");

        dryRunBtn.addClickListener(e -> {
            try {
                int fy = fiscalYearField.getValue() == null ? 2026 : fiscalYearField.getValue();
                int month = cutoverMonthCombo.getValue() == null ? 4 : cutoverMonthCombo.getValue();
                MigrationMode mode = modeCombo.getValue() == null ? MigrationMode.FULL_YTD_REPLAY : modeCombo.getValue();

                Path dir;
                if (srcUpload.equals(sourceMode.getValue())) {
                    if (uploadedFiles.isEmpty()) {
                        throw new DomainException("Belum ada file .xlsx yang diunggah.");
                    }
                    dir = stageUploadedFiles(uploadedFiles);
                } else {
                    dir = Path.of(folderField.getValue().trim());
                }

                MigrationDryRunReport report = migrationService.dryRun(dir, mode, fy, month);
                lastDryRun[0] = report;
                activeSourceDir[0] = dir;

                dryRunResultArea.removeAll();
                dryRunResultArea.add(renderDryRunReport(report));
                step3Area.removeAll();

                boolean ready = migrationService.canRunMigration() && report.canExecute();
                executeBtn.setEnabled(ready);
                if (report.hasBlockingErrors()) {
                    Notification.show("Dry-Run menemukan " + report.blockingErrorCount()
                                    + " error pemblokir. Eksekusi ditahan sampai diperbaiki.",
                            5500, Notification.Position.TOP_CENTER).addThemeVariants(NotificationVariant.LUMO_WARNING);
                } else {
                    Notification.show("Dry-Run selesai — 0 error pemblokir! Lanjut ke Langkah 2.",
                            4000, Notification.Position.TOP_END).addThemeVariants(NotificationVariant.LUMO_SUCCESS);
                }
            } catch (Exception ex) {
                executeBtn.setEnabled(false);
                Notification.show("Gagal Dry-Run: " + ex.getMessage(), 6000, Notification.Position.TOP_CENTER)
                        .addThemeVariants(NotificationVariant.LUMO_ERROR);
            }
        });

        executeBtn.addClickListener(e -> {
            if (lastDryRun[0] == null || activeSourceDir[0] == null) {
                Notification.show("Jalankan Langkah 1 (Dry-Run) terlebih dahulu.", 4000, Notification.Position.TOP_CENTER);
                return;
            }
            try {
                String actor = authContext.getAuthenticatedUser(UserDetails.class)
                        .map(UserDetails::getUsername).orElse("system");
                MigrationDryRunReport dr = lastDryRun[0];
                boolean lockMonths = dr.mode() == MigrationMode.FULL_YTD_REPLAY && Boolean.TRUE.equals(autoLockCb.getValue());

                MigrationExecutionResult res = migrationService.executeMigration(
                        activeSourceDir[0], dr.mode(), dr.fiscalYear(), dr.cutoverMonth(), lockMonths, actor
                );
                step3Area.removeAll();
                step3Area.add(renderStep3Verification(res));

                boolean stillReady = migrationService.canRunMigration();
                readinessBadge.setText(stillReady
                        ? "Siap Migrasi — Belum ada transaksi operasional"
                        : "Migrasi Terkunci — Database sudah memiliki transaksi operasional (gunakan schema baru)");
                readinessBadge.setClassName(stillReady ? "kop-badge-ok" : "kop-badge-err");
                executeBtn.setEnabled(false);

                if (res.verification().allPassed() && !res.rolledBack()) {
                    Notification.show("Migrasi berhasil & terverifikasi (" + res.verification().passedCount() + "/"
                                    + res.verification().applicableCount() + " PASS)!",
                            5000, Notification.Position.TOP_END).addThemeVariants(NotificationVariant.LUMO_SUCCESS);
                } else {
                    Notification.show("Verifikasi gagal — transaksi database dibatalkan otomatis (rollback aman).",
                            6500, Notification.Position.TOP_CENTER).addThemeVariants(NotificationVariant.LUMO_ERROR);
                }
            } catch (Exception ex) {
                Notification.show("Eksekusi migrasi gagal: " + ex.getMessage(), 6500, Notification.Position.TOP_CENTER)
                        .addThemeVariants(NotificationVariant.LUMO_ERROR);
            }
        });

        Paragraph step2Hint = new Paragraph(
                "Eksekusi berjalan dalam 1 transaksi atomik. Jika salah satu pemeriksaan rekonsiliasi gagal, "
                        + "seluruh data otomatis di-rollback sehingga database tetap bersih."
        );
        step2Hint.getStyle().set("font-size", "0.82rem").set("color", "var(--kop-muted)").set("margin", "0 0 0.65rem 0");

        step1Card.add(s1Title, sourceMode, folderField, uploadBox, paramsRow, dryRunBtn, dryRunResultArea);
        step2Card.add(s2Title, step2Hint, autoLockCb, new Div(executeBtn));
        wrapper.add(headerCard, step1Card, step2Card, step3Area);
        return wrapper;
    }

    private Path stageUploadedFiles(Map<String, byte[]> files) throws IOException {
        Path tempDir = Files.createTempDirectory("kopds-migration-upload-");
        for (Map.Entry<String, byte[]> e : files.entrySet()) {
            String safeName = Path.of(e.getKey()).getFileName().toString();
            Files.write(tempDir.resolve(safeName), e.getValue());
        }
        return tempDir;
    }

    private Div renderDryRunReport(MigrationDryRunReport r) {
        Div box = new Div();
        box.getStyle().set("background", "#f8fafc").set("border", "1px solid var(--kop-border)")
                .set("border-radius", "10px").set("padding", "1rem");

        H4 h = new H4("Hasil Dry-Run — TA " + r.fiscalYear() + " s/d Bulan " + r.cutoverMonth());
        h.getStyle().set("margin", "0 0 0.6rem 0").set("font-size", "0.95rem");

        Span bErr = new Span("BLOCKING_ERROR: " + r.blockingErrorCount());
        bErr.setClassName(r.blockingErrorCount() > 0 ? "kop-badge-err" : "kop-badge-ok");
        Span bDrift = new Span("EXCEL_FORMULA_DRIFT: " + r.formulaDriftCount());
        bDrift.setClassName(r.formulaDriftCount() > 0 ? "kop-badge-warn" : "kop-badge-muted");
        Span bFix = new Span("AUTO_FIXED: " + r.autoFixedCount());
        bFix.setClassName(r.autoFixedCount() > 0 ? "kop-badge-ok" : "kop-badge-muted");

        HorizontalLayout badges = new HorizontalLayout(bErr, bDrift, bFix);
        badges.getStyle().set("flex-wrap", "wrap").set("margin-bottom", "0.75rem");

        Div summary = new Div();
        summary.add(
                summaryRow("Anggota (Nominatif Simpanan)", r.memberCount() + " orang"),
                summaryRow("Catatan Iuran (Kontrol Wajib & CRPJAK)", r.duesCount() + " entri"),
                summaryRow("Pinjaman Carryover / Baru", r.carryoverLoanCount() + " / " + r.newYearLoanCount() + " PK"),
                summaryRow("Tranche Komparador (Suplemen)", r.komparadorTrancheCount() + " tranche"),
                summaryRow("Blok Tabelaris Masuk / Keluar", r.tabelarisMasukMonthCount() + " / " + r.tabelarisKeluarMonthCount() + " bulan"),
                summaryRow("Opening Aktiva", r.openingTotalAktiva().formatRupiah()),
                summaryRow("Opening Kewajiban & Cadangan", r.openingTotalKewajibanCadangan().formatRupiah()),
                summaryRow("Opening Ekuitas", r.openingTotalEkuitas().formatRupiah()),
                summaryRow("Selisih Opening Neraca", r.openingNeracaSelisih().formatRupiah())
        );

        box.add(h, badges, summary);

        if (!r.anomalies().isEmpty()) {
            H4 ah = new H4("Daftar Anomali & Koreksi (" + r.anomalies().size() + ")");
            ah.getStyle().set("margin", "1rem 0 0.45rem 0").set("font-size", "0.9rem");

            Grid<MigrationAnomaly> grid = new Grid<>(MigrationAnomaly.class, false);
            grid.addThemeVariants(GridVariant.LUMO_COMPACT, GridVariant.LUMO_ROW_STRIPES, GridVariant.LUMO_WRAP_CELL_CONTENT);
            grid.setWidthFull();
            grid.setHeight("300px");
            grid.addComponentColumn(a -> {
                Span sp = new Span(a.severity().label());
                sp.setClassName(switch (a.severity()) {
                    case BLOCKING_ERROR -> "kop-badge-err";
                    case EXCEL_FORMULA_DRIFT -> "kop-badge-warn";
                    case AUTO_FIXED -> "kop-badge-ok";
                });
                return sp;
            }).setHeader("Tingkat").setWidth("155px").setFlexGrow(0);
            grid.addColumn(a -> a.fileName() + " [" + a.sheetName() + "]").setHeader("File / Sheet").setWidth("230px").setFlexGrow(0);
            grid.addColumn(a -> a.rowNumber() > 0 ? String.valueOf(a.rowNumber()) : "-").setHeader("Baris").setWidth("65px").setFlexGrow(0);
            grid.addColumn(MigrationAnomaly::code).setHeader("Kode").setWidth("190px").setFlexGrow(0);
            grid.addColumn(MigrationAnomaly::message).setHeader("Penjelasan").setFlexGrow(2);
            grid.addColumn(MigrationAnomaly::suggestedFix).setHeader("Saran Perbaikan").setFlexGrow(1);
            grid.setItems(r.anomalies());
            box.add(ah, grid);
        }
        return box;
    }

    private Div renderStep3Verification(MigrationExecutionResult res) {
        MigrationVerificationReport vr = res.verification();
        boolean ok = vr.allPassed() && !res.rolledBack();

        Div card = new Div();
        card.addClassName("kop-card");
        card.getStyle().set("border", ok ? "2px solid #16a34a" : "2px solid #dc2626");

        H4 title = new H4("Langkah 3 — Laporan Verifikasi Ground-Truth");
        title.getStyle().set("margin", "0 0 0.5rem 0");

        Div banner = new Div(ok
                ? "MIGRASI BERHASIL & TERVERIFIKASI (" + vr.passedCount() + "/" + vr.applicableCount() + " PASS — Selisih Rp 0)"
                    + (res.lockedMonthsCount() > 0 ? " • " + res.lockedMonthsCount() + " bulan dikunci sebagai snapshot v1" : "")
                : "VERIFIKASI GAGAL (" + vr.passedCount() + "/" + vr.applicableCount()
                    + " PASS) — Transaksi database dibatalkan otomatis (Rollback Aman)");
        banner.getStyle()
                .set("padding", "0.75rem 1rem")
                .set("border-radius", "8px")
                .set("font-weight", "700")
                .set("margin-bottom", "0.75rem")
                .set("background", ok ? "var(--kop-success-soft)" : "#fee2e2")
                .set("color", ok ? "var(--kop-success)" : "#991b1b");

        Div countsRow = new Div();
        countsRow.getStyle().set("margin-bottom", "0.75rem");
        countsRow.add(
                summaryRow("Anggota Diimpor", res.memberCount() + " orang"),
                summaryRow("Catatan Iuran", res.duesCount() + " entri"),
                summaryRow("Pinjaman Carryover + Baru", res.carryoverLoanCount() + " + " + res.newYearLoanCount() + " PK (" + res.loanPaymentCount() + " pembayaran)"),
                summaryRow("Tranche & Pembayaran Komparador", res.komparadorTrancheCount() + " tranche (" + res.komparadorPaymentCount() + " pembayaran)"),
                summaryRow("Jurnal Terbentuk", res.journalCount() + " jurnal (Opening: " + res.openingVoucherNo() + ")")
        );

        Grid<CheckResult> grid = new Grid<>(CheckResult.class, false);
        grid.addThemeVariants(GridVariant.LUMO_COMPACT, GridVariant.LUMO_ROW_STRIPES, GridVariant.LUMO_WRAP_CELL_CONTENT);
        grid.setWidthFull();
        grid.setAllRowsVisible(true);
        grid.addColumn(CheckResult::checkNo).setHeader("No").setWidth("55px").setFlexGrow(0);
        grid.addColumn(CheckResult::title).setHeader("Pemeriksaan").setFlexGrow(1);
        grid.addComponentColumn(c -> {
            Span sp = new Span(c.statusLabel());
            sp.setClassName(c.skipped() ? "kop-badge-muted" : (c.passed() ? "kop-badge-ok" : "kop-badge-err"));
            return sp;
        }).setHeader("Status").setWidth("90px").setFlexGrow(0);
        grid.addColumn(CheckResult::summary).setHeader("Ringkasan").setFlexGrow(2);
        grid.addColumn(c -> c.discrepancies().isEmpty() ? "-" : String.join(" • ", c.discrepancies()))
                .setHeader("Detail Selisih").setFlexGrow(2);
        grid.setItems(vr.checks());

        String baseName = "verifikasi-migrasi-" + vr.fiscalYear() + "-M" + vr.cutoverMonth();
        DownloadHandler htmlDl = event -> {
            byte[] bytes = vr.toHtmlBytes();
            event.attachment(baseName + ".html");
            event.setContentType("text/html; charset=UTF-8");
            event.setContentLength(bytes.length);
            event.getOutputStream().write(bytes);
        };
        DownloadHandler csvDl = event -> {
            byte[] bytes = vr.toCsvBytes();
            event.attachment(baseName + ".csv");
            event.setContentType("text/csv; charset=UTF-8");
            event.setContentLength(bytes.length);
            event.getOutputStream().write(bytes);
        };

        Anchor htmlAnchor = new Anchor(htmlDl, "");
        Button htmlBtn = new Button("Unduh Laporan Verifikasi (.html)", VaadinIcon.FILE_TEXT.create());
        htmlBtn.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        htmlAnchor.add(htmlBtn);

        Anchor csvAnchor = new Anchor(csvDl, "");
        Button csvBtn = new Button("Unduh Laporan Verifikasi (.csv)", VaadinIcon.FILE_TABLE.create());
        csvAnchor.add(csvBtn);

        HorizontalLayout downloads = new HorizontalLayout(htmlAnchor, csvAnchor);
        downloads.getStyle().set("margin-top", "0.85rem");

        card.add(title, banner, countsRow, grid, downloads);
        return card;
    }

    private Div buildBackupPanel() {
        Div card = new Div();
        card.addClassName("kop-card");
        card.setWidthFull();

        var info = backupService.getDatabaseInfo();
        H3 title = new H3("Koneksi Database & Backup Data");
        title.getStyle().set("margin", "0 0 0.35rem 0");

        Paragraph providerInfo = new Paragraph("Database aktif: " + info.providerLabel());
        providerInfo.getStyle().set("font-weight", "600").set("margin", "0.25rem 0");

        Paragraph urlInfo = new Paragraph("Alamat Database: " + info.maskedUrl());
        urlInfo.getStyle().set("color", "var(--kop-muted)").set("font-size", "0.82rem").set("word-break", "break-all");

        Paragraph note = new Paragraph("Unduh cadangan lengkap seluruh data koperasi (Anggota, Simpanan, Iuran, Pinjaman, Komparador, Jurnal & Pengaturan) dalam format file JSON.");
        note.getStyle().set("color", "var(--kop-muted)").set("font-size", "0.85rem");

        DownloadHandler downloadHandler = event -> {
            byte[] bytes = backupService.createJsonSnapshotBytes();
            String fileName = "kopkokobow-backup-" + LocalDate.now() + ".json";
            event.attachment(fileName);
            event.setContentType("application/json");
            event.setContentLength(bytes.length);
            event.getOutputStream().write(bytes);
        };
        Anchor downloadLink = new Anchor(downloadHandler, "");
        Button backupBtn = new Button("Download Backup Data (.json)", VaadinIcon.DOWNLOAD.create());
        backupBtn.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        downloadLink.add(backupBtn);

        card.add(title, providerInfo, urlInfo, note, downloadLink);
        return card;
    }

    private Div buildTelemetryPanel() {
        Div wrapper = new Div();
        wrapper.setWidthFull();

        TelemetryStatusSummary initial = telemetryBundleService.getStatusSummary();
        var id = initial.identity();

        Div identityCard = new Div();
        identityCard.addClassName("kop-card");
        identityCard.getStyle().set("margin-bottom", "1rem");

        H3 title = new H3("Identitas Laptop & File Telemetri OpenTelemetry (OTLP/JSON)");
        title.getStyle().set("margin", "0 0 0.35rem 0").set("font-size", "1.02rem");
        Paragraph desc = new Paragraph(
                "Setiap klik tombol, navigasi halaman, pemanggilan service, query database, dan error printer "
                        + "direkam otomatis ke file standar OpenTelemetry OTLP/JSON (14 hari retensi, bebas password & nilai input)."
        );
        desc.getStyle().set("font-size", "0.84rem").set("color", "var(--kop-muted)").set("margin", "0 0 0.75rem 0");

        TextField labelField = new TextField("Nama / Label Laptop (untuk membedakan antar perangkat)");
        labelField.setValue(id.deviceLabel());
        labelField.setPlaceholder("Mis. Laptop Bendahara — Sumbawa");
        labelField.setWidth("360px");

        Button saveLabelBtn = new Button("Simpan Label", VaadinIcon.CHECK.create(), e -> {
            try {
                var updated = deviceIdentityStore.updateLabel(labelField.getValue());
                labelField.setValue(updated.deviceLabel());
                Notification.show("Label laptop disimpan: " + updated.deviceLabel()
                                + " (berlaku penuh di resource OTel setelah restart).",
                        4500, Notification.Position.TOP_END).addThemeVariants(NotificationVariant.LUMO_SUCCESS);
            } catch (Exception ex) {
                Notification.show(ex.getMessage(), 4500, Notification.Position.TOP_CENTER)
                        .addThemeVariants(NotificationVariant.LUMO_ERROR);
            }
        });
        saveLabelBtn.addThemeVariants(ButtonVariant.LUMO_PRIMARY);

        HorizontalLayout labelRow = new HorizontalLayout(labelField, saveLabelBtn);
        labelRow.setAlignItems(Alignment.END);
        labelRow.getStyle().set("flex-wrap", "wrap").set("margin-bottom", "0.75rem");

        Div metaRows = new Div();
        metaRows.add(
                summaryRow("Device ID (service.instance.id)", id.deviceId()),
                summaryRow("Versi Aplikasi (service.version)", id.appVersion() + " (build: " + id.buildTime() + ")"),
                summaryRow("Sistem Operasi / Java", id.osName() + " " + id.osVersion() + " • Java " + id.javaVersion()),
                summaryRow("Format Ekspor", initial.modeLabel()),
                summaryRow("Folder File Telemetri", initial.telemetryDir().toAbsolutePath().toString()),
                summaryRow("Folder Log Aplikasi", initial.logDir().toAbsolutePath().toString())
        );

        Div fileStatsBox = new Div();
        fileStatsBox.getStyle().set("margin-top", "0.75rem");

        Runnable refreshStats = () -> {
            fileStatsBox.removeAll();
            TelemetryStatusSummary st = telemetryBundleService.getStatusSummary();
            H4 fh = new H4("Status File Telemetri Lokal");
            fh.getStyle().set("margin", "0.5rem 0 0.35rem 0").set("font-size", "0.9rem");
            fileStatsBox.add(fh);
            for (FileStat fs : st.files()) {
                fileStatsBox.add(summaryRow(fs.name(), fs.formattedSize()));
            }
        };
        refreshStats.run();

        identityCard.add(title, desc, labelRow, metaRows, fileStatsBox);

        // Card 2: Test Trace & 1-Click ZIP Support Bundle
        Div actionCard = new Div();
        actionCard.addClassName("kop-card");

        H4 ah = new H4("Uji & Kirim Paket Telemetri untuk Debugging (WhatsApp)");
        ah.getStyle().set("margin", "0 0 0.35rem 0").set("font-size", "0.96rem");
        Paragraph ahNote = new Paragraph(
                "Saat terjadi kendala di laptop ini, klik 'Unduh Paket Telemetri (.zip)' lalu kirim file tersebut ke tim pengembang "
                        + "(juga tersedia lewat ikon System Tray di pojok kanan bawah taskbar). "
                        + "File dapat divisualisasikan di Grafana Tempo/Loki/Prometheus via docker-compose.otel.yml & scripts/replay-otel-jsonl.py."
        );
        ahNote.getStyle().set("font-size", "0.83rem").set("color", "var(--kop-muted)").set("margin", "0 0 0.75rem 0");

        Span lastTraceBadge = new Span();
        lastTraceBadge.setVisible(false);

        Button testTraceBtn = new Button("Uji Kirim Jejak (Test Trace)", VaadinIcon.PLAY_CIRCLE.create(), e -> {
            String actor = authContext.getAuthenticatedUser(UserDetails.class)
                    .map(UserDetails::getUsername).orElse("system");
            String traceId = telemetryBundleService.emitTestTrace(actor);
            refreshStats.run();
            if (!traceId.isBlank()) {
                lastTraceBadge.setText("Trace ID uji: " + traceId);
                lastTraceBadge.setClassName("kop-badge-ok");
                lastTraceBadge.setVisible(true);
                Notification.show("Test trace berhasil ditulis ke otel-traces.jsonl!", 4000, Notification.Position.TOP_END)
                        .addThemeVariants(NotificationVariant.LUMO_SUCCESS);
            } else {
                Notification.show("Tracer OpenTelemetry belum aktif.", 4000, Notification.Position.TOP_CENTER)
                        .addThemeVariants(NotificationVariant.LUMO_WARNING);
            }
        });

        Button refreshBtn = new Button("Muat Ulang Ukuran File", VaadinIcon.REFRESH.create(), e -> refreshStats.run());

        DownloadHandler zipDl = event -> {
            String actor = authContext.getAuthenticatedUser(UserDetails.class)
                    .map(UserDetails::getUsername).orElse("system");
            byte[] bytes = telemetryBundleService.buildTelemetryBundleZip(actor);
            String slug = deviceIdentityStore.loadOrCreate().safeSlug();
            if (slug.isBlank()) slug = "laptop";
            event.attachment("kopds-telemetri-" + slug + "-" + LocalDate.now() + ".zip");
            event.setContentType("application/zip");
            event.setContentLength(bytes.length);
            event.getOutputStream().write(bytes);
        };
        Anchor zipAnchor = new Anchor(zipDl, "");
        Button downloadZipBtn = new Button("Unduh Paket Telemetri (.zip)", VaadinIcon.DOWNLOAD.create());
        downloadZipBtn.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        zipAnchor.add(downloadZipBtn);

        HorizontalLayout actions = new HorizontalLayout(zipAnchor, testTraceBtn, refreshBtn, lastTraceBadge);
        actions.setAlignItems(Alignment.CENTER);
        actions.getStyle().set("flex-wrap", "wrap").set("gap", "0.6rem");

        actionCard.add(ah, ahNote, actions);
        wrapper.add(identityCard, actionCard);
        return wrapper;
    }

    private Div buildPrinterPanel() {
        ThermalPrinterConfig cfg = thermalPrinterService.loadConfig();

        Div card = new Div();
        card.addClassName("kop-card");
        card.setWidthFull();

        H3 title = new H3("Pengaturan Printer Struk Thermal 80mm (Iware XH-80UL)");
        title.getStyle().set("margin", "0 0 0.3rem 0").set("font-size", "1.05rem");
        Paragraph info = new Paragraph(
                "Pengaturan disimpan lokal per komputer di " + ThermalPrinterService.defaultConfigFile()
                        + ". Mendukung cetak langsung ESC/POS via USB atau LAN (TCP 9100), serta PDF 80mm."
        );
        info.getStyle().set("font-size", "0.82rem").set("color", "var(--kop-muted)").set("margin", "0 0 0.9rem 0");

        ComboBox<ConnectionMode> modeCombo = new ComboBox<>("Mode Koneksi Printer");
        modeCombo.setItems(ConnectionMode.values());
        modeCombo.setItemLabelGenerator(ConnectionMode::label);
        modeCombo.setValue(cfg.mode());
        modeCombo.setWidthFull();

        ComboBox<String> usbCombo = new ComboBox<>("Nama Printer USB / Windows");
        usbCombo.setAllowCustomValue(true);
        usbCombo.setItems(thermalPrinterService.listInstalledPrinters());
        if (!cfg.usbPrinterName().isBlank()) usbCombo.setValue(cfg.usbPrinterName());
        usbCombo.setPlaceholder("Mis. IWARE XH-80UL atau POS-80");
        usbCombo.addCustomValueSetListener(e -> usbCombo.setValue(e.getDetail()));
        usbCombo.setWidthFull();

        Button reloadPrintersBtn = new Button("Muat Ulang Daftar Printer", VaadinIcon.REFRESH.create(), e -> {
            var list = thermalPrinterService.listInstalledPrinters();
            usbCombo.setItems(list);
            Notification.show("Ditemukan " + list.size() + " printer terpasang.", 2500, Notification.Position.TOP_END);
        });

        TextField lanHost = new TextField("IP Printer LAN");
        lanHost.setValue(cfg.lanHost());
        lanHost.setPlaceholder("192.168.1.100");

        IntegerField lanPort = new IntegerField("Port LAN");
        lanPort.setValue(cfg.lanPort());
        lanPort.setMin(1);
        lanPort.setMax(65535);

        ComboBox<Integer> copiesCombo = new ComboBox<>("Jumlah Lembar Default (MODEL: KM)");
        copiesCombo.setItems(1, 2, 3);
        copiesCombo.setItemLabelGenerator(c -> c + " Lembar");
        copiesCombo.setValue(cfg.defaultCopies());

        ComboBox<Integer> kkCopiesCombo = new ComboBox<>("Jumlah Lembar Default (MODEL: KK)");
        kkCopiesCombo.setItems(1, 2, 3, 4, 5);
        kkCopiesCombo.setItemLabelGenerator(c -> c + " Lembar");
        kkCopiesCombo.setValue(cfg.defaultKkCopies());

        TextField bendaharaField = new TextField("Nama Bendahara di Struk");
        bendaharaField.setValue(cfg.namaBendahara());

        TextField ketuaField = new TextField("Nama Ketua di Struk (MODEL: KK)");
        ketuaField.setValue(cfg.namaKetua());

        Checkbox allItemsCb = new Checkbox("Tampilkan lengkap 11 item (MODEL: KM)");
        allItemsCb.setValue(cfg.showAll11Items());

        Checkbox autoCutCb = new Checkbox("Potong Kertas Otomatis (Auto-Cut ESC/POS)");
        autoCutCb.setValue(cfg.autoCut());

        FormLayout form = new FormLayout(
                modeCombo, usbCombo, lanHost, lanPort,
                copiesCombo, kkCopiesCombo, bendaharaField, ketuaField
        );
        form.setResponsiveSteps(new FormLayout.ResponsiveStep("0", 1), new FormLayout.ResponsiveStep("640px", 2));

        HorizontalLayout checks = new HorizontalLayout(allItemsCb, autoCutCb, reloadPrintersBtn);
        checks.setAlignItems(Alignment.CENTER);
        checks.getStyle().set("flex-wrap", "wrap").set("margin", "0.75rem 0");

        Button saveBtn = new Button("Simpan Pengaturan Printer", VaadinIcon.CHECK.create(), e -> {
            try {
                ThermalPrinterConfig updated = new ThermalPrinterConfig(
                        modeCombo.getValue(),
                        usbCombo.getValue() == null ? "" : usbCombo.getValue().trim(),
                        lanHost.getValue(),
                        lanPort.getValue() == null ? 9100 : lanPort.getValue(),
                        copiesCombo.getValue() == null ? 2 : copiesCombo.getValue(),
                        Boolean.TRUE.equals(allItemsCb.getValue()),
                        Boolean.TRUE.equals(autoCutCb.getValue()),
                        bendaharaField.getValue(),
                        kkCopiesCombo.getValue() == null ? 2 : kkCopiesCombo.getValue(),
                        ketuaField.getValue()
                );
                thermalPrinterService.saveConfig(updated);
                Notification.show("Pengaturan printer berhasil disimpan!", 3500, Notification.Position.TOP_END)
                        .addThemeVariants(NotificationVariant.LUMO_SUCCESS);
            } catch (Exception ex) {
                Notification.show("Gagal menyimpan: " + ex.getMessage(), 5000, Notification.Position.TOP_CENTER)
                        .addThemeVariants(NotificationVariant.LUMO_ERROR);
            }
        });
        saveBtn.addThemeVariants(ButtonVariant.LUMO_PRIMARY);

        Button testBtn = new Button("Uji Cetak (Test Print)", VaadinIcon.PRINT.create(), e -> {
            try {
                thermalPrinterService.printTestReceipt();
                Notification.show("Test print terkirim ke " + thermalPrinterService.describeActivePrinter(), 4000, Notification.Position.TOP_END)
                        .addThemeVariants(NotificationVariant.LUMO_SUCCESS);
            } catch (DomainException ex) {
                Notification.show(ex.getMessage(), 6500, Notification.Position.TOP_CENTER)
                        .addThemeVariants(NotificationVariant.LUMO_ERROR);
            }
        });

        HorizontalLayout actions = new HorizontalLayout(saveBtn, testBtn);
        actions.getStyle().set("margin-top", "0.75rem");

        card.add(title, info, form, checks, actions);
        return card;
    }

    private Div buildUsersPanel() {
        Div wrapper = new Div();
        wrapper.setWidthFull();

        Div card = new Div();
        card.addClassName("kop-card");
        card.setWidthFull();
        card.getStyle().set("margin-bottom", "1rem");

        H3 title = new H3("Daftar Pengguna, Foto Profil & Sesi Aktif");
        title.getStyle().set("margin", "0 0 0.35rem 0").set("font-size", "1rem");
        Paragraph info = new Paragraph("Satu akun hanya dapat aktif di satu perangkat dalam satu waktu. Hanya Ketua yang berwenang memutus sesi aktif perangkat lain.");
        info.getStyle().set("font-size", "0.84rem").set("color", "var(--kop-muted)").set("margin", "0 0 0.85rem 0");

        Grid<AppUser> grid = new Grid<>();
        grid.addThemeVariants(GridVariant.LUMO_ROW_STRIPES, GridVariant.LUMO_NO_BORDER, GridVariant.LUMO_COMPACT);
        grid.setAllRowsVisible(true);

        String actor = authContext.getAuthenticatedUser(UserDetails.class)
                .map(UserDetails::getUsername).orElse("system");
        UserRole actorRole = userRepository.findByUsername(actor).map(AppUser::role).orElse(UserRole.KASIR);
        boolean isKetua = actorRole == UserRole.KETUA;
        Map<String, ActiveSessionInfo> activeSessions = new ConcurrentHashMap<>(singleDeviceSessionService.listActiveSessions());

        grid.addComponentColumn(u -> {
                    HorizontalLayout cell = new HorizontalLayout(ProfileAvatar.forUser(u, 34), new Span(u.fullName()));
                    cell.setAlignItems(Alignment.CENTER);
                    cell.setPadding(false);
                    cell.setSpacing(false);
                    cell.getStyle().set("gap", "0.6rem");
                    return cell;
                })
                .setHeader("Nama Lengkap").setFlexGrow(2);
        grid.addColumn(AppUser::username).setHeader("Username").setWidth("120px").setFlexGrow(0);
        grid.addColumn(u -> u.role().displayName()).setHeader("Peran").setWidth("135px").setFlexGrow(0);
        grid.addComponentColumn(u -> {
                    ActiveSessionInfo ses = activeSessions.get(u.username().toLowerCase());
                    if (ses == null) {
                        Span off = new Span("Offline");
                        off.addClassName("kop-badge-muted");
                        return off;
                    }
                    boolean fresh = singleDeviceSessionService.isFresh(ses);
                    Span badge = new Span(ses.deviceLabel() + (fresh ? " (Aktif)" : " (Tidak aktif)"));
                    badge.addClassName(fresh ? "kop-badge-ok" : "kop-badge-warn");
                    return badge;
                })
                .setHeader("Sesi Aktif").setFlexGrow(1);
        grid.addComponentColumn(u -> {
                    Span badge = new Span(u.active() ? "Aktif" : "Nonaktif");
                    badge.addClassName(u.active() ? "kop-badge-ok" : "kop-badge-muted");
                    return badge;
                })
                .setHeader("Status").setWidth("88px").setFlexGrow(0);
        grid.addComponentColumn(u -> {
                    Button btn = new Button("Foto", VaadinIcon.CAMERA.create(), e ->
                            new ProfilePhotoDialog(
                                    OwnerType.USER,
                                    u.id(),
                                    u.fullName(),
                                    u.avatarUrl(),
                                    profilePhotoService,
                                    actor,
                                    () -> {
                                        grid.setItems(userRepository.findAll());
                                        getParent().ifPresent(p -> {
                                            if (p instanceof MainLayout ml) {
                                                ml.refreshUserFooter();
                                            }
                                        });
                                        if (u.username().equalsIgnoreCase(actor)) {
                                            getUI().ifPresent(ui -> ui.getChildren()
                                                    .filter(MainLayout.class::isInstance)
                                                    .map(MainLayout.class::cast)
                                                    .forEach(MainLayout::refreshUserFooter));
                                        }
                                    }
                            ).open()
                    );
                    btn.addThemeVariants(ButtonVariant.LUMO_SMALL);

                    HorizontalLayout acts = new HorizontalLayout(btn);
                    acts.setSpacing(false);
                    acts.getStyle().set("gap", "0.3rem");

                    // STRICT: only KETUA can force-logout an active session (BENDAHARA cannot)
                    if (isKetua) {
                        ActiveSessionInfo ses = activeSessions.get(u.username().toLowerCase());
                        if (ses != null) {
                            Button kickBtn = new Button("Putuskan Sesi", VaadinIcon.SIGN_OUT.create(), e -> {
                                try {
                                    singleDeviceSessionService.forceLogout(u.username(), actorRole, actor);
                                    activeSessions.clear();
                                    activeSessions.putAll(singleDeviceSessionService.listActiveSessions());
                                    grid.getDataProvider().refreshAll();
                                    Notification.show("Sesi " + u.username() + " berhasil diputus.", 3500, Notification.Position.TOP_END)
                                            .addThemeVariants(NotificationVariant.LUMO_SUCCESS);
                                } catch (DomainException ex) {
                                    Notification.show(ex.getMessage(), 4500, Notification.Position.TOP_CENTER)
                                            .addThemeVariants(NotificationVariant.LUMO_ERROR);
                                }
                            });
                            kickBtn.addThemeVariants(ButtonVariant.LUMO_SMALL, ButtonVariant.LUMO_ERROR, ButtonVariant.LUMO_TERTIARY);
                            acts.add(kickBtn);
                        }
                    }
                    return acts;
                })
                .setHeader("Aksi").setWidth(isKetua ? "230px" : "110px").setFlexGrow(0);

        grid.setItems(userRepository.findAll());
        card.add(title, info, grid);

        // License & Registered Devices Card
        Div licCard = new Div();
        licCard.addClassName("kop-card");
        licCard.setWidthFull();

        H3 licTitle = new H3("Lisensi & Perangkat Terdaftar");
        licTitle.getStyle().set("margin", "0 0 0.45rem 0").set("font-size", "1rem");

        LicenseState st = licenseService.currentState();
        Span licMeta = new Span();
        Span licBadge = new Span();
        Runnable syncLicUi = () -> {
            LicenseState cur = licenseService.currentState();
            licBadge.setText(cur.status().label());
            licBadge.setClassName(cur.isAllowed() ? "kop-badge-ok" : "kop-badge-warn");
            String exp = cur.expiresAt() == null ? "-" : cur.expiresAt().toString();
            licMeta.setText("ID: " + cur.licenseId() + "  •  Berlaku s/d: " + exp
                    + "  •  Perangkat aktif: " + cur.activeDevices() + " / " + cur.maxDevices()
                    + "  •  Device ini: " + licenseService.currentDevice().deviceLabel());
        };
        syncLicUi.run();
        licMeta.getStyle().set("font-size", "0.84rem").set("color", "var(--kop-muted)");

        Grid<RegisteredDevice> devGrid = new Grid<>();
        devGrid.addThemeVariants(GridVariant.LUMO_ROW_STRIPES, GridVariant.LUMO_NO_BORDER, GridVariant.LUMO_COMPACT);
        devGrid.setAllRowsVisible(true);
        devGrid.addColumn(RegisteredDevice::deviceLabel).setHeader("Label Perangkat").setFlexGrow(1);
        devGrid.addColumn(RegisteredDevice::hostname).setHeader("Hostname").setWidth("140px").setFlexGrow(0);
        devGrid.addColumn(RegisteredDevice::osName).setHeader("OS").setWidth("120px").setFlexGrow(0);
        devGrid.addColumn(RegisteredDevice::appVersion).setHeader("Versi").setWidth("100px").setFlexGrow(0);
        devGrid.addComponentColumn(d -> {
            Span b = new Span(d.isActive() ? "Aktif" : "Dinonaktifkan");
            b.addClassName(d.isActive() ? "kop-badge-ok" : "kop-badge-warn");
            return b;
        }).setHeader("Status").setWidth("120px").setFlexGrow(0);
        devGrid.setItems(licenseService.listRegisteredDevices());

        Button recheckLicBtn = new Button("Periksa Lisensi Sekarang", VaadinIcon.REFRESH.create(), e -> {
            LicenseState updated = licenseService.refreshNow();
            syncLicUi.run();
            devGrid.setItems(licenseService.listRegisteredDevices());
            Notification.show("Status lisensi: " + updated.status().label(), 3500, Notification.Position.TOP_END)
                    .addThemeVariants(updated.isAllowed() ? NotificationVariant.LUMO_SUCCESS : NotificationVariant.LUMO_ERROR);
        });
        recheckLicBtn.addThemeVariants(ButtonVariant.LUMO_SMALL, ButtonVariant.LUMO_PRIMARY);

        HorizontalLayout licTop = new HorizontalLayout(licBadge, licMeta, recheckLicBtn);
        licTop.setWidthFull();
        licTop.setAlignItems(Alignment.CENTER);
        licTop.expand(licMeta);
        licTop.getStyle().set("margin-bottom", "0.75rem").set("flex-wrap", "wrap").set("gap", "0.5rem");

        licCard.add(licTitle, licTop, devGrid);

        wrapper.add(card, licCard);
        return wrapper;
    }

    private Div buildSaldoAwalPanel() {
        Div wrapper = new Div();
        wrapper.setWidthFull();

        Div card = new Div();
        card.addClassName("kop-card");

        H3 title = new H3("Penyesuaian Saldo Awal Neraca (31 Des Tahun Sebelumnya)");
        title.getStyle().set("margin", "0 0 0.4rem 0").set("font-size", "1rem");

        IntegerField fyField = new IntegerField("Tahun Buku");
        fyField.setValue(LocalDate.now().getYear());
        fyField.setMin(2020);
        fyField.setMax(2100);
        fyField.setWidth("120px");

        Div statusBanner = new Div();
        statusBanner.getStyle().set("margin", "0.5rem 0 0.75rem 0");

        Div lockedBox = new Div();
        lockedBox.getStyle()
                .set("background", "#f8fafc")
                .set("border", "1px solid #e2e8f0")
                .set("border-radius", "8px")
                .set("padding", "0.75rem 1rem")
                .set("margin-bottom", "1rem");

        Map<String, String> editableLabels = new LinkedHashMap<>();
        editableLabels.put("1101", "1101 — Kas Tunai (Aktiva)");
        editableLabels.put("1102", "1102 — Bank BRI (Aktiva)");
        editableLabels.put("2202", "2202 — Cadangan Resiko / CRPPU");
        editableLabels.put("2103", "2103 — Utang PPh");
        editableLabels.put("2301", "2301 — Dana Pengurus");
        editableLabels.put("2302", "2302 — Dana Karyawan");
        editableLabels.put("2303", "2303 — Dana Pendidikan");
        editableLabels.put("2304", "2304 — Dana Sosial");
        editableLabels.put("2305", "2305 — Dana Pemb. Daerah Kerja");
        editableLabels.put("2306", "2306 — Penyisihan Insentif P & BP");
        editableLabels.put("3201", "3201 — Dana Cadangan (Penyeimbang Ekuitas)");

        Map<String, NumberField> fieldByCode = new LinkedHashMap<>();
        FormLayout form = new FormLayout();
        form.setResponsiveSteps(new FormLayout.ResponsiveStep("0", 1), new FormLayout.ResponsiveStep("700px", 2));
        for (Map.Entry<String, String> entry : editableLabels.entrySet()) {
            NumberField nf = new NumberField(entry.getValue());
            nf.setStep(1000);
            nf.setValue(0.0);
            if (!"3201".equals(entry.getKey())) nf.setMin(0);
            fieldByCode.put(entry.getKey(), nf);
            form.add(nf);
        }

        Span totalAktivaLbl = new Span("Total Aktiva: Rp 0");
        Span totalPasivaLbl = new Span("Total Kewajiban & Ekuitas: Rp 0");
        Span selisihLbl = new Span("Selisih: Rp 0");
        selisihLbl.getStyle().set("font-weight", "700");

        HorizontalLayout totalsBar = new HorizontalLayout(totalAktivaLbl, totalPasivaLbl, selisihLbl);
        totalsBar.setSpacing(true);
        totalsBar.getStyle().set("margin", "0.75rem 0").set("padding", "0.6rem 0.9rem")
                .set("background", "#f1f5f9").set("border-radius", "6px");

        TextField reasonField = new TextField("Alasan Penyesuaian (wajib)");
        reasonField.setWidthFull();
        reasonField.setPlaceholder("Misal: Input saldo akhir Neraca RAT 31 Des 2025 dari buku besar");

        Button btnAutoBalance = new Button("Hitung Otomatis Dana Cadangan (3201)", VaadinIcon.CALC.create());
        Button btnSave = new Button("Simpan Saldo Awal", VaadinIcon.CHECK.create());
        btnSave.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        Button btnReload = new Button("Muat Ulang", VaadinIcon.REFRESH.create());

        boolean canEdit = authContext.getAuthenticatedUser(UserDetails.class)
                .map(u -> u.getAuthorities().stream().anyMatch(a ->
                        a.getAuthority().equals("ROLE_BENDAHARA") || a.getAuthority().equals("ROLE_KETUA")))
                .orElse(false);
        btnSave.setEnabled(canEdit);
        btnAutoBalance.setEnabled(canEdit);

        final ExcelMigrationService.OpeningBalanceSnapshot[] currentSnap = {null};

        Runnable recalcTotals = () -> {
            ExcelMigrationService.OpeningBalanceSnapshot snap = currentSnap[0];
            if (snap == null) return;
            long piutang = snap.lockedSubledgerAccounts().getOrDefault("1201", Money.ZERO).rupiah();
            long aktiva = piutang + Math.round(nz(fieldByCode.get("1101"))) + Math.round(nz(fieldByCode.get("1102")));
            long pasiva = snap.lockedSubledgerAccounts().getOrDefault("3101", Money.ZERO).rupiah()
                    + snap.lockedSubledgerAccounts().getOrDefault("3102", Money.ZERO).rupiah()
                    + snap.lockedSubledgerAccounts().getOrDefault("3103", Money.ZERO).rupiah()
                    + snap.lockedSubledgerAccounts().getOrDefault("2101", Money.ZERO).rupiah()
                    + snap.lockedSubledgerAccounts().getOrDefault("2201", Money.ZERO).rupiah()
                    + snap.lockedSubledgerAccounts().getOrDefault("2102", Money.ZERO).rupiah();
            for (String code : List.of("2202", "2103", "2301", "2302", "2303", "2304", "2305", "2306", "3201")) {
                pasiva += Math.round(nz(fieldByCode.get(code)));
            }
            long selisih = aktiva - pasiva;
            totalAktivaLbl.setText("Total Aktiva: " + Money.of(aktiva).formatRupiah());
            totalPasivaLbl.setText("Total Kewajiban & Ekuitas: " + Money.of(pasiva).formatRupiah());
            selisihLbl.setText("Selisih: " + Money.of(selisih).formatRupiah());
            selisihLbl.getStyle().set("color", selisih == 0L ? "#15803d" : "#b91c1c");
        };

        for (NumberField nf : fieldByCode.values()) {
            nf.addValueChangeListener(ev -> recalcTotals.run());
        }

        Runnable loadSnapshot = () -> {
            int fy = fyField.getValue() == null ? LocalDate.now().getYear() : fyField.getValue();
            ExcelMigrationService.OpeningBalanceSnapshot snap = migrationService.getOpeningBalanceSnapshot(fy);
            currentSnap[0] = snap;

            statusBanner.removeAll();
            if (snap.provisional()) {
                Paragraph warn = new Paragraph("Saldo Awal " + snap.voucherNo() + " masih bersifat SEMENTARA (Provisional). "
                        + "Silakan masukkan saldo Kas Tunai, Bank BRI, CRPPU, Dana-dana, dan Dana Cadangan sesuai Neraca 31 Des " + (fy - 1) + ". "
                        + "Transaksi operasional tahun " + fy + " tidak akan terganggu.");
                warn.getStyle().set("background", "#fef3c7").set("color", "#92400e")
                        .set("padding", "0.6rem 0.9rem").set("border-radius", "6px").set("margin", "0");
                statusBanner.add(warn);
            } else {
                Paragraph ok = new Paragraph("Saldo Awal " + snap.voucherNo() + " tersimpan & seimbang.");
                ok.getStyle().set("background", "#dcfce7").set("color", "#166534")
                        .set("padding", "0.5rem 0.9rem").set("border-radius", "6px").set("margin", "0");
                statusBanner.add(ok);
            }

            lockedBox.removeAll();
            H4 lh = new H4("Akun Sub-Ledger Terkunci (Tidak Diubah Manual)");
            lh.getStyle().set("margin", "0 0 0.4rem 0").set("font-size", "0.85rem");
            lockedBox.add(lh);
            lockedBox.add(summaryRow("1201 — Piutang SP Anggota", snap.lockedSubledgerAccounts().getOrDefault("1201", Money.ZERO).formatRupiah()));
            lockedBox.add(summaryRow("3101 — Simpanan Pokok", snap.lockedSubledgerAccounts().getOrDefault("3101", Money.ZERO).formatRupiah()));
            lockedBox.add(summaryRow("3102 — Simpanan Wajib", snap.lockedSubledgerAccounts().getOrDefault("3102", Money.ZERO).formatRupiah()));
            lockedBox.add(summaryRow("3103 — SWK", snap.lockedSubledgerAccounts().getOrDefault("3103", Money.ZERO).formatRupiah()));
            lockedBox.add(summaryRow("2101 — Simpanan Sukarela", snap.lockedSubledgerAccounts().getOrDefault("2101", Money.ZERO).formatRupiah()));
            lockedBox.add(summaryRow("2201 — CRPJAK / APJAK", snap.lockedSubledgerAccounts().getOrDefault("2201", Money.ZERO).formatRupiah()));
            lockedBox.add(summaryRow("2102 — Hutang Komparador (Pihak III)", snap.lockedSubledgerAccounts().getOrDefault("2102", Money.ZERO).formatRupiah()));

            for (Map.Entry<String, NumberField> entry : fieldByCode.entrySet()) {
                entry.getValue().setValue((double) snap.editableAccounts().getOrDefault(entry.getKey(), Money.ZERO).rupiah());
            }
            recalcTotals.run();
        };

        btnAutoBalance.addClickListener(e -> {
            ExcelMigrationService.OpeningBalanceSnapshot snap = currentSnap[0];
            if (snap == null) return;
            long piutang = snap.lockedSubledgerAccounts().getOrDefault("1201", Money.ZERO).rupiah();
            long aktiva = piutang + Math.round(nz(fieldByCode.get("1101"))) + Math.round(nz(fieldByCode.get("1102")));
            long otherPasiva = snap.lockedSubledgerAccounts().getOrDefault("3101", Money.ZERO).rupiah()
                    + snap.lockedSubledgerAccounts().getOrDefault("3102", Money.ZERO).rupiah()
                    + snap.lockedSubledgerAccounts().getOrDefault("3103", Money.ZERO).rupiah()
                    + snap.lockedSubledgerAccounts().getOrDefault("2101", Money.ZERO).rupiah()
                    + snap.lockedSubledgerAccounts().getOrDefault("2201", Money.ZERO).rupiah()
                    + snap.lockedSubledgerAccounts().getOrDefault("2102", Money.ZERO).rupiah();
            for (String code : List.of("2202", "2103", "2301", "2302", "2303", "2304", "2305", "2306")) {
                otherPasiva += Math.round(nz(fieldByCode.get(code)));
            }
            fieldByCode.get("3201").setValue((double) (aktiva - otherPasiva));
            recalcTotals.run();
        });

        btnReload.addClickListener(e -> loadSnapshot.run());
        fyField.addValueChangeListener(e -> loadSnapshot.run());

        btnSave.addClickListener(e -> {
            try {
                int fy = fyField.getValue() == null ? LocalDate.now().getYear() : fyField.getValue();
                Map<String, Money> updates = new LinkedHashMap<>();
                for (Map.Entry<String, NumberField> entry : fieldByCode.entrySet()) {
                    updates.put(entry.getKey(), Money.of(Math.round(nz(entry.getValue()))));
                }
                String actor = authContext.getAuthenticatedUser(UserDetails.class)
                        .map(UserDetails::getUsername).orElse("bendahara");
                migrationService.updateOpeningBalances(fy, updates, reasonField.getValue(), actor);
                reasonField.clear();
                loadSnapshot.run();
                Notification.show("Saldo Awal " + fy + " berhasil diperbarui & audit log tercatat.",
                        4000, Notification.Position.TOP_CENTER)
                        .addThemeVariants(NotificationVariant.LUMO_SUCCESS);
            } catch (DomainException ex) {
                Notification.show(ex.getMessage(), 5000, Notification.Position.TOP_CENTER)
                        .addThemeVariants(NotificationVariant.LUMO_ERROR);
            }
        });

        loadSnapshot.run();

        HorizontalLayout actions = new HorizontalLayout(btnAutoBalance, btnSave, btnReload);
        actions.setSpacing(true);
        card.add(title, fyField, statusBanner, lockedBox, form, totalsBar, reasonField, actions);
        if (!canEdit) {
            Paragraph roleHint = new Paragraph("Hanya Bendahara atau Ketua yang dapat menyimpan perubahan Saldo Awal.");
            roleHint.getStyle().set("font-size", "0.8rem").set("color", "#64748b");
            card.add(roleHint);
        }
        wrapper.add(card);
        return wrapper;
    }

    private Div summaryRow(String label, String value) {
        Div row = new Div();
        row.getStyle()
                .set("display", "flex")
                .set("justify-content", "space-between")
                .set("padding", "0.35rem 0")
                .set("border-bottom", "1px solid #e2e8f0")
                .set("font-size", "0.85rem");
        Span v = new Span(value);
        v.getStyle().set("font-weight", "600").set("font-variant-numeric", "tabular-nums");
        row.add(new Span(label), v);
        return row;
    }

    private NumberField rupiahNumber(String label, long initial) {
        NumberField f = new NumberField(label);
        f.setValue((double) initial);
        f.setMin(0);
        f.setStep(1000);
        return f;
    }

    private NumberField pctNumber(String label, double initial) {
        NumberField f = new NumberField(label);
        f.setValue(initial);
        f.setMin(0);
        f.setStep(0.1);
        return f;
    }

    private double nz(NumberField f) {
        return f.getValue() == null ? 0.0 : f.getValue();
    }
}
