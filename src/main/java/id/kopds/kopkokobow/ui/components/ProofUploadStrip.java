package id.kopds.kopkokobow.ui.components;

import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.notification.NotificationVariant;
import com.vaadin.flow.component.orderedlayout.FlexComponent;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.upload.Upload;
import com.vaadin.flow.server.streams.UploadHandler;
import com.vaadin.flow.server.streams.UploadMetadata;
import id.kopds.kopkokobow.accounting.application.TransactionAttachmentService;
import id.kopds.kopkokobow.accounting.application.TransactionAttachmentService.AttachmentUpload;

import java.util.ArrayList;
import java.util.List;

/**
 * Compact optional receipt/proof upload strip with smartphone Bluetooth transfer guidance.
 * Stages files in memory until the parent form is saved.
 */
public class ProofUploadStrip extends Div {

    private final List<AttachmentUpload> staged = new ArrayList<>();
    private final HorizontalLayout chipRow = new HorizontalLayout();
    private final Upload upload;

    public ProofUploadStrip() {
        setWidthFull();
        getStyle()
                .set("margin-top", "0.65rem")
                .set("padding", "0.6rem 0.75rem")
                .set("background", "#f8fafc")
                .set("border", "1px dashed var(--kop-border)")
                .set("border-radius", "8px");

        UploadHandler handler = UploadHandler.inMemory((UploadMetadata meta, byte[] data) -> {
            UI ui = getUI().orElse(null);
            AttachmentUpload item = new AttachmentUpload(meta.fileName(), meta.contentType(), data);
            if (ui != null) {
                ui.access(() -> {
                    staged.add(item);
                    renderChips();
                });
            } else {
                staged.add(item);
            }
        });

        upload = new Upload(handler);
        upload.setMaxFiles(5);
        upload.setMaxFileSize((int) TransactionAttachmentService.MAX_RAW_BYTES);
        upload.setAcceptedFileTypes("image/jpeg", "image/png", "image/webp", "application/pdf",
                ".jpg", ".jpeg", ".png", ".webp", ".pdf");
        upload.setWidthFull();

        Button chooseBtn = new Button("Pilih Foto Nota / Bukti (Opsional)", VaadinIcon.PAPERCLIP.create());
        chooseBtn.addThemeVariants(ButtonVariant.LUMO_SMALL);
        chooseBtn.getStyle().set("margin", "0");
        upload.setUploadButton(chooseBtn);
        upload.setDropLabel(new Span("atau tarik file ke sini"));
        upload.addFileRejectedListener(e -> Notification.show(
                "File ditolak: " + e.getErrorMessage() + " (JPG/PNG/WebP/PDF, maks. 10 MB)",
                5000, Notification.Position.TOP_CENTER
        ).addThemeVariants(NotificationVariant.LUMO_ERROR));

        Div tip = new Div(
                "Tips dari HP: foto nota di HP → kirim ke komputer lewat Bluetooth / WhatsApp Web / kabel USB → pilih filenya di sini (JPG/PNG/PDF, otomatis dikompresi)."
        );
        tip.getStyle()
                .set("font-size", "0.74rem")
                .set("color", "var(--kop-muted)")
                .set("margin-top", "0.35rem");

        chipRow.setSpacing(false);
        chipRow.setAlignItems(FlexComponent.Alignment.CENTER);
        chipRow.getStyle()
                .set("flex-wrap", "wrap")
                .set("gap", "0.4rem")
                .set("margin-top", "0.4rem");
        chipRow.setVisible(false);

        add(upload, tip, chipRow);
    }

    public List<AttachmentUpload> getStagedUploads() {
        return List.copyOf(staged);
    }

    public void clear() {
        staged.clear();
        upload.clearFileList();
        renderChips();
    }

    private void renderChips() {
        chipRow.removeAll();
        chipRow.setVisible(!staged.isEmpty());
        for (int i = 0; i < staged.size(); i++) {
            final int idx = i;
            AttachmentUpload item = staged.get(i);
            long kb = Math.max(1L, Math.round(item.bytes().length / 1024.0));

            Div chip = new Div();
            chip.getStyle()
                    .set("display", "inline-flex")
                    .set("align-items", "center")
                    .set("gap", "0.3rem")
                    .set("padding", "0.2rem 0.5rem")
                    .set("background", "#e0e7ff")
                    .set("color", "#1e3a8a")
                    .set("border-radius", "999px")
                    .set("font-size", "0.76rem")
                    .set("font-weight", "600");

            Span lbl = new Span(item.fileName() + " (" + kb + " KB)");
            Button rm = new Button("×", e -> {
                if (idx < staged.size()) {
                    staged.remove(idx);
                    renderChips();
                }
            });
            rm.addThemeVariants(ButtonVariant.LUMO_TERTIARY_INLINE, ButtonVariant.LUMO_SMALL);
            rm.getStyle().set("min-width", "18px").set("padding", "0").set("color", "#1e3a8a");

            chip.add(lbl, rm);
            chipRow.add(chip);
        }
    }
}
