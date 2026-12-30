package id.kopds.kopkokobow.ui.components;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.checkbox.Checkbox;
import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.component.datepicker.DatePicker;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.notification.NotificationVariant;
import com.vaadin.flow.component.orderedlayout.FlexComponent;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.textfield.TextField;
import id.kopds.kopkokobow.lending.domain.LoanApplication;
import id.kopds.kopkokobow.membership.application.MembershipService;
import id.kopds.kopkokobow.membership.domain.Member;
import id.kopds.kopkokobow.reporting.domain.LoanApplicationFormData;
import id.kopds.kopkokobow.reporting.infrastructure.PdfReportWriter;
import id.kopds.kopkokobow.shared.domain.DomainException;

import java.time.LocalDate;
import java.util.Base64;

/**
 * Editable dialog for generating and downloading the official 2-page A4
 * Formulir Permohonan Daftar Pinjaman Uang / Membeli Barang PDF.
 */
public class LoanApplicationFormDialog extends Dialog {

    public LoanApplicationFormDialog(
            LoanApplication loan,
            Member member,
            MembershipService membershipService,
            PdfReportWriter pdfWriter,
            Runnable onProfileSaved
    ) {
        setHeaderTitle("Cetak Formulir Permohonan Pinjaman (A4)");
        setWidth("600px");
        setMaxWidth("96vw");

        LoanApplicationFormData initial = LoanApplicationFormData.from(loan, member);

        TextField alamatField = new TextField("Alamat");
        alamatField.setPlaceholder("Mis. Kel. Seketeng RT 17, Sumbawa Besar");
        alamatField.setValue(nz(initial.alamat()));
        alamatField.setWidthFull();

        TextField pekerjaanField = new TextField("Pekerjaan");
        pekerjaanField.setPlaceholder("Mis. PNS, Wiraswasta, Petani");
        pekerjaanField.setValue(nz(initial.pekerjaan()));
        pekerjaanField.setWidthFull();

        ComboBox<String> jenisKelaminCombo = new ComboBox<>("Jenis Kelamin");
        jenisKelaminCombo.setItems("Laki-laki", "Perempuan");
        jenisKelaminCombo.setClearButtonVisible(true);
        jenisKelaminCombo.setAllowCustomValue(false);
        if (initial.jenisKelamin() != null && !initial.jenisKelamin().isBlank()) {
            jenisKelaminCombo.setValue(initial.jenisKelamin());
        }
        jenisKelaminCombo.setWidthFull();

        TextField noHpField = new TextField("No. Telp / HP");
        noHpField.setPlaceholder("Mis. 081234567890");
        noHpField.setValue(nz(initial.noTelpHp()));
        noHpField.setWidthFull();

        TextField noUrutPinjamField = new TextField("No. Urut Daftar Pinjam");
        noUrutPinjamField.setValue(nz(initial.noUrutDaftarPinjam()));
        noUrutPinjamField.setWidthFull();

        DatePicker mulaiBayarPicker = new DatePicker("Mulai Membayar Angsuran");
        mulaiBayarPicker.setValue(initial.mulaiMembayarAngsuran());
        mulaiBayarPicker.setWidthFull();

        DatePicker jatuhTempoPicker = new DatePicker("Jatuh Tempo");
        jatuhTempoPicker.setValue(initial.jatuhTempo());
        jatuhTempoPicker.setWidthFull();

        TextField sekretarisField = new TextField("Nama Sekretaris");
        sekretarisField.setValue(nz(initial.namaSekretaris()));
        sekretarisField.setWidthFull();

        TextField ketuaField = new TextField("Nama Ketua");
        ketuaField.setValue(nz(initial.namaKetua()));
        ketuaField.setWidthFull();

        Checkbox saveProfileCb = new Checkbox("Simpan perubahan Alamat / Pekerjaan / Jenis Kelamin / No. HP ke profil anggota");
        saveProfileCb.setValue(true);
        saveProfileCb.setEnabled(member != null);

        Checkbox prefillApprovalCb = new Checkbox("Isi otomatis tanggal & nominal persetujuan pada kolom tanda tangan");
        prefillApprovalCb.setValue(true);

        Div summaryBox = new Div();
        summaryBox.addClassName("kop-summary-box");
        summaryBox.add(
                summaryRow("Anggota", "#" + initial.noUrutKartuAnggota() + " — " + nz(initial.nama())),
                summaryRow("Pokok Pinjaman", initial.jumlahPinjaman().formatRupiah()),
                summaryRow("Tenor", initial.jangkaWaktuBulan() + " Bulan (" + initial.jangkaWaktuBulan() + " X)"),
                summaryRow("Tanggal Permohonan", initial.tanggalPermohonan() == null ? "-" : initial.tanggalPermohonan().toString())
        );

        VerticalLayout body = new VerticalLayout(
                summaryBox,
                alamatField,
                equalRow(pekerjaanField, jenisKelaminCombo),
                equalRow(noHpField, noUrutPinjamField),
                equalRow(mulaiBayarPicker, jatuhTempoPicker),
                equalRow(sekretarisField, ketuaField),
                saveProfileCb,
                prefillApprovalCb
        );
        body.setPadding(false);
        body.setSpacing(true);
        body.setWidthFull();
        add(body);

        Button closeBtn = new Button("Tutup", e -> close());

        String safePk = (loan.noPk() == null ? "pinjaman" : loan.noPk())
                .replaceAll("[^A-Za-z0-9_-]", "-");
        String fileName = "formulir-pinjaman-" + safePk + ".pdf";

        Button downloadBtn = new Button("Download Formulir PDF (A4 — 2 Halaman)", VaadinIcon.PRINT.create(), e -> {
            try {
                if (Boolean.TRUE.equals(saveProfileCb.getValue()) && member != null) {
                    membershipService.updateLoanFormProfile(
                            member.id(),
                            noHpField.getValue(),
                            alamatField.getValue(),
                            pekerjaanField.getValue(),
                            jenisKelaminCombo.getValue()
                    );
                    if (onProfileSaved != null) {
                        onProfileSaved.run();
                    }
                }

                LocalDate tglPerm = initial.tanggalPermohonan() != null ? initial.tanggalPermohonan() : LocalDate.now();
                LocalDate mulai = mulaiBayarPicker.getValue() != null ? mulaiBayarPicker.getValue() : tglPerm.plusMonths(1);
                LocalDate jatuh = jatuhTempoPicker.getValue() != null ? jatuhTempoPicker.getValue() : tglPerm.plusMonths(Math.max(1, initial.jangkaWaktuBulan()));

                LoanApplicationFormData data = new LoanApplicationFormData(
                        initial.nama(),
                        alamatField.getValue(),
                        pekerjaanField.getValue(),
                        jenisKelaminCombo.getValue(),
                        noHpField.getValue(),
                        initial.noUrutKartuAnggota(),
                        noUrutPinjamField.getValue(),
                        tglPerm,
                        initial.jumlahPinjaman(),
                        initial.jangkaWaktuBulan(),
                        mulai,
                        jatuh,
                        initial.kotaTtd(),
                        sekretarisField.getValue(),
                        ketuaField.getValue(),
                        Boolean.TRUE.equals(prefillApprovalCb.getValue())
                );

                byte[] bytes = pdfWriter.exportLoanApplicationForm(data);
                String base64 = Base64.getEncoder().encodeToString(bytes);
                UI ui = UI.getCurrent();
                if (ui != null) {
                    ui.getPage().executeJs(
                            """
                            const binary = atob($0);
                            const len = binary.length;
                            const arr = new Uint8Array(len);
                            for (let i = 0; i < len; i++) arr[i] = binary.charCodeAt(i);
                            const blob = new Blob([arr], { type: 'application/pdf' });
                            const url = URL.createObjectURL(blob);
                            const a = document.createElement('a');
                            a.href = url;
                            a.download = $1;
                            document.body.appendChild(a);
                            a.click();
                            a.remove();
                            setTimeout(() => URL.revokeObjectURL(url), 10000);
                            """,
                            base64, fileName
                    );
                }
                Notification.show(
                        "Formulir PDF berhasil diunduh (" + fileName + ").",
                        4500,
                        Notification.Position.TOP_END
                ).addThemeVariants(NotificationVariant.LUMO_SUCCESS);
            } catch (DomainException ex) {
                Notification.show(
                        ex.getMessage(),
                        5500,
                        Notification.Position.TOP_CENTER
                ).addThemeVariants(NotificationVariant.LUMO_ERROR);
            }
        });
        downloadBtn.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        downloadBtn.getStyle().set("margin", "0");

        HorizontalLayout footer = new HorizontalLayout(closeBtn, downloadBtn);
        footer.setWidthFull();
        footer.setJustifyContentMode(FlexComponent.JustifyContentMode.END);
        footer.getStyle().set("flex-wrap", "wrap");
        getFooter().add(footer);
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }

    private static HorizontalLayout equalRow(Component left, Component right) {
        HorizontalLayout row = new HorizontalLayout(left, right);
        row.setWidthFull();
        row.setSpacing(true);
        row.setFlexGrow(1, left, right);
        row.getStyle().set("flex-wrap", "wrap");
        return row;
    }

    private static Div summaryRow(String label, String value) {
        Div row = new Div();
        row.addClassName("kop-summary-row");
        Span l = new Span(label);
        Span v = new Span(value);
        v.getStyle().set("font-weight", "600").set("text-align", "right");
        row.add(l, v);
        return row;
    }
}
