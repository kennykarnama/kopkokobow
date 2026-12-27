package id.kopds.kopkokobow.ui.components;

import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.html.Anchor;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.Pre;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.notification.NotificationVariant;
import com.vaadin.flow.component.orderedlayout.FlexComponent;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.server.streams.DownloadHandler;
import id.kopds.kopkokobow.membership.domain.MemberExitInvoiceData;
import id.kopds.kopkokobow.membership.domain.MemberExitInvoiceData.SettlementDirection;
import id.kopds.kopkokobow.reporting.domain.ThermalPrinterConfig;
import id.kopds.kopkokobow.reporting.infrastructure.PdfReportWriter;
import id.kopds.kopkokobow.reporting.infrastructure.ThermalPrinterService;
import id.kopds.kopkokobow.shared.domain.DomainException;

/**
 * Dialog displaying settlement summary & print/download options for a resigned member:
 * formal A4 PDF invoice ("Bukti Penyelesaian & Pengunduran Diri Anggota") and 80mm thermal slip.
 */
public class MemberExitInvoiceDialog extends Dialog {

    private static final String PDF_MIME = "application/pdf";

    public MemberExitInvoiceDialog(
            MemberExitInvoiceData data,
            ThermalPrinterService printerService,
            PdfReportWriter pdfWriter
    ) {
        ThermalPrinterConfig cfg = printerService.loadConfig();

        setHeaderTitle("Bukti Penyelesaian Anggota Keluar — " + data.nama());
        setWidth("540px");
        setMaxWidth("96vw");

        String safeNo = String.format("%03d", data.noAnggota());

        // Top summary card
        Div sumCard = new Div();
        sumCard.addClassName("kop-summary-box");
        sumCard.getStyle().set("display", "flex").set("flex-direction", "column").set("gap", "0.28rem");

        String vouchers = "BKK: " + (data.bkkVoucherNo() == null ? "-" : data.bkkVoucherNo())
                + (data.bkmVoucherNo() == null ? "" : "  •  BKM: " + data.bkmVoucherNo());
        Span vSpan = new Span(vouchers);
        vSpan.getStyle().set("font-size", "0.76rem").set("font-weight", "600").set("color", "var(--kop-primary)");

        sumCard.add(
                vSpan,
                kvRow("Subtotal Simpanan Dikembalikan (A)", data.totalSavingsRefunded().formatRupiah()),
                kvRow("Subtotal Pelunasan Pinjaman + Bunga (B)", data.totalLoanDue().formatRupiah())
        );

        SettlementDirection dir = data.direction();
        Div netBanner = new Div();
        netBanner.getStyle()
                .set("display", "flex")
                .set("justify-content", "space-between")
                .set("align-items", "center")
                .set("margin-top", "0.3rem")
                .set("padding", "0.45rem 0.65rem")
                .set("border-radius", "8px")
                .set("font-weight", "700")
                .set("font-size", "0.86rem");
        String netLbl = switch (dir) {
            case REFUND_TO_MEMBER -> "Dibayarkan ke Anggota";
            case TOPUP_FROM_MEMBER -> "Top-Up Diterima dari Anggota";
            case BREAK_EVEN -> "Impas (Tidak Ada Selisih Kas)";
        };
        switch (dir) {
            case REFUND_TO_MEMBER -> netBanner.getStyle()
                    .set("background", "#ecfdf5").set("color", "#065f46").set("border", "1px solid #a7f3d0");
            case TOPUP_FROM_MEMBER -> netBanner.getStyle()
                    .set("background", "#fffbeb").set("color", "#92400e").set("border", "1px solid #fde68a");
            case BREAK_EVEN -> netBanner.getStyle()
                    .set("background", "#f1f5f9").set("color", "#334155").set("border", "1px solid #cbd5e1");
        }
        Span netAmt = new Span(data.netAbsoluteAmount().formatRupiah());
        netAmt.getStyle().set("font-variant-numeric", "tabular-nums").set("font-size", "0.98rem");
        netBanner.add(new Span(netLbl), netAmt);
        sumCard.add(netBanner);

        // A4 PDF primary download button
        DownloadHandler a4Handler = event -> {
            byte[] bytes = pdfWriter.exportMemberExitInvoice(data);
            event.attachment("bukti-keluar-anggota-" + safeNo + ".pdf");
            event.setContentType(PDF_MIME);
            event.setContentLength(bytes.length);
            event.getOutputStream().write(bytes);
        };
        Button a4Btn = new Button("Unduh Bukti Keluar (PDF A4)", VaadinIcon.FILE_TEXT.create());
        a4Btn.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        a4Btn.setWidthFull();
        Anchor a4Anchor = new Anchor(a4Handler, "");
        a4Anchor.getElement().setAttribute("download", true);
        a4Anchor.setWidthFull();
        a4Anchor.add(a4Btn);

        // Thermal section
        ComboBox<Integer> copiesCombo = new ComboBox<>("Jumlah Lembar Struk 80mm");
        copiesCombo.setItems(1, 2, 3);
        copiesCombo.setItemLabelGenerator(c -> switch (c) {
            case 1 -> "1 Lembar (Anggota)";
            case 2 -> "2 Lembar (Anggota + Bendahara)";
            default -> "3 Lembar (Anggota + Bendahara + Sekretaris)";
        });
        copiesCombo.setValue(cfg.defaultCopies());
        copiesCombo.setWidthFull();

        Span printerBadge = new Span("Printer Thermal: " + printerService.describeActivePrinter());
        printerBadge.getStyle()
                .set("font-size", "0.74rem")
                .set("padding", "0.2rem 0.55rem")
                .set("background", "#f1f5f9")
                .set("border-radius", "6px")
                .set("color", "#334155")
                .set("font-weight", "600");

        Pre preview = new Pre(printerService.previewMemberExitText(data, 1));
        preview.getStyle()
                .set("font-family", "ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace")
                .set("font-size", "0.66rem")
                .set("line-height", "1.3")
                .set("background", "#ffffff")
                .set("color", "#0f172a")
                .set("border", "1px dashed #cbd5e1")
                .set("border-radius", "6px")
                .set("padding", "0.65rem")
                .set("margin", "0")
                .set("overflow-x", "auto")
                .set("max-height", "280px")
                .set("overflow-y", "auto");

        Div body = new Div(sumCard, a4Anchor, copiesCombo, printerBadge, preview);
        body.getStyle().set("display", "flex").set("flex-direction", "column").set("gap", "0.55rem");
        add(body);

        // Footer
        Button closeBtn = new Button("Tutup", e -> close());

        DownloadHandler thermalPdfHandler = event -> {
            int copies = copiesCombo.getValue() == null ? 1 : copiesCombo.getValue();
            byte[] bytes = pdfWriter.exportMemberExitThermal80mm(data, copies);
            event.attachment("struk-keluar-80mm-" + safeNo + ".pdf");
            event.setContentType(PDF_MIME);
            event.setContentLength(bytes.length);
            event.getOutputStream().write(bytes);
        };
        Button thermalPdfBtn = new Button("Unduh Struk 80mm", VaadinIcon.DOWNLOAD.create());
        Anchor thermalPdfAnchor = new Anchor(thermalPdfHandler, "");
        thermalPdfAnchor.getElement().setAttribute("download", true);
        thermalPdfAnchor.add(thermalPdfBtn);

        Button printBtn = new Button("Cetak Thermal", VaadinIcon.PRINT.create(), e -> {
            int copies = copiesCombo.getValue() == null ? 1 : copiesCombo.getValue();
            try {
                printerService.printMemberExitEscPos(data, copies);
                Notification.show("Struk anggota keluar terkirim ke printer thermal (" + copies + " lembar).",
                        4000, Notification.Position.TOP_END)
                        .addThemeVariants(NotificationVariant.LUMO_SUCCESS);
            } catch (DomainException ex) {
                Notification.show(ex.getMessage(), 6000, Notification.Position.TOP_CENTER)
                        .addThemeVariants(NotificationVariant.LUMO_ERROR);
            }
        });
        printBtn.addThemeVariants(ButtonVariant.LUMO_SUCCESS, ButtonVariant.LUMO_PRIMARY);

        HorizontalLayout footer = new HorizontalLayout(closeBtn, thermalPdfAnchor, printBtn);
        footer.setWidthFull();
        footer.setJustifyContentMode(FlexComponent.JustifyContentMode.END);
        footer.setAlignItems(FlexComponent.Alignment.CENTER);
        footer.getStyle().set("flex-wrap", "wrap").set("gap", "0.4rem");
        getFooter().add(footer);
    }

    private Div kvRow(String label, String value) {
        Div row = new Div();
        row.getStyle().set("display", "flex").set("justify-content", "space-between")
                .set("font-size", "0.82rem").set("gap", "0.5rem");
        Span l = new Span(label);
        l.getStyle().set("color", "var(--kop-muted)");
        Span v = new Span(value);
        v.getStyle().set("font-weight", "600").set("font-variant-numeric", "tabular-nums");
        row.add(l, v);
        return row;
    }
}
