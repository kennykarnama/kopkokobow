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
import com.vaadin.flow.component.tabs.Tab;
import com.vaadin.flow.component.tabs.Tabs;
import com.vaadin.flow.server.streams.DownloadHandler;
import id.kopds.kopkokobow.reporting.domain.ThermalDisbursementReceiptData;
import id.kopds.kopkokobow.reporting.domain.ThermalPrinterConfig;
import id.kopds.kopkokobow.reporting.domain.ThermalReceiptData;
import id.kopds.kopkokobow.reporting.infrastructure.PdfReportWriter;
import id.kopds.kopkokobow.reporting.infrastructure.ThermalPrinterService;
import id.kopds.kopkokobow.shared.domain.DomainException;

import java.util.List;

/**
 * Reusable 80mm thermal receipt preview & print dialog for Iware XH-80UL.
 * Supports single-slip MODEL: KM ("Bukti Penerimaan Uang Kas") and dual-slip
 * MODEL: KM + MODEL: KK ("Bukti Pengeluaran Uang Kas") with stamped signatures.
 */
public class ThermalReceiptDialog extends Dialog {

    private static final String PDF_MIME = "application/pdf";

    public enum DefaultSlipTab {
        KM, KK
    }

    public ThermalReceiptDialog(
            ThermalReceiptData kmData,
            ThermalPrinterService printerService,
            PdfReportWriter pdfWriter
    ) {
        this(kmData, List.of(), DefaultSlipTab.KM, printerService, pdfWriter);
    }

    public ThermalReceiptDialog(
            ThermalReceiptData kmData,
            List<ThermalDisbursementReceiptData> kkDataList,
            DefaultSlipTab defaultTab,
            ThermalPrinterService printerService,
            PdfReportWriter pdfWriter
    ) {
        ThermalPrinterConfig cfg = printerService.loadConfig();
        List<ThermalDisbursementReceiptData> safeKkList = kkDataList == null ? List.of() : kkDataList;
        boolean hasKk = !safeKkList.isEmpty();

        setHeaderTitle(hasKk
                ? "Cetak Struk Thermal 80mm (MODEL: KM & KK)"
                : "Cetak Struk Thermal 80mm (MODEL: KM)");
        setWidth(hasKk ? "540px" : "500px");
        setMaxWidth("96vw");

        Span printerBadge = new Span("Printer: " + printerService.describeActivePrinter());
        printerBadge.getStyle()
                .set("font-size", "0.75rem")
                .set("padding", "0.2rem 0.55rem")
                .set("background", "#f1f5f9")
                .set("border-radius", "6px")
                .set("color", "#334155")
                .set("font-weight", "600");

        // ==================== MODEL: KM PANEL ====================
        ComboBox<Integer> kmCopiesCombo = new ComboBox<>("Jumlah Lembar (MODEL: KM)");
        kmCopiesCombo.setItems(1, 2, 3);
        kmCopiesCombo.setItemLabelGenerator(c -> switch (c) {
            case 1 -> "1 Lembar (Penyetor)";
            case 2 -> "2 Lembar (Penyetor + Bendahara)";
            default -> "3 Lembar (Penyetor + Bendahara + Sekretaris)";
        });
        kmCopiesCombo.setValue(cfg.defaultCopies());
        kmCopiesCombo.setWidthFull();

        Checkbox allItemsCb = new Checkbox("Tampilkan lengkap 11 item (MODEL: KM)");
        allItemsCb.setValue(cfg.showAll11Items());

        Image kmLogo = new Image("images/koperasi-dhs-logo.png", "Logo Koperasi Dana Hidup Sejahtera");
        kmLogo.getStyle()
                .set("width", "56px")
                .set("height", "56px")
                .set("object-fit", "contain")
                .set("display", "block")
                .set("margin", "0 auto 0.45rem auto");

        Pre kmHeaderPre = createMonoPre();
        Div kmSigStampBlock = buildKmSignatureStampOverlay();
        Pre kmFooterPre = createMonoPre();

        Div kmPreviewPaper = createPaperCard(kmLogo, kmHeaderPre, kmSigStampBlock, kmFooterPre);

        Runnable refreshKmPreview = () -> {
            boolean showAll = Boolean.TRUE.equals(allItemsCb.getValue());
            kmHeaderPre.setText(printerService.previewKmHeader(kmData, showAll));
            kmFooterPre.setText(printerService.previewKmFooter(kmData, 1));
        };
        allItemsCb.addValueChangeListener(e -> refreshKmPreview.run());
        refreshKmPreview.run();

        Div kmPanel = new Div(kmCopiesCombo, allItemsCb, kmPreviewPaper);
        kmPanel.getStyle().set("display", "flex").set("flex-direction", "column").set("gap", "0.4rem");

        // ==================== MODEL: KK PANEL ====================
        Tab tabKm = new Tab("MODEL: KM (Penerimaan Kas)");
        Tab tabKk = new Tab("MODEL: KK (Pengeluaran Kas)");
        Tabs slipTabs = new Tabs(tabKm, tabKk);
        slipTabs.setWidthFull();

        ComboBox<ThermalDisbursementReceiptData> kkLoanCombo = new ComboBox<>("Pilih Pinjaman (MODEL: KK)");
        ComboBox<Integer> kkCopiesCombo = new ComboBox<>("Jumlah Lembar (MODEL: KK)");
        Pre kkHeaderPre = createMonoPre();
        Div kkSigStampBlock = buildKkSignatureStampOverlay();
        Pre kkFooterPre = createMonoPre();
        Div kkPanel = new Div();

        if (hasKk) {
            kkLoanCombo.setItems(safeKkList);
            kkLoanCombo.setItemLabelGenerator(d ->
                    (d.noPk() == null || d.noPk().isBlank() ? d.noSurat() : d.noPk())
                            + " — Pokok " + d.pokokPinjaman().formatRupiah()
            );
            kkLoanCombo.setValue(safeKkList.getFirst());
            kkLoanCombo.setWidthFull();
            kkLoanCombo.setVisible(safeKkList.size() > 1);

            kkCopiesCombo.setItems(1, 2, 3, 4, 5);
            kkCopiesCombo.setItemLabelGenerator(c -> switch (c) {
                case 1 -> "1 Lembar (Penerima)";
                case 2 -> "2 Lembar (Penerima + Bendahara)";
                case 3 -> "3 Lembar (+ Sekretaris)";
                case 4 -> "4 Lembar (+ Badan Pengawas)";
                default -> "5 Lembar (Lengkap + Ketua Koperasi)";
            });
            kkCopiesCombo.setValue(cfg.defaultKkCopies());
            kkCopiesCombo.setWidthFull();

            Div kkPreviewPaper = createPaperCard(kkHeaderPre, kkSigStampBlock, kkFooterPre);

            Runnable refreshKkPreview = () -> {
                ThermalDisbursementReceiptData sel = kkLoanCombo.getValue();
                if (sel != null) {
                    kkHeaderPre.setText(printerService.previewDisbursementHeader(sel));
                    kkFooterPre.setText(printerService.previewDisbursementFooter(sel, 1));
                }
            };
            kkLoanCombo.addValueChangeListener(e -> refreshKkPreview.run());
            refreshKkPreview.run();

            kkPanel.add(kkLoanCombo, kkCopiesCombo, kkPreviewPaper);
            kkPanel.getStyle().set("display", "flex").set("flex-direction", "column").set("gap", "0.4rem");
        }

        // ==================== BODY & FOOTER ====================
        Button closeBtn = new Button("Tutup", e -> close());

        String safeKmVoucher = sanitizeFilename(kmData.voucherNo(), "struk");
        DownloadHandler pdfHandler = event -> {
            boolean onKk = hasKk && slipTabs.getSelectedTab() == tabKk;
            if (onKk && kkLoanCombo.getValue() != null) {
                ThermalDisbursementReceiptData kk = kkLoanCombo.getValue();
                int copies = kkCopiesCombo.getValue() == null ? 1 : kkCopiesCombo.getValue();
                byte[] bytes = pdfWriter.exportThermalDisbursement80mm(kk, copies);
                String safeKk = sanitizeFilename(kk.noPk() != null && !kk.noPk().isBlank() ? kk.noPk() : kk.noSurat(), "kk");
                event.attachment("struk-kk-80mm-" + safeKk + ".pdf");
                event.setContentType(PDF_MIME);
                event.setContentLength(bytes.length);
                event.getOutputStream().write(bytes);
            } else {
                int copies = kmCopiesCombo.getValue() == null ? 1 : kmCopiesCombo.getValue();
                boolean showAll = Boolean.TRUE.equals(allItemsCb.getValue());
                byte[] bytes = pdfWriter.exportThermalReceipt80mm(kmData, copies, showAll);
                event.attachment("struk-km-80mm-" + safeKmVoucher + ".pdf");
                event.setContentType(PDF_MIME);
                event.setContentLength(bytes.length);
                event.getOutputStream().write(bytes);
            }
        };
        Anchor pdfLink = new Anchor(pdfHandler, "");
        Button pdfBtn = new Button(hasKk ? "PDF 80mm (KM)" : "Download PDF 80mm", VaadinIcon.DOWNLOAD.create());
        pdfBtn.addThemeVariants(ButtonVariant.LUMO_CONTRAST);
        pdfBtn.getStyle().set("margin", "0");
        pdfLink.add(pdfBtn);

        if (hasKk) {
            Button printActiveBtn = new Button("Cetak KM Saja", VaadinIcon.PRINT.create(), e -> {
                try {
                    if (slipTabs.getSelectedTab() == tabKk && kkLoanCombo.getValue() != null) {
                        int copies = kkCopiesCombo.getValue() == null ? 1 : kkCopiesCombo.getValue();
                        printerService.printDisbursementEscPos(kkLoanCombo.getValue(), copies);
                        Notification.show("Struk MODEL: KK berhasil dikirim ke printer thermal (" + copies + " lembar).",
                                4000, Notification.Position.TOP_END)
                                .addThemeVariants(NotificationVariant.LUMO_SUCCESS);
                    } else {
                        int copies = kmCopiesCombo.getValue() == null ? 1 : kmCopiesCombo.getValue();
                        boolean showAll = Boolean.TRUE.equals(allItemsCb.getValue());
                        printerService.printEscPos(kmData, copies, showAll);
                        Notification.show("Struk MODEL: KM berhasil dikirim ke printer thermal (" + copies + " lembar).",
                                4000, Notification.Position.TOP_END)
                                .addThemeVariants(NotificationVariant.LUMO_SUCCESS);
                    }
                } catch (DomainException ex) {
                    Notification.show(ex.getMessage(), 6500, Notification.Position.TOP_CENTER)
                            .addThemeVariants(NotificationVariant.LUMO_ERROR);
                }
            });

            Button printBothBtn = new Button("Cetak KM + KK", VaadinIcon.PRINT.create(), e -> {
                ThermalDisbursementReceiptData kk = kkLoanCombo.getValue();
                if (kk == null) {
                    return;
                }
                try {
                    int kmCopies = kmCopiesCombo.getValue() == null ? 1 : kmCopiesCombo.getValue();
                    int kkCopies = kkCopiesCombo.getValue() == null ? 1 : kkCopiesCombo.getValue();
                    boolean showAll = Boolean.TRUE.equals(allItemsCb.getValue());
                    printerService.printCombinedKmAndKkEscPos(kmData, kmCopies, showAll, kk, kkCopies);
                    Notification.show(
                            "Struk KM (" + kmCopies + " lbr) + KK (" + kkCopies + " lbr) berhasil dikirim ke printer thermal.",
                            4500, Notification.Position.TOP_END
                    ).addThemeVariants(NotificationVariant.LUMO_SUCCESS);
                } catch (DomainException ex) {
                    Notification.show(ex.getMessage(), 6500, Notification.Position.TOP_CENTER)
                            .addThemeVariants(NotificationVariant.LUMO_ERROR);
                }
            });
            printBothBtn.addThemeVariants(ButtonVariant.LUMO_PRIMARY, ButtonVariant.LUMO_SUCCESS);

            Runnable syncTabUi = () -> {
                boolean onKk = slipTabs.getSelectedTab() == tabKk;
                kmPanel.setVisible(!onKk);
                kkPanel.setVisible(onKk);
                pdfBtn.setText(onKk ? "PDF 80mm (KK)" : "PDF 80mm (KM)");
                printActiveBtn.setText(onKk ? "Cetak KK Saja" : "Cetak KM Saja");
            };
            slipTabs.addSelectedChangeListener(e -> syncTabUi.run());
            slipTabs.setSelectedTab(defaultTab == DefaultSlipTab.KK ? tabKk : tabKm);
            syncTabUi.run();

            Div body = new Div(slipTabs, printerBadge, kmPanel, kkPanel);
            body.getStyle().set("display", "flex").set("flex-direction", "column").set("gap", "0.45rem");
            add(body);

            HorizontalLayout footer = new HorizontalLayout(closeBtn, pdfLink, printActiveBtn, printBothBtn);
            footer.setWidthFull();
            footer.setJustifyContentMode(FlexComponent.JustifyContentMode.END);
            footer.getStyle().set("flex-wrap", "wrap").set("gap", "0.35rem");
            getFooter().add(footer);
        } else {
            Div body = new Div(printerBadge, kmPanel);
            body.getStyle().set("display", "flex").set("flex-direction", "column").set("gap", "0.45rem");
            add(body);

            Button printBtn = new Button("Cetak ke Iware XH-80UL", VaadinIcon.PRINT.create(), e -> {
                try {
                    int copies = kmCopiesCombo.getValue() == null ? 1 : kmCopiesCombo.getValue();
                    boolean showAll = Boolean.TRUE.equals(allItemsCb.getValue());
                    printerService.printEscPos(kmData, copies, showAll);
                    Notification.show("Struk berhasil dikirim ke printer thermal (" + copies + " lembar).",
                            4000, Notification.Position.TOP_END)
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

    private static Pre createMonoPre() {
        Pre pre = new Pre();
        pre.getStyle()
                .set("font-family", "ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace")
                .set("font-size", "0.68rem")
                .set("line-height", "1.3")
                .set("color", "#0f172a")
                .set("margin", "0")
                .set("padding", "0")
                .set("background", "transparent")
                .set("border", "none");
        return pre;
    }

    private static Div createPaperCard(com.vaadin.flow.component.Component... children) {
        Div paper = new Div(children);
        paper.getStyle()
                .set("background", "#ffffff")
                .set("border", "1px dashed #cbd5e1")
                .set("border-radius", "6px")
                .set("padding", "0.75rem")
                .set("margin", "0.35rem 0 0 0")
                .set("overflow-x", "auto")
                .set("max-height", "375px")
                .set("overflow-y", "auto");
        return paper;
    }

    private static Div buildKmSignatureStampOverlay() {
        Div box = new Div();
        box.getStyle()
                .set("position", "relative")
                .set("width", "168px")
                .set("height", "72px")
                .set("margin", "0.1rem auto");

        Image stamp = new Image("images/koperasi-dhs-logo.png", "Stempel Koperasi");
        stamp.getStyle()
                .set("position", "absolute")
                .set("left", "12px")
                .set("top", "4px")
                .set("width", "64px")
                .set("height", "64px")
                .set("object-fit", "contain")
                .set("opacity", "0.35")
                .set("pointer-events", "none");

        Image sig = new Image("images/ttd-bendahara-dewa-yoga.png", "TTD Bendahara");
        sig.getStyle()
                .set("position", "absolute")
                .set("left", "32px")
                .set("top", "8px")
                .set("width", "120px")
                .set("height", "56px")
                .set("object-fit", "contain")
                .set("pointer-events", "none");

        box.add(stamp, sig);
        return box;
    }

    private static Div buildKkSignatureStampOverlay() {
        Div box = new Div();
        box.getStyle()
                .set("position", "relative")
                .set("width", "290px")
                .set("height", "76px")
                .set("margin", "0.1rem auto");

        Image stamp = new Image("images/koperasi-dhs-logo.png", "Stempel Koperasi");
        stamp.getStyle()
                .set("position", "absolute")
                .set("left", "111px")
                .set("top", "4px")
                .set("width", "68px")
                .set("height", "68px")
                .set("object-fit", "contain")
                .set("opacity", "0.35")
                .set("pointer-events", "none");

        Image sigKetua = new Image("images/ttd-ketua-gede-suweca.png", "TTD Ketua");
        sigKetua.getStyle()
                .set("position", "absolute")
                .set("left", "12px")
                .set("top", "10px")
                .set("width", "120px")
                .set("height", "56px")
                .set("object-fit", "contain")
                .set("pointer-events", "none");

        Image sigBend = new Image("images/ttd-bendahara-dewa-yoga.png", "TTD Bendahara");
        sigBend.getStyle()
                .set("position", "absolute")
                .set("right", "12px")
                .set("top", "10px")
                .set("width", "120px")
                .set("height", "56px")
                .set("object-fit", "contain")
                .set("pointer-events", "none");

        box.add(stamp, sigKetua, sigBend);
        return box;
    }

    private static String sanitizeFilename(String raw, String fallback) {
        String s = (raw == null || raw.isBlank()) ? fallback : raw.trim();
        return s.replaceAll("[^A-Za-z0-9_-]", "-");
    }
}
