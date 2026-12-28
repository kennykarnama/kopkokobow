package id.kopds.kopkokobow.ui.components;

import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.checkbox.Checkbox;
import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.component.datepicker.DatePicker;
import com.vaadin.flow.component.details.Details;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.html.Anchor;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.Paragraph;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.notification.NotificationVariant;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.server.streams.DownloadHandler;
import id.kopds.kopkokobow.reporting.application.MonthlyHandoverBundleService;
import id.kopds.kopkokobow.reporting.application.PeriodGovernanceService;
import id.kopds.kopkokobow.reporting.application.ReportingQueryService;
import id.kopds.kopkokobow.reporting.domain.KomparadorAgreementData;
import id.kopds.kopkokobow.reporting.domain.MonthlyAttachmentItem;
import id.kopds.kopkokobow.reporting.domain.MonthlyBundleOptions;
import id.kopds.kopkokobow.reporting.domain.MonthlyBundlePreview;
import id.kopds.kopkokobow.reporting.domain.PeriodDriftStatus;
import id.kopds.kopkokobow.reporting.domain.PeriodSnapshotSummary;
import id.kopds.kopkokobow.shared.domain.DomainException;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * Reusable UI panel for generating the monthly handover PDF packet
 * plus explicit period lock, versioned snapshots (v1, v2, ...), and Bendahara/Ketua revision audit.
 */
public class BundelBulananPanel extends VerticalLayout {

    private static final String PDF_MIME = "application/pdf";
    private static final String[] MONTHS_FULL = {
            "", "Januari", "Februari", "Maret", "April", "Mei", "Juni",
            "Juli", "Agustus", "September", "Oktober", "November", "Desember"
    };
    private static final String[] ROMAN = {
            "I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X", "XI", "XII"
    };

    private final transient MonthlyHandoverBundleService bundleService;
    private final transient ReportingQueryService reportingService;
    private final transient PeriodGovernanceService governanceService;
    private final boolean canManageLock;
    private final String actor;
    private final int initialYear;
    private final int initialMonth;

    private final ComboBox<Integer> monthCombo = new ComboBox<>("Bulan");
    private final ComboBox<Integer> yearCombo = new ComboBox<>("Tahun");
    private final ComboBox<String> recipientCombo = new ComboBox<>("Tujuan Cover");
    private final ComboBox<Integer> versionCombo = new ComboBox<>("Versi Cetak");

    private final TextField noKasMasukField = new TextField("No. Kas Masuk (M)");
    private final TextField noKasKeluarField = new TextField("No. Kas Keluar (K)");
    private final TextField noBuktiField = new TextField("No. Bukti Penerimaan Kas");
    private final DatePicker tglBayar = new DatePicker("Tanggal Pembayaran");
    private final DatePicker tglBuku = new DatePicker("Tanggal Pembukuan / TTD");
    private final TextField ketuaField = new TextField("Nama Ketua");
    private final TextField bendaharaField = new TextField("Nama Bendahara");
    private final TextField kotaField = new TextField("Kota TTD");

    private final Checkbox cbBpk = new Checkbox("Bukti Penerimaan Uang Kas", true);
    private final Checkbox cbDp = new Checkbox("Daftar Pinjaman Uang Anggota", true);
    private final Checkbox cbMasuk = new Checkbox("Tabelaris Kas Masuk", true);
    private final Checkbox cbKeluar = new Checkbox("Tabelaris Kas Keluar", true);
    private final Checkbox cbKmp = new Checkbox("Surat Perjanjian Pihak Ketiga (jika ada)", true);
    private final Checkbox cbKmpSched = new Checkbox("Lampiran Jadwal Angsuran P3", true);
    private final Checkbox cbAtt = new Checkbox("Lampiran Nota & Bukti (1 foto per A4)", true);
    private final Checkbox cbSig = new Checkbox("Tanda Tangan Serah Terima di Cover", true);

    private final Div lockBar = new Div();
    private final Div previewBox = new Div();
    private boolean updatingVersions = false;

    public BundelBulananPanel(
            MonthlyHandoverBundleService bundleService,
            ReportingQueryService reportingService,
            PeriodGovernanceService governanceService,
            boolean canManageLock,
            String actor,
            int initialYear,
            int initialMonth
    ) {
        this.bundleService = bundleService;
        this.reportingService = reportingService;
        this.governanceService = governanceService;
        this.canManageLock = canManageLock;
        this.actor = actor == null ? "system" : actor;
        this.initialYear = initialYear;
        this.initialMonth = Math.max(1, Math.min(12, initialMonth));

        setPadding(false);
        setSpacing(true);
        setWidthFull();

        monthCombo.setItems(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12);
        monthCombo.setItemLabelGenerator(m -> MONTHS_FULL[m]);
        monthCombo.setValue(this.initialMonth);
        monthCombo.setWidth("150px");

        List<Integer> years = reportingService.listFiscalYears();
        yearCombo.setItems(years);
        yearCombo.setValue(years.contains(this.initialYear) ? this.initialYear : years.getFirst());
        yearCombo.setWidth("110px");

        recipientCombo.setItems("UNTUK SEKRETARIS KSP DHS", "UNTUK KETUA KSP DHS", "ARSIP BENDAHARA KSP DHS");
        recipientCombo.setAllowCustomValue(true);
        recipientCombo.addCustomValueSetListener(e -> recipientCombo.setValue(e.getDetail()));
        recipientCombo.setValue("UNTUK SEKRETARIS KSP DHS");
        recipientCombo.setWidthFull();
        recipientCombo.getStyle().set("min-width", "220px");

        versionCombo.setWidth("205px");
        versionCombo.setItemLabelGenerator(v -> v == null || v <= 0 ? "Live (Data Saat Ini)" : "Versi v" + v + " (Terkunci)");
        versionCombo.addValueChangeListener(e -> {
            if (updatingVersions) return;
            refreshPreviewOnly();
        });

        HorizontalLayout topRow = new HorizontalLayout(monthCombo, yearCombo, recipientCombo, versionCombo);
        topRow.setWidthFull();
        topRow.setSpacing(true);
        topRow.setFlexGrow(1, recipientCombo);
        topRow.getStyle().set("flex-wrap", "wrap").set("row-gap", "0.5rem");

        lockBar.setWidthFull();
        previewBox.addClassName("kop-summary-box");
        previewBox.setWidthFull();
        previewBox.getStyle().set("margin", "0");

        Div chkGrid = new Div(cbBpk, cbDp, cbMasuk, cbKeluar, cbKmp, cbKmpSched, cbAtt, cbSig);
        chkGrid.setWidthFull();
        chkGrid.getStyle()
                .set("display", "grid")
                .set("grid-template-columns", "repeat(auto-fit, minmax(245px, 1fr))")
                .set("gap", "0.35rem 1rem")
                .set("padding", "0.7rem 0.9rem")
                .set("background", "#f8fafc")
                .set("border", "1px solid var(--kop-border)")
                .set("border-radius", "10px");
        cbKmp.addValueChangeListener(e -> cbKmpSched.setEnabled(Boolean.TRUE.equals(e.getValue())));

        noKasMasukField.setWidthFull();
        noKasKeluarField.setWidthFull();
        noBuktiField.setWidthFull();
        tglBayar.setWidthFull();
        tglBuku.setWidthFull();
        ketuaField.setValue(KomparadorAgreementData.DEFAULT_KETUA);
        ketuaField.setWidthFull();
        bendaharaField.setValue(KomparadorAgreementData.DEFAULT_BENDAHARA);
        bendaharaField.setWidthFull();
        kotaField.setValue(KomparadorAgreementData.DEFAULT_KOTA);
        kotaField.setWidthFull();

        noKasMasukField.addValueChangeListener(e -> {
            if (!e.isFromClient()) return;
            int fy = currentYear();
            int m = currentMonth();
            try {
                reportingService.saveNoKasOverride(fy, m, true, e.getValue());
                String eff = reportingService.getEffectiveNoKas(fy, m, true);
                noBuktiField.setValue(eff + " / Bend / " + ROMAN[m - 1] + " / " + fy);
            } catch (DomainException ex) {
                Notification.show(ex.getMessage(), 4500, Notification.Position.TOP_CENTER)
                        .addThemeVariants(NotificationVariant.LUMO_ERROR);
                noKasMasukField.setValue(reportingService.getEffectiveNoKas(fy, m, true));
            }
        });
        noKasKeluarField.addValueChangeListener(e -> {
            if (!e.isFromClient()) return;
            int fy = currentYear();
            int m = currentMonth();
            try {
                reportingService.saveNoKasOverride(fy, m, false, e.getValue());
            } catch (DomainException ex) {
                Notification.show(ex.getMessage(), 4500, Notification.Position.TOP_CENTER)
                        .addThemeVariants(NotificationVariant.LUMO_ERROR);
                noKasKeluarField.setValue(reportingService.getEffectiveNoKas(fy, m, false));
            }
        });

        Div advGrid = new Div(noKasMasukField, noKasKeluarField, noBuktiField, tglBayar, tglBuku, ketuaField, bendaharaField, kotaField);
        advGrid.getStyle()
                .set("display", "grid")
                .set("grid-template-columns", "repeat(auto-fit, minmax(210px, 1fr))")
                .set("gap", "0.6rem")
                .set("padding-top", "0.4rem");
        Details advDetails = new Details("Ubah No. Kas, No. Bukti, Tanggal & Penandatangan (Opsional)", advGrid);
        advDetails.setWidthFull();
        advDetails.setOpened(false);

        Anchor dlFull = dynamicPdfLink(
                "Unduh Bundel Lengkap (PDF Siap Cetak)",
                VaadinIcon.PRINT,
                () -> "bundel-laporan-dhs-" + currentYear() + "-" + String.format("%02d", currentMonth()) + versionSuffix() + ".pdf",
                () -> bundleService.generateFullBundlePdf(buildOptions(), selectedSnapshotVersion()),
                true
        );
        Anchor dlCover = dynamicPdfLink(
                "Unduh Cover Saja (1 Halaman)",
                VaadinIcon.FILE_TEXT_O,
                () -> "cover-laporan-dhs-" + currentYear() + "-" + String.format("%02d", currentMonth()) + versionSuffix() + ".pdf",
                () -> bundleService.generateCoverOnlyPdf(buildOptions(), selectedSnapshotVersion()),
                false
        );

        HorizontalLayout actions = new HorizontalLayout(dlFull, dlCover);
        actions.setSpacing(true);
        actions.getStyle().set("flex-wrap", "wrap").set("padding-top", "0.25rem");

        monthCombo.addValueChangeListener(e -> {
            syncDefaultsForPeriod();
            refreshAll();
        });
        yearCombo.addValueChangeListener(e -> {
            syncDefaultsForPeriod();
            refreshAll();
        });

        add(topRow, lockBar, previewBox, chkGrid, advDetails, actions);

        syncDefaultsForPeriod();
        refreshAll();
    }

    private void syncDefaultsForPeriod() {
        int fy = currentYear();
        int m = currentMonth();
        String noM = reportingService.getEffectiveNoKas(fy, m, true);
        String noK = reportingService.getEffectiveNoKas(fy, m, false);
        noKasMasukField.setPlaceholder(ReportingQueryService.defaultNoKas(m, true));
        noKasMasukField.setValue(noM);
        noKasKeluarField.setPlaceholder(ReportingQueryService.defaultNoKas(m, false));
        noKasKeluarField.setValue(noK);
        noBuktiField.setValue(noM + " / Bend / " + ROMAN[m - 1] + " / " + fy);
        tglBayar.setValue(LocalDate.of(fy, m, 2));
        tglBuku.setValue(LocalDate.of(fy, m, 3));
    }

    private void refreshAll() {
        int fy = currentYear();
        int m = currentMonth();
        PeriodDriftStatus drift = governanceService.inspectPeriodStatus(fy, m);

        boolean locked = drift.lock().isLocked();
        noKasMasukField.setReadOnly(locked || !canManageLock);
        noKasKeluarField.setReadOnly(locked || !canManageLock);

        updatingVersions = true;
        List<Integer> verItems = new ArrayList<>();
        if (drift.lock().isOpen() || drift.lock().isRevising()) {
            verItems.add(0); // Live
        }
        for (PeriodSnapshotSummary s : drift.allVersions()) {
            verItems.add(s.version());
        }
        if (verItems.isEmpty()) verItems.add(0);
        versionCombo.setItems(verItems);
        versionCombo.setValue(verItems.getFirst());
        versionCombo.setVisible(!drift.allVersions().isEmpty());
        updatingVersions = false;

        renderLockBar(drift);
        refreshPreviewOnly();
    }

    private void renderLockBar(PeriodDriftStatus drift) {
        lockBar.removeAll();
        var lock = drift.lock();
        int fy = lock.fiscalYear();
        int m = lock.periodMonth();

        Div bar = new Div();
        bar.setWidthFull();
        bar.getStyle()
                .set("display", "flex")
                .set("flex-wrap", "wrap")
                .set("align-items", "center")
                .set("justify-content", "space-between")
                .set("gap", "0.6rem")
                .set("padding", "0.65rem 0.9rem")
                .set("border-radius", "10px")
                .set("border", "1px solid var(--kop-border)");

        Span badge = new Span();
        badge.getStyle()
                .set("font-size", "0.75rem")
                .set("font-weight", "700")
                .set("padding", "0.2rem 0.55rem")
                .set("border-radius", "999px");

        Span info = new Span();
        info.getStyle().set("font-size", "0.8rem").set("color", "var(--kop-text)");

        HorizontalLayout left = new HorizontalLayout(badge, info);
        left.setAlignItems(Alignment.CENTER);
        left.setSpacing(false);
        left.getStyle().set("gap", "0.55rem").set("flex-wrap", "wrap");

        HorizontalLayout right = new HorizontalLayout();
        right.setAlignItems(Alignment.CENTER);
        right.setSpacing(false);
        right.getStyle().set("gap", "0.45rem");

        if (lock.isOpen()) {
            bar.getStyle().set("background", "#f0fdf4").set("border-color", "#bbf7d0");
            badge.setText("TERBUKA");
            badge.getStyle().set("background", "#dcfce7").set("color", "#166534");
            info.setText("Periode masih terbuka untuk input harian. Kunci saat laporan siap diserahterimakan.");
            if (canManageLock) {
                Button lockBtn = new Button("Kunci & Simpan v1", VaadinIcon.LOCK.create(),
                        e -> openLockConfirmDialog(fy, m, 1, null));
                lockBtn.addThemeVariants(ButtonVariant.LUMO_SMALL, ButtonVariant.LUMO_PRIMARY);
                lockBtn.getStyle().set("margin", "0");
                right.add(lockBtn);
            }
        } else if (lock.isLocked()) {
            bar.getStyle().set("background", "#eff6ff").set("border-color", "#bfdbfe");
            badge.setText("TERKUNCI v" + lock.currentVersion());
            badge.getStyle().set("background", "#1e3a8a").set("color", "#ffffff");
            String driftNote = drift.hasDrift()
                    ? "  •  ⚠ Terdeteksi selisih live: Masuk " + PeriodGovernanceService.formatSigned(drift.driftPenerimaan().rupiah())
                    + ", Keluar " + PeriodGovernanceService.formatSigned(drift.driftPengeluaran().rupiah())
                    : "  •  Sesuai arsip";
            info.setText("Dikunci oleh " + (lock.updatedBy() == null ? "-" : lock.updatedBy())
                    + " (" + (lock.updatedAt() == null ? "-" : lock.updatedAt()) + ")" + driftNote);
            if (canManageLock) {
                Button revBtn = new Button("Buka Revisi", VaadinIcon.UNLOCK.create(),
                        e -> openUnlockReasonDialog(fy, m, lock.currentVersion()));
                revBtn.addThemeVariants(ButtonVariant.LUMO_SMALL, ButtonVariant.LUMO_CONTRAST);
                revBtn.getStyle().set("margin", "0");
                right.add(revBtn);
            }
        } else {
            int nextV = lock.currentVersion() + 1;
            bar.getStyle().set("background", "#fffbeb").set("border-color", "#fcd34d");
            badge.setText("SEDANG REVISI (dari v" + lock.currentVersion() + ")");
            badge.getStyle().set("background", "#f59e0b").set("color", "#ffffff");
            String deltaTxt = drift.hasDrift()
                    ? "Selisih vs v" + lock.currentVersion() + ": Masuk "
                    + PeriodGovernanceService.formatSigned(drift.driftPenerimaan().rupiah())
                    + ", Keluar " + PeriodGovernanceService.formatSigned(drift.driftPengeluaran().rupiah())
                    : "Belum ada perubahan angka dari v" + lock.currentVersion();
            info.setText(deltaTxt + "  •  Alasan: " + (lock.lastReason() == null ? "-" : lock.lastReason()));
            if (canManageLock) {
                Button relockBtn = new Button("Simpan Revisi v" + nextV + " & Kunci", VaadinIcon.LOCK.create(),
                        e -> openLockConfirmDialog(fy, m, nextV, lock.lastReason()));
                relockBtn.addThemeVariants(ButtonVariant.LUMO_SMALL, ButtonVariant.LUMO_PRIMARY);
                relockBtn.getStyle().set("margin", "0");
                right.add(relockBtn);
            }
        }

        bar.add(left, right);
        lockBar.add(bar);
    }

    private void openLockConfirmDialog(int fy, int m, int nextVersion, String defaultReason) {
        Dialog d = new Dialog();
        d.setHeaderTitle((nextVersion == 1 ? "Kunci & Simpan v1" : "Simpan Revisi v" + nextVersion + " & Kunci")
                + " — " + MONTHS_FULL[m] + " " + fy);
        d.setWidth("460px");

        Paragraph p = new Paragraph(nextVersion == 1
                ? "Periode " + MONTHS_FULL[m] + " " + fy + " akan dikunci dan angka saat ini disimpan sebagai arsip permanen v1. Transaksi baru/void ke bulan ini akan diblokir kecuali dibuka melalui Buka Revisi."
                : "Versi lama tidak akan ditimpa. Sistem menyimpan snapshot permanen v" + nextVersion + " beserta selisih (delta) terhadap v" + (nextVersion - 1) + " dan mengunci bulan kembali.");
        p.getStyle().set("font-size", "0.84rem").set("margin", "0 0 0.6rem 0");

        TextField reasonField = new TextField(nextVersion == 1 ? "Catatan Serah Terima (Opsional)" : "Catatan Revisi");
        reasonField.setWidthFull();
        reasonField.setValue(defaultReason != null ? defaultReason : (nextVersion == 1 ? "Serah terima bulanan" : ""));

        d.add(new VerticalLayout(p, reasonField));
        d.getFooter().add(new Button("Batal", e -> d.close()));
        Button ok = new Button(nextVersion == 1 ? "Kunci & Simpan v1" : "Simpan v" + nextVersion + " & Kunci", e -> {
            try {
                PeriodSnapshotSummary saved = governanceService.lockAndSnapshot(fy, m, reasonField.getValue(), actor);
                d.close();
                Notification.show("Periode " + MONTHS_FULL[m] + " " + fy + " terkunci sebagai " + saved.versionLabel() + "!",
                                4000, Notification.Position.TOP_END)
                        .addThemeVariants(NotificationVariant.LUMO_SUCCESS);
                refreshAll();
            } catch (DomainException ex) {
                Notification.show(ex.getMessage(), 5000, Notification.Position.TOP_CENTER)
                        .addThemeVariants(NotificationVariant.LUMO_ERROR);
            }
        });
        ok.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        d.getFooter().add(ok);
        d.open();
    }

    private void openUnlockReasonDialog(int fy, int m, int currentVer) {
        Dialog d = new Dialog();
        d.setHeaderTitle("Buka Revisi — " + MONTHS_FULL[m] + " " + fy + " (v" + currentVer + ")");
        d.setWidth("460px");

        Paragraph p = new Paragraph("Membuka kunci bulan akan dicatat di Log Audit. Semua input/void selama status SEDANG REVISI akan terlacak dan tampil sebagai selisih (drift) bagi Sekretaris & Pengawas sampai disimpan menjadi v" + (currentVer + 1) + ".");
        p.getStyle().set("font-size", "0.84rem").set("margin", "0 0 0.6rem 0");

        TextField reasonField = new TextField("Alasan Revisi (Wajib)");
        reasonField.setPlaceholder("Mis. Koreksi angsuran #007 tgl 29 Mei");
        reasonField.setWidthFull();
        reasonField.setRequired(true);

        d.add(new VerticalLayout(p, reasonField));
        d.getFooter().add(new Button("Batal", e -> d.close()));
        Button ok = new Button("Buka Kunci & Mulai Revisi", e -> {
            try {
                governanceService.unlockForRevision(fy, m, reasonField.getValue(), actor);
                d.close();
                Notification.show("Periode dibuka untuk revisi. Seluruh perubahan dicatat di Log Audit.",
                                4500, Notification.Position.TOP_END)
                        .addThemeVariants(NotificationVariant.LUMO_CONTRAST);
                refreshAll();
            } catch (DomainException ex) {
                Notification.show(ex.getMessage(), 5000, Notification.Position.TOP_CENTER)
                        .addThemeVariants(NotificationVariant.LUMO_ERROR);
            }
        });
        ok.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        d.getFooter().add(ok);
        d.open();
    }

    private void refreshPreviewOnly() {
        int fy = currentYear();
        int m = currentMonth();
        Integer ver = selectedSnapshotVersion();
        MonthlyBundlePreview p = bundleService.preview(fy, m, ver);
        previewBox.removeAll();

        Div kpis = new Div();
        kpis.addClassName("kop-mini-grid");
        kpis.add(
                coloredMiniCard("1). PENERIMAAN", p.totalPenerimaan().formatRupiah(), "#15803d"),
                coloredMiniCard("2). PENGELUARAN", p.totalPengeluaran().formatRupiah(), "#b45309"),
                coloredMiniCard("Perjanjian Pihak Ke-3", p.komparadorAgreementCount() + " surat", "var(--kop-text)"),
                coloredMiniCard("Lampiran Nota / Bukti", p.attachmentCount() + " file", "var(--kop-text)")
        );
        previewBox.add(kpis);

        if (!p.komparadorSummaries().isEmpty()) {
            Paragraph kp = new Paragraph("Perjanjian P3: " + String.join(" • ", p.komparadorSummaries()));
            kp.getStyle().set("font-size", "0.78rem").set("margin", "0.45rem 0 0 0").set("color", "var(--kop-text)");
            previewBox.add(kp);
        }
        if (!p.attachments().isEmpty()) {
            String attList = p.attachments().stream()
                    .map(MonthlyAttachmentItem::fileName)
                    .reduce((a, b) -> a + ", " + b).orElse("");
            Paragraph ap = new Paragraph("Bukti terlampir: " + attList);
            ap.getStyle().set("font-size", "0.78rem").set("margin", "0.25rem 0 0 0").set("color", "var(--kop-muted)");
            previewBox.add(ap);
        } else {
            Paragraph ap = new Paragraph("Belum ada foto nota / bukti PDF pada " + MONTHS_FULL[m] + " " + fy + ".");
            ap.getStyle().set("font-size", "0.78rem").set("margin", "0.35rem 0 0 0").set("color", "var(--kop-muted)");
            previewBox.add(ap);
        }
    }

    private Integer selectedSnapshotVersion() {
        Integer v = versionCombo.getValue();
        return (v == null || v <= 0) ? null : v;
    }

    private String versionSuffix() {
        Integer v = selectedSnapshotVersion();
        return v == null ? "" : "-v" + v;
    }

    private MonthlyBundleOptions buildOptions() {
        int fy = currentYear();
        int m = currentMonth();
        if (canManageLock && !noKasMasukField.isReadOnly()) {
            String curM = reportingService.getEffectiveNoKas(fy, m, true);
            String curK = reportingService.getEffectiveNoKas(fy, m, false);
            if (!Objects.equals(curM, noKasMasukField.getValue())) {
                reportingService.saveNoKasOverride(fy, m, true, noKasMasukField.getValue());
            }
            if (!Objects.equals(curK, noKasKeluarField.getValue())) {
                reportingService.saveNoKasOverride(fy, m, false, noKasKeluarField.getValue());
            }
        }
        return new MonthlyBundleOptions(
                fy,
                m,
                recipientCombo.getValue(),
                noBuktiField.getValue(),
                tglBayar.getValue(),
                tglBuku.getValue(),
                ketuaField.getValue(),
                bendaharaField.getValue(),
                kotaField.getValue(),
                Boolean.TRUE.equals(cbBpk.getValue()),
                Boolean.TRUE.equals(cbDp.getValue()),
                Boolean.TRUE.equals(cbMasuk.getValue()),
                Boolean.TRUE.equals(cbKeluar.getValue()),
                Boolean.TRUE.equals(cbKmp.getValue()),
                Boolean.TRUE.equals(cbKmpSched.getValue()),
                Boolean.TRUE.equals(cbAtt.getValue()),
                Boolean.TRUE.equals(cbSig.getValue())
        );
    }

    private int currentYear() {
        return yearCombo.getValue() == null ? initialYear : yearCombo.getValue();
    }

    private int currentMonth() {
        return monthCombo.getValue() == null ? initialMonth : monthCombo.getValue();
    }

    private Div coloredMiniCard(String label, String value, String color) {
        Div mc = new Div();
        mc.addClassName("kop-mini-card");
        Div l = new Div(label);
        l.addClassName("kop-mini-label");
        Div v = new Div(value);
        v.addClassName("kop-mini-value");
        v.getStyle().set("color", color);
        mc.add(l, v);
        return mc;
    }

    private Anchor dynamicPdfLink(
            String label,
            VaadinIcon icon,
            Supplier<String> fileNameSupplier,
            Supplier<byte[]> bytesSupplier,
            boolean primary
    ) {
        DownloadHandler handler = event -> {
            byte[] bytes = bytesSupplier.get();
            event.attachment(fileNameSupplier.get());
            event.setContentType(PDF_MIME);
            event.setContentLength(bytes.length);
            event.getOutputStream().write(bytes);
        };
        Anchor a = new Anchor(handler, "");
        Button b = new Button(label, icon.create());
        b.addThemeVariants(primary ? ButtonVariant.LUMO_PRIMARY : ButtonVariant.LUMO_CONTRAST);
        b.getStyle().set("margin", "0");
        a.add(b);
        return a;
    }
}
