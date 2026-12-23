package id.kopds.kopkokobow.ui.pengaturan;

import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.component.formlayout.FormLayout;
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
import com.vaadin.flow.component.textfield.NumberField;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import com.vaadin.flow.server.streams.DownloadHandler;
import com.vaadin.flow.spring.security.AuthenticationContext;
import id.kopds.kopkokobow.reporting.application.ExcelMigrationService;
import id.kopds.kopkokobow.reporting.domain.ExcelImportPreview;
import id.kopds.kopkokobow.reporting.domain.ExcelImportResult;
import id.kopds.kopkokobow.settings.application.DatabaseBackupService;
import id.kopds.kopkokobow.settings.application.PolicySettingsService;
import id.kopds.kopkokobow.settings.domain.KoperasiPolicy;
import id.kopds.kopkokobow.shared.domain.DomainException;
import id.kopds.kopkokobow.shared.domain.Money;
import id.kopds.kopkokobow.ui.layout.MainLayout;
import jakarta.annotation.security.PermitAll;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.userdetails.UserDetails;

import java.time.LocalDate;
import java.nio.file.Path;

@Route(value = "pengaturan", layout = MainLayout.class)
@PageTitle("Pengaturan & Import | Koperasi DS")
@PermitAll
public class PengaturanImportView extends VerticalLayout {

    private final transient PolicySettingsService policyService;
    private final transient ExcelMigrationService migrationService;
    private final transient DatabaseBackupService backupService;
    private final transient AuthenticationContext authContext;
    private final String defaultExcelDir;

    public PengaturanImportView(
            PolicySettingsService policyService,
            ExcelMigrationService migrationService,
            DatabaseBackupService backupService,
            AuthenticationContext authContext,
            @Value("${kopkokobow.default-excel-dir}") String defaultExcelDir
    ) {
        this.policyService = policyService;
        this.migrationService = migrationService;
        this.backupService = backupService;
        this.authContext = authContext;
        this.defaultExcelDir = defaultExcelDir;

        addClassName("kop-page");
        setSpacing(true);
        setPadding(false);

        Tab tabAturan = new Tab(VaadinIcon.SLIDERS.create(), new Span("Aturan Koperasi"));
        Tab tabImport = new Tab(VaadinIcon.FILE_TABLE.create(), new Span("Import Data Excel 2026"));
        Tab tabBackup = new Tab(VaadinIcon.DATABASE.create(), new Span("Backup Database"));

        Tabs tabs = new Tabs(tabAturan, tabImport, tabBackup);
        tabs.setWidthFull();

        Div content = new Div();
        content.setWidthFull();

        Div panelAturan = buildAturanPanel();
        Div panelImport = buildImportPanel();
        Div panelBackup = buildBackupPanel();
        panelImport.setVisible(false);
        panelBackup.setVisible(false);

        content.add(panelAturan, panelImport, panelBackup);

        tabs.addSelectedChangeListener(e -> {
            panelAturan.setVisible(e.getSelectedTab() == tabAturan);
            panelImport.setVisible(e.getSelectedTab() == tabImport);
            panelBackup.setVisible(e.getSelectedTab() == tabBackup);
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
        NumberField bungaPendek = pctNumber("Bunga Jangka Pendek 3X/6X (%/bln)", p.bungaJangkaPendekPersen());
        ComboBox<String> metodeBunga = new ComboBox<>("Metode Bunga");
        metodeBunga.setItems("FLAT", "MENURUN");
        metodeBunga.setValue(p.metodeBunga());
        NumberField swkPct = pctNumber("Potongan SWK (%)", p.swkPinjamanPersen());
        NumberField asuransiPct = pctNumber("Asuransi Perlindungan Pinj. Uang (%)", p.asuransiPinjamanPersen());
        NumberField admPerBln = pctNumber("Adm Pinjaman per Bulan Tenor (%, tenor ÷ 10)", p.admPerBulanPersen());
        NumberField admMin = pctNumber("Adm Pinjaman Minimum (%)", p.admMinPersen());
        NumberField admMax = pctNumber("Adm Pinjaman Maksimum (%)", p.admMaxPersen());
        NumberField crppuPerBln = pctNumber("CRPPU per Bulan Tenor (%)", p.crppuPerBulanPersen());
        NumberField crppuMin = pctNumber("CRPPU Minimum (%)", p.crppuMinPersen());
        NumberField crppuMax = pctNumber("CRPPU Maksimum (%)", p.crppuMaxPersen());
        NumberField batasAcc = rupiahNumber("Batas Pengeluaran Wajib ACC Ketua (Rp)", p.batasAccKetua().rupiah());

        FormLayout f2 = new FormLayout(
                bungaReg, bungaPendek, metodeBunga,
                swkPct, asuransiPct, admPerBln,
                admMin, admMax, batasAcc,
                crppuPerBln, crppuMin, crppuMax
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
        cShu.add(shuHdr, f3);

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
                        nz(admMin),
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
                        nz(shuInsentif)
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
        Div card = new Div();
        card.addClassName("kop-card");
        card.setWidthFull();

        H3 title = new H3("Import Data Awal 2026 dari 6 File Excel Asli");
        title.getStyle().set("margin", "0 0 0.35rem 0");
        Paragraph desc = new Paragraph(
                "Membaca Nominatif Simpanan Anggota (TA 2026), Kontrol Simpanan Wajib & CRPJAK (TA 2026), "
                        + "Nominatif Utang Anggota (TA2026 — otomatis berhenti sebelum arsip 2025), dan Tabelaris Kas Keluar (2026) "
                        + "lalu membuat jurnal Saldo Awal 2026 yang dijamin SEIMBANG (Selisih Rp 0)."
        );
        desc.getStyle().set("color", "var(--kop-muted)").set("font-size", "0.85rem");

        TextField folderField = new TextField("Folder File Excel (.xlsx)");
        folderField.setValue(defaultExcelDir);
        folderField.setWidthFull();

        NumberField kasAwalField = rupiahNumber("Saldo Awal Kas Tunai (Rp, opsional)", 0);
        NumberField briAwalField = rupiahNumber("Saldo Awal Bank BRI (Rp, opsional)", 0);
        FormLayout saldoForm = new FormLayout(kasAwalField, briAwalField);

        Div previewArea = new Div();
        previewArea.getStyle().set("margin-top", "1rem");

        Button previewBtn = new Button("Cek Data Excel", VaadinIcon.EYE.create());
        Button importBtn = new Button("Jalankan Import Saldo Awal 2026", VaadinIcon.UPLOAD.create());
        importBtn.addThemeVariants(ButtonVariant.LUMO_PRIMARY);

        previewBtn.addClickListener(e -> {
            try {
                ExcelImportPreview pv = migrationService.previewFromDirectory(Path.of(folderField.getValue()));
                previewArea.removeAll();
                previewArea.add(renderPreview(pv));
            } catch (Exception ex) {
                Notification.show("Gagal membaca Excel: " + ex.getMessage(), 5000, Notification.Position.TOP_CENTER)
                        .addThemeVariants(NotificationVariant.LUMO_ERROR);
            }
        });

        importBtn.addClickListener(e -> {
            try {
                String actor = authContext.getAuthenticatedUser(UserDetails.class)
                        .map(UserDetails::getUsername).orElse("system");
                ExcelImportResult res = migrationService.executeImport(
                        Path.of(folderField.getValue()),
                        Money.of(Math.round(nz(kasAwalField))),
                        Money.of(Math.round(nz(briAwalField))),
                        actor
                );
                previewArea.removeAll();
                previewArea.add(renderImportResult(res));
                Notification.show("Import Excel 2026 berhasil & Neraca SEIMBANG (Rp 0)!", 4500, Notification.Position.TOP_END)
                        .addThemeVariants(NotificationVariant.LUMO_SUCCESS);
            } catch (Exception ex) {
                Notification.show("Import gagal: " + ex.getMessage(), 6000, Notification.Position.TOP_CENTER)
                        .addThemeVariants(NotificationVariant.LUMO_ERROR);
            }
        });

        HorizontalLayout actions = new HorizontalLayout(previewBtn, importBtn);
        card.add(title, desc, folderField, saldoForm, actions, previewArea);
        return card;
    }

    private Div renderPreview(ExcelImportPreview pv) {
        Div box = new Div();
        box.getStyle().set("background", "#f8fafc").set("border", "1px solid var(--kop-border)")
                .set("border-radius", "10px").set("padding", "1rem");
        H3 h = new H3("Ringkasan Data Excel 2026");
        h.getStyle().set("margin", "0 0 0.65rem 0").set("font-size", "0.95rem");

        Div rows = new Div();
        rows.add(
                summaryRow("Anggota Aktif (Nominatif Simpanan TA 2026)", pv.members().size() + " orang"),
                summaryRow("Catatan Pembayaran Iuran 2026", pv.duesEntries().size() + " bulan-anggota"),
                summaryRow("Total Simpanan Pokok", Money.of(pv.sumPokok()).formatRupiah()),
                summaryRow("Total Simpanan Wajib", Money.of(pv.sumWajib()).formatRupiah()),
                summaryRow("Total SWK", Money.of(pv.sumSwk()).formatRupiah()),
                summaryRow("Total Simpanan Sukarela", Money.of(pv.sumSukarela()).formatRupiah()),
                summaryRow("Total Cadangan CRPJAK / DAUK", Money.of(pv.sumCrpjak()).formatRupiah()),
                summaryRow("Total Seluruh Simpanan", Money.of(pv.totalSimpanan()).formatRupiah()),
                summaryRow("Pinjaman Carryover Des 2025 (" + pv.carryoverLoans().size() + " PK)", Money.of(pv.sumCarryoverSisaDes2025()).formatRupiah()),
                summaryRow("Pinjaman Baru 2026 (" + pv.new2026Loans().size() + " PK)", Money.of(pv.sumNew2026Pokok()).formatRupiah()),
                summaryRow("Tranche Komparador Terdeteksi", pv.komparadorTranches().size() + " tranche")
        );
        box.add(h, rows);
        if (!pv.warnings().isEmpty()) {
            Div warn = new Div();
            warn.getStyle().set("margin-top", "0.65rem").set("font-size", "0.78rem").set("color", "var(--kop-warning)");
            for (String w : pv.warnings()) {
                warn.add(new Div("⚠ " + w));
            }
            box.add(warn);
        }
        return box;
    }

    private Div renderImportResult(ExcelImportResult r) {
        Div box = new Div();
        box.getStyle().set("background", "var(--kop-success-soft)").set("border", "1px solid #a7f3d0")
                .set("border-radius", "10px").set("padding", "1rem");
        H3 h = new H3("Import Selesai — Jurnal " + r.openingVoucherNo());
        h.getStyle().set("margin", "0 0 0.65rem 0").set("color", "var(--kop-success)").set("font-size", "0.95rem");
        box.add(h,
                summaryRow("Anggota Diimpor", r.memberCount() + " anggota"),
                summaryRow("Riwayat Iuran 2026", r.duesCount() + " entri"),
                summaryRow("Pinjaman Carryover + Baru 2026", r.carryoverLoanCount() + " + " + r.new2026LoanCount() + " PK"),
                summaryRow("Lender & Tranche Komparador", r.komparadorLenderCount() + " lender (" + r.komparadorTrancheCount() + " tranche)"),
                summaryRow("Total Piutang Carryover", r.totalPiutangCarryover().formatRupiah()),
                summaryRow("Total Simpanan Anggota", r.totalSimpanan().formatRupiah()),
                summaryRow("Dana Cadangan Penyeimbang", r.danaCadanganBalancing().formatRupiah()),
                summaryRow("Status Neraca", (r.neracaBalanced() ? "SEIMBANG" : "TIDAK SEIMBANG") + " (Selisih " + r.neracaSelisih().formatRupiah() + ")")
        );
        return box;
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
