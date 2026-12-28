package id.kopds.kopkokobow.ui.components;

import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.checkbox.Checkbox;
import com.vaadin.flow.component.datepicker.DatePicker;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.html.Anchor;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.component.orderedlayout.FlexComponent;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.textfield.NumberField;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.server.streams.DownloadHandler;
import id.kopds.kopkokobow.funding.domain.KomparadorLender;
import id.kopds.kopkokobow.funding.domain.KomparadorTranche;
import id.kopds.kopkokobow.funding.domain.TrancheScheduleRow;
import id.kopds.kopkokobow.reporting.domain.KomparadorAgreementData;
import id.kopds.kopkokobow.reporting.infrastructure.PdfReportWriter;
import id.kopds.kopkokobow.shared.domain.IndonesianTerbilang;
import id.kopds.kopkokobow.shared.domain.Money;

import java.time.LocalDate;
import java.util.List;

/**
 * Editable dialog for generating and downloading the official A4 Surat Perjanjian Pinjaman Tambahan Modal
 * (Pihak Ketiga / Komparador) PDF, with optional Page 2 installment schedule attachment.
 */
public class KomparadorAgreementDialog extends Dialog {

    private static final String PDF_MIME = "application/pdf";

    public KomparadorAgreementDialog(
            KomparadorTranche tranche,
            KomparadorLender lender,
            PdfReportWriter pdfWriter
    ) {
        setHeaderTitle("Cetak Surat Perjanjian Tambahan Modal");
        setWidth("580px");
        setMaxWidth("96vw");

        LocalDate defaultTglPerjanjian = tranche.tglMulai() != null ? tranche.tglMulai() : LocalDate.now();
        int effTenor = tranche.effectiveTenor();
        Money pokok = tranche.pokokAwal() == null ? Money.ZERO : tranche.pokokAwal();
        Money cicilan = tranche.cicilanPokokBulanan() == null ? Money.ZERO : tranche.cicilanPokokBulanan();
        Money bunga = tranche.bungaBulanan() == null ? Money.ZERO : tranche.bungaBulanan();

        TextField noSuratField = new TextField("No. Surat");
        noSuratField.setValue(KomparadorAgreementData.defaultNoSurat(tranche.id(), defaultTglPerjanjian));
        noSuratField.setWidthFull();

        TextField alamatField = new TextField("Alamat Pemodal");
        alamatField.setPlaceholder("Mis. Kelurahan Uma Sima");
        if (lender != null && lender.catatan() != null && !lender.catatan().isBlank()) {
            alamatField.setValue(lender.catatan().trim());
        }
        alamatField.setWidthFull();

        NumberField bungaPersenField = new NumberField("Bunga / Jasa (%)");
        bungaPersenField.setValue(KomparadorAgreementData.computeDefaultBungaPersen(pokok, bunga));
        bungaPersenField.setMin(0);
        bungaPersenField.setStep(0.1);
        bungaPersenField.setWidthFull();

        DatePicker tglPerjanjianPicker = new DatePicker("Tanggal Perjanjian");
        tglPerjanjianPicker.setValue(defaultTglPerjanjian);
        tglPerjanjianPicker.setWidthFull();

        DatePicker tglMulaiBayarPicker = new DatePicker("Mulai Bayar");
        tglMulaiBayarPicker.setValue(defaultTglPerjanjian.plusMonths(1));
        tglMulaiBayarPicker.setWidthFull();

        DatePicker tglSelesaiBayarPicker = new DatePicker("Sampai Dengan");
        tglSelesaiBayarPicker.setValue(defaultTglPerjanjian.plusMonths(Math.max(1, effTenor)));
        tglSelesaiBayarPicker.setWidthFull();

        TextField kotaField = new TextField("Kota");
        kotaField.setValue(KomparadorAgreementData.DEFAULT_KOTA);
        kotaField.setWidthFull();

        TextField ketuaField = new TextField("Nama Ketua");
        ketuaField.setValue(KomparadorAgreementData.DEFAULT_KETUA);
        ketuaField.setWidthFull();

        TextField bendaharaField = new TextField("Nama Bendahara");
        bendaharaField.setValue(KomparadorAgreementData.DEFAULT_BENDAHARA);
        bendaharaField.setWidthFull();

        Checkbox includeAttachmentCb = new Checkbox("Sertakan Lampiran Jadwal Angsuran (Halaman 2)");
        includeAttachmentCb.setValue(effTenor > 0);
        includeAttachmentCb.setEnabled(effTenor > 0);

        // Compact read-only summary box
        Div summaryBox = new Div();
        summaryBox.addClassName("kop-summary-box");
        summaryBox.add(
                summaryRow("Pemodal", tranche.lenderNama() + " (" + tranche.kodeTranche() + ")"),
                summaryRow("Pokok Pinjaman", pokok.formatRupiah() + " (" + IndonesianTerbilang.toRupiahWords(pokok) + ")"),
                summaryRow("Cicilan Pokok / Bln", cicilan.formatRupiah()),
                summaryRow("Bunga / Jasa / Bln", bunga.formatRupiah()),
                summaryRow("Tenor", effTenor > 0 ? effTenor + " bulan" : "— (belum diisi)")
        );

        VerticalLayout body = new VerticalLayout(
                summaryBox,
                equalRow(noSuratField, bungaPersenField),
                alamatField,
                equalRow(tglMulaiBayarPicker, tglSelesaiBayarPicker),
                equalRow(kotaField, tglPerjanjianPicker),
                equalRow(ketuaField, bendaharaField),
                includeAttachmentCb
        );
        body.setPadding(false);
        body.setSpacing(true);
        body.setWidthFull();
        add(body);

        // Footer actions
        Button closeBtn = new Button("Tutup", e -> close());

        String safeCode = (tranche.kodeTranche() == null ? "komparador" : tranche.kodeTranche())
                .replaceAll("[^A-Za-z0-9_-]", "-");
        DownloadHandler pdfHandler = event -> {
            LocalDate tglPerj = tglPerjanjianPicker.getValue() == null ? defaultTglPerjanjian : tglPerjanjianPicker.getValue();
            LocalDate mulai = tglMulaiBayarPicker.getValue() == null ? tglPerj.plusMonths(1) : tglMulaiBayarPicker.getValue();
            LocalDate selesai = tglSelesaiBayarPicker.getValue() == null ? tglPerj.plusMonths(Math.max(1, effTenor)) : tglSelesaiBayarPicker.getValue();
            double bungaPct = bungaPersenField.getValue() == null ? 0.0 : Math.max(0.0, bungaPersenField.getValue());
            boolean includeAtt = Boolean.TRUE.equals(includeAttachmentCb.getValue()) && effTenor > 0;

            List<TrancheScheduleRow> scheduleRows = includeAtt
                    ? KomparadorAgreementData.buildFullAgreementSchedule(pokok, cicilan, bunga, effTenor, mulai)
                    : List.of();

            KomparadorAgreementData data = new KomparadorAgreementData(
                    noSuratField.getValue(),
                    ketuaField.getValue(),
                    bendaharaField.getValue(),
                    tranche.lenderNama(),
                    alamatField.getValue(),
                    pokok,
                    bungaPct,
                    effTenor,
                    cicilan,
                    bunga,
                    mulai,
                    selesai,
                    kotaField.getValue(),
                    tglPerj,
                    includeAtt,
                    scheduleRows
            );

            byte[] bytes = pdfWriter.exportKomparadorAgreement(data);
            event.attachment("perjanjian-modal-" + safeCode + ".pdf");
            event.setContentType(PDF_MIME);
            event.setContentLength(bytes.length);
            event.getOutputStream().write(bytes);
        };

        Anchor pdfLink = new Anchor(pdfHandler, "");
        Button downloadBtn = new Button("Download PDF Perjanjian (A4)", VaadinIcon.PRINT.create());
        downloadBtn.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        downloadBtn.getStyle().set("margin", "0");
        pdfLink.add(downloadBtn);

        HorizontalLayout footer = new HorizontalLayout(closeBtn, pdfLink);
        footer.setWidthFull();
        footer.setJustifyContentMode(FlexComponent.JustifyContentMode.END);
        footer.getStyle().set("flex-wrap", "wrap");
        getFooter().add(footer);
    }

    private static HorizontalLayout equalRow(com.vaadin.flow.component.Component left, com.vaadin.flow.component.Component right) {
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
