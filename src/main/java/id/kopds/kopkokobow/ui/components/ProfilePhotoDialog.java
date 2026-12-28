package id.kopds.kopkokobow.ui.components;

import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.notification.NotificationVariant;
import com.vaadin.flow.component.orderedlayout.FlexComponent;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.upload.Upload;
import com.vaadin.flow.server.streams.UploadHandler;
import com.vaadin.flow.server.streams.UploadMetadata;
import id.kopds.kopkokobow.shared.application.ProfilePhotoService;
import id.kopds.kopkokobow.shared.domain.DomainException;
import id.kopds.kopkokobow.shared.domain.ProfilePhoto.OwnerType;

/**
 * Reusable dialog to upload, preview, replace, or remove a Member or User profile photo.
 * Automatically falls back to an initial picture when no photo is stored.
 */
public class ProfilePhotoDialog extends Dialog {

    private String pendingFileName;
    private String pendingContentType;
    private byte[] pendingBytes;

    public ProfilePhotoDialog(
            OwnerType ownerType,
            Long ownerId,
            String displayName,
            String currentAvatarUrl,
            ProfilePhotoService photoService,
            String actor,
            Runnable onChanged
    ) {
        String label = ownerType == OwnerType.MEMBER ? "Anggota" : "Pengguna";
        setHeaderTitle("Foto Profil " + label + " — " + displayName);
        setWidth("420px");

        ProfileAvatar preview = ProfileAvatar.forPreview(displayName, currentAvatarUrl, 96);
        preview.setColorIndex(ProfilePhotoService.colorIndexFor(
                (ownerType == OwnerType.MEMBER ? "M:" : "U:") + ownerId + ":" + displayName
        ));

        Span hint = new Span("Format JPG, PNG, atau WebP (maks. 5 MB). Foto otomatis dipotong persegi & dikompresi.");
        hint.getStyle()
                .set("font-size", "0.78rem")
                .set("color", "var(--kop-muted)")
                .set("text-align", "center");

        Button saveBtn = new Button("Simpan Foto", VaadinIcon.CHECK.create());
        saveBtn.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        saveBtn.setEnabled(false);

        UploadHandler handler = UploadHandler.inMemory((UploadMetadata meta, byte[] data) -> {
            UI ui = getUI().orElse(null);
            com.vaadin.flow.server.Command apply = () -> {
                pendingFileName = meta.fileName();
                pendingContentType = meta.contentType();
                pendingBytes = data;
                preview.setPreviewBytes(data, meta.contentType());
                saveBtn.setEnabled(true);
            };
            if (ui != null) {
                ui.access(apply);
            } else {
                apply.execute();
            }
        });

        Upload upload = new Upload(handler);
        upload.setMaxFiles(1);
        upload.setMaxFileSize((int) ProfilePhotoService.MAX_RAW_BYTES);
        upload.setAcceptedFileTypes("image/jpeg", "image/png", "image/webp", ".jpg", ".jpeg", ".png", ".webp");
        upload.setWidthFull();
        Button chooseBtn = new Button("Pilih Foto", VaadinIcon.CAMERA.create());
        chooseBtn.addThemeVariants(ButtonVariant.LUMO_SMALL);
        upload.setUploadButton(chooseBtn);
        upload.setDropLabel(new Span("atau tarik foto ke sini"));
        upload.addFileRejectedListener(e -> Notification.show(
                "Foto ditolak: " + e.getErrorMessage() + " (JPG/PNG/WebP, maks. 5 MB)",
                5000, Notification.Position.TOP_CENTER
        ).addThemeVariants(NotificationVariant.LUMO_ERROR));

        VerticalLayout body = new VerticalLayout(preview, hint, upload);
        body.setAlignItems(FlexComponent.Alignment.CENTER);
        body.setPadding(false);
        body.setSpacing(true);
        add(body);

        Button removeBtn = new Button("Hapus Foto", VaadinIcon.TRASH.create(), e -> {
            try {
                if (ownerType == OwnerType.MEMBER) {
                    photoService.removeMemberPhoto(ownerId, actor);
                } else {
                    photoService.removeUserPhoto(ownerId, actor);
                }
                close();
                Notification.show("Foto profil dihapus (menggunakan gambar inisial).",
                        3500, Notification.Position.TOP_CENTER).addThemeVariants(NotificationVariant.LUMO_SUCCESS);
                if (onChanged != null) onChanged.run();
            } catch (DomainException ex) {
                Notification.show(ex.getMessage(), 5000, Notification.Position.TOP_CENTER)
                        .addThemeVariants(NotificationVariant.LUMO_ERROR);
            }
        });
        removeBtn.addThemeVariants(ButtonVariant.LUMO_ERROR, ButtonVariant.LUMO_TERTIARY);
        removeBtn.setEnabled(currentAvatarUrl != null && !currentAvatarUrl.isBlank());

        Button cancelBtn = new Button("Batal", e -> close());

        saveBtn.addClickListener(e -> {
            try {
                if (ownerType == OwnerType.MEMBER) {
                    photoService.saveMemberPhoto(ownerId, pendingFileName, pendingContentType, pendingBytes, actor);
                } else {
                    photoService.saveUserPhoto(ownerId, pendingFileName, pendingContentType, pendingBytes, actor);
                }
                close();
                Notification.show("Foto profil berhasil disimpan.",
                        3500, Notification.Position.TOP_CENTER).addThemeVariants(NotificationVariant.LUMO_SUCCESS);
                if (onChanged != null) onChanged.run();
            } catch (DomainException ex) {
                Notification.show(ex.getMessage(), 5000, Notification.Position.TOP_CENTER)
                        .addThemeVariants(NotificationVariant.LUMO_ERROR);
            }
        });

        Div spacer = new Div();
        spacer.getStyle().set("flex-grow", "1");
        getFooter().add(removeBtn, spacer, cancelBtn, saveBtn);
    }
}
