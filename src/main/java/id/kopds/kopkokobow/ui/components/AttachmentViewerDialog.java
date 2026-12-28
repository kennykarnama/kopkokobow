package id.kopds.kopkokobow.ui.components;

import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.html.Anchor;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.Image;
import com.vaadin.flow.component.html.Paragraph;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.notification.NotificationVariant;
import com.vaadin.flow.component.orderedlayout.FlexComponent;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.upload.Upload;
import com.vaadin.flow.server.streams.DownloadHandler;
import com.vaadin.flow.server.streams.UploadHandler;
import com.vaadin.flow.server.streams.UploadMetadata;
import id.kopds.kopkokobow.accounting.application.TransactionAttachmentService;
import id.kopds.kopkokobow.accounting.application.TransactionAttachmentService.AttachmentUpload;
import id.kopds.kopkokobow.accounting.domain.TransactionAttachment;
import id.kopds.kopkokobow.shared.domain.DomainException;

import java.util.List;

/**
 * Dialog for viewing, downloading, adding, and deleting proof photos/PDFs attached to an expense or journal.
 */
public class AttachmentViewerDialog extends Dialog {

    private final Long journalId;
    private final Long expenseRequestId;
    private final transient TransactionAttachmentService service;
    private final boolean canEdit;
    private final String actor;
    private final Runnable onChanged;

    private final VerticalLayout gallery = new VerticalLayout();

    public AttachmentViewerDialog(
            String title,
            Long journalId,
            Long expenseRequestId,
            TransactionAttachmentService service,
            boolean canEdit,
            String actor,
            Runnable onChanged
    ) {
        this.journalId = journalId;
        this.expenseRequestId = expenseRequestId;
        this.service = service;
        this.canEdit = canEdit;
        this.actor = actor;
        this.onChanged = onChanged;

        setHeaderTitle("Bukti Lampiran — " + title);
        setWidth("760px");
        setMaxWidth("96vw");

        VerticalLayout body = new VerticalLayout();
        body.setPadding(false);
        body.setSpacing(true);
        body.setWidthFull();

        if (canEdit) {
            body.add(buildQuickUploadBox());
        }

        gallery.setPadding(false);
        gallery.setSpacing(true);
        gallery.setWidthFull();
        body.add(gallery);

        add(body);
        getFooter().add(new Button("Tutup", e -> close()));

        refreshGallery();
    }

    private Div buildQuickUploadBox() {
        Div box = new Div();
        box.setWidthFull();
        box.getStyle()
                .set("padding", "0.65rem 0.8rem")
                .set("background", "#f8fafc")
                .set("border", "1px dashed var(--kop-border)")
                .set("border-radius", "8px");

        Upload[] ref = new Upload[1];
        UploadHandler handler = UploadHandler.inMemory((UploadMetadata meta, byte[] data) -> {
            UI ui = getUI().orElse(null);
            if (ui == null) return;
            ui.access(() -> {
                try {
                    TransactionAttachment saved = service.attach(
                            journalId, expenseRequestId,
                            new AttachmentUpload(meta.fileName(), meta.contentType(), data),
                            actor
                    );
                    if (ref[0] != null) ref[0].clearFileList();
                    Notification.show("Bukti " + saved.fileName() + " tersimpan (" + saved.formattedSize() + ").",
                            3500, Notification.Position.TOP_END).addThemeVariants(NotificationVariant.LUMO_SUCCESS);
                    refreshGallery();
                    if (onChanged != null) onChanged.run();
                } catch (DomainException ex) {
                    Notification.show(ex.getMessage(), 5000, Notification.Position.TOP_CENTER)
                            .addThemeVariants(NotificationVariant.LUMO_ERROR);
                }
            });
        });

        Upload upload = new Upload(handler);
        ref[0] = upload;
        upload.setMaxFiles(5);
        upload.setMaxFileSize((int) TransactionAttachmentService.MAX_RAW_BYTES);
        upload.setAcceptedFileTypes("image/jpeg", "image/png", "image/webp", "application/pdf",
                ".jpg", ".jpeg", ".png", ".webp", ".pdf");
        upload.setWidthFull();

        Button btn = new Button("Tambah Bukti Foto / PDF", VaadinIcon.PLUS.create());
        btn.addThemeVariants(ButtonVariant.LUMO_SMALL, ButtonVariant.LUMO_PRIMARY);
        btn.getStyle().set("margin", "0");
        upload.setUploadButton(btn);
        upload.setDropLabel(new Span("atau tarik foto nota / PDF ke sini"));

        Div tip = new Div(
                "Tips dari HP: foto nota di HP → kirim ke komputer lewat Bluetooth / WhatsApp Web / kabel USB → pilih filenya di sini (otomatis dikompresi)."
        );
        tip.getStyle().set("font-size", "0.74rem").set("color", "var(--kop-muted)").set("margin-top", "0.3rem");

        box.add(upload, tip);
        return box;
    }

    private void refreshGallery() {
        gallery.removeAll();
        List<TransactionAttachment> items = expenseRequestId != null
                ? service.listForExpense(expenseRequestId)
                : service.listForJournal(journalId);

        if (items.isEmpty()) {
            Paragraph empty = new Paragraph("Belum ada foto nota atau bukti PDF yang dilampirkan.");
            empty.getStyle().set("color", "var(--kop-muted)").set("text-align", "center").set("margin", "1rem 0");
            gallery.add(empty);
            return;
        }

        for (TransactionAttachment att : items) {
            gallery.add(buildAttachmentCard(att));
        }
    }

    private Div buildAttachmentCard(TransactionAttachment att) {
        Div card = new Div();
        card.setWidthFull();
        card.getStyle()
                .set("padding", "0.7rem 0.85rem")
                .set("border", "1px solid var(--kop-border)")
                .set("border-radius", "10px")
                .set("background", "#ffffff");

        Div meta = new Div();
        Span name = new Span(att.fileName());
        name.getStyle().set("font-weight", "700").set("font-size", "0.86rem").set("display", "block");
        Span info = new Span(att.formattedSize() + "  •  diunggah oleh " + att.uploadedBy() + "  •  " + att.uploadedAt());
        info.getStyle().set("font-size", "0.75rem").set("color", "var(--kop-muted)");
        meta.add(name, info);

        DownloadHandler dlHandler = event -> {
            byte[] bytes = service.loadContent(att.id()).orElse(new byte[0]);
            event.attachment(att.fileName());
            event.setContentType(att.contentType());
            event.setContentLength(bytes.length);
            event.getOutputStream().write(bytes);
        };
        Anchor dlLink = new Anchor(dlHandler, "");
        Button dlBtn = new Button(att.isPdf() ? "Unduh / Buka PDF" : "Unduh", VaadinIcon.DOWNLOAD.create());
        dlBtn.addThemeVariants(ButtonVariant.LUMO_SMALL, ButtonVariant.LUMO_CONTRAST);
        dlBtn.getStyle().set("margin", "0");
        dlLink.add(dlBtn);

        HorizontalLayout actions = new HorizontalLayout(dlLink);
        actions.setSpacing(false);
        actions.getStyle().set("gap", "0.35rem");
        actions.setAlignItems(FlexComponent.Alignment.CENTER);

        if (canEdit) {
            Button delBtn = new Button("Hapus", VaadinIcon.TRASH.create(), e -> {
                try {
                    service.deleteAttachment(att.id(), actor, "Hapus lampiran dari viewer");
                    Notification.show("Lampiran " + att.fileName() + " dihapus.", 3000, Notification.Position.TOP_END);
                    refreshGallery();
                    if (onChanged != null) onChanged.run();
                } catch (DomainException ex) {
                    Notification.show(ex.getMessage(), 5000, Notification.Position.TOP_CENTER)
                            .addThemeVariants(NotificationVariant.LUMO_ERROR);
                }
            });
            delBtn.addThemeVariants(ButtonVariant.LUMO_SMALL, ButtonVariant.LUMO_ERROR, ButtonVariant.LUMO_TERTIARY);
            delBtn.getStyle().set("margin", "0");
            actions.add(delBtn);
        }

        HorizontalLayout hdr = new HorizontalLayout(meta, actions);
        hdr.setWidthFull();
        hdr.setAlignItems(FlexComponent.Alignment.CENTER);
        hdr.expand(meta);
        hdr.getStyle().set("flex-wrap", "wrap").set("gap", "0.5rem");
        card.add(hdr);

        if (att.isImage()) {
            DownloadHandler inlineHandler = event -> {
                byte[] bytes = service.loadContent(att.id()).orElse(new byte[0]);
                event.inline(att.fileName());
                event.setContentType(att.contentType());
                event.setContentLength(bytes.length);
                event.getOutputStream().write(bytes);
            };
            Image img = new Image(inlineHandler, att.fileName());
            img.getStyle()
                    .set("display", "block")
                    .set("max-width", "100%")
                    .set("max-height", "460px")
                    .set("object-fit", "contain")
                    .set("margin", "0.65rem auto 0 auto")
                    .set("border-radius", "8px")
                    .set("border", "1px solid var(--kop-border)");
            card.add(img);
        } else {
            Span pdfBadge = new Span("Dokumen PDF — klik 'Unduh / Buka PDF' di atas untuk melihat isinya.");
            pdfBadge.addClassName("kop-badge-warn");
            pdfBadge.getStyle().set("display", "inline-block").set("margin-top", "0.55rem");
            card.add(pdfBadge);
        }
        return card;
    }
}
