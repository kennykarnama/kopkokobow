package id.kopds.kopkokobow.ui.components;

import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.checkbox.Checkbox;
import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.html.Anchor;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.Image;
import com.vaadin.flow.component.html.Pre;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.notification.NotificationVariant;
import com.vaadin.flow.component.orderedlayout.FlexComponent;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.server.streams.DownloadHandler;
import id.kopds.kopkokobow.reporting.domain.ThermalPrinterConfig;
import id.kopds.kopkokobow.reporting.domain.ThermalReceiptData;
import id.kopds.kopkokobow.reporting.infrastructure.PdfReportWriter;
import id.kopds.kopkokobow.reporting.infrastructure.ThermalPrinterService;
import id.kopds.kopkokobow.shared.domain.DomainException;

/**
 * Reusable 80mm thermal receipt preview & print dialog for Iware XH-80UL.
 */
public class ThermalReceiptDialog extends Dialog {

    private static final String PDF_MIME = "application/pdf";

    public ThermalReceiptDialog(
            ThermalReceiptData data,
            ThermalPrinterService printerService,
            PdfReportWriter pdfWriter
    ) {
        ThermalPrinterConfig cfg = printerService.loadConfig();

        setHeaderTitle("Cetak Struk Thermal 80mm (MODEL: KM)");
        setWidth("500px");
        setMaxWidth("96vw");

        ComboBox<Integer> copiesCombo = new ComboBox<>("Jumlah Lembar");
        copiesCombo.setItems(1, 2, 3);
        copiesCombo.setItemLabelGenerator(c -> switch (c) {
            case 1 -> "1 Lembar (Penyetor)";
            case 2 -> "2 Lembar (Penyetor + Bendahara)";
            default -> "3 Lembar (Penyetor + Bendahara + Sekretaris)";
        });
        copiesCombo.setValue(cfg.defaultCopies());
        copiesCombo.setWidthFull();

        Checkbox allItemsCb = new Checkbox("Tampilkan lengkap 11 item (MODEL: KM)");
        allItemsCb.setValue(cfg.showAll11Items());

        Span printerBadge = new Span("Printer: " + printerService.describeActivePrinter());
        printerBadge.getStyle()
                .set("font-size", "0.75rem")
                .set("padding", "0.2rem 0.55rem")
                .set("background", "#f1f5f9")
                .set("border-radius", "6px")
                .set("color", "#334155")
                .set("font-weight", "600");

        Image logo = new Image("images/koperasi-dhs-logo.png", "Logo Koperasi Dana Hidup Sejahtera");
        logo.getStyle()
                .set("width", "56px")
                .set("height", "56px")
                .set("object-fit", "contain")
                .set("display", "block")
                .set("margin", "0 auto 0.45rem auto");

        Pre preview = new Pre();
        preview.getStyle()
                .set("font-family", "ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace")
                .set("font-size", "0.68rem")
                .set("line-height", "1.3")
                .set("color", "#0f172a")
                .set("margin", "0")
                .set("padding", "0")
                .set("background", "transparent")
                .set("border", "none");

        Div previewPaper = new Div(logo, preview);
        previewPaper.getStyle()
                .set("background", "#ffffff")
                .set("border", "1px dashed #cbd5e1")
                .set("border-radius", "6px")
                .set("padding", "0.75rem")
                .set("margin", "0.5rem 0 0 0")
                .set("overflow-x", "auto")
                .set("max-height", "360px")
                .set("overflow-y", "auto");

        Runnable refreshPreview = () -> preview.setText(
                printerService.previewText(data, 1, Boolean.TRUE.equals(allItemsCb.getValue()))
        );
        allItemsCb.addValueChangeListener(e -> refreshPreview.run());
        refreshPreview.run();

        Div body = new Div(copiesCombo, allItemsCb, printerBadge, previewPaper);
        body.getStyle().set("display", "flex").set("flex-direction", "column").set("gap", "0.4rem");
        add(body);

        // Footer actions
        Button closeBtn = new Button("Tutup", e -> close());

        String safeVoucher = (data.voucherNo() == null ? "struk" : data.voucherNo()).replaceAll("[^A-Za-z0-9_-]", "-");
        DownloadHandler pdfHandler = event -> {
            int copies = copiesCombo.getValue() == null ? 1 : copiesCombo.getValue();
            boolean showAll = Boolean.TRUE.equals(allItemsCb.getValue());
            byte[] bytes = pdfWriter.exportThermalReceipt80mm(data, copies, showAll);
            event.attachment("struk-80mm-" + safeVoucher + ".pdf");
            event.setContentType(PDF_MIME);
            event.setContentLength(bytes.length);
            event.getOutputStream().write(bytes);
        };
        Anchor pdfLink = new Anchor(pdfHandler, "");
        Button pdfBtn = new Button("Download PDF 80mm", VaadinIcon.DOWNLOAD.create());
        pdfBtn.addThemeVariants(ButtonVariant.LUMO_CONTRAST);
        pdfBtn.getStyle().set("margin", "0");
        pdfLink.add(pdfBtn);

        Button printBtn = new Button("Cetak ke Iware XH-80UL", VaadinIcon.PRINT.create(), e -> {
            try {
                int copies = copiesCombo.getValue() == null ? 1 : copiesCombo.getValue();
                boolean showAll = Boolean.TRUE.equals(allItemsCb.getValue());
                printerService.printEscPos(data, copies, showAll);
                Notification.show("Struk berhasil dikirim ke printer thermal (" + copies + " lembar).", 4000, Notification.Position.TOP_END)
                        .addThemeVariants(NotificationVariant.LUMO_SUCCESS);
            } catch (DomainException ex) {
                Notification.show(ex.getMessage(), 6500, Notification.Position.TOP_CENTER)
                        .addThemeVariants(NotificationVariant.LUMO_ERROR);
            }
        });
        printBtn.addThemeVariants(ButtonVariant.LUMO_PRIMARY, ButtonVariant.LUMO_SUCCESS);

        HorizontalLayout footer = new HorizontalLayout(closeBtn, pdfLink, printBtn);
        footer.setWidthFull();
        footer.setJustifyContentMode(FlexComponent.JustifyContentMode.END);
        footer.getStyle().set("flex-wrap", "wrap");
        getFooter().add(footer);
    }
}
