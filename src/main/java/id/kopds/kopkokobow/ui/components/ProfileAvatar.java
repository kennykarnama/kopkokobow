package id.kopds.kopkokobow.ui.components;

import com.vaadin.flow.component.avatar.Avatar;
import id.kopds.kopkokobow.membership.domain.Member;
import id.kopds.kopkokobow.settings.domain.AppUser;
import id.kopds.kopkokobow.shared.application.ProfilePhotoService;

import java.util.Base64;

/**
 * Circular avatar component that renders a member/user profile photo when available,
 * falling back deterministically to colored initials.
 */
public class ProfileAvatar extends Avatar {

    public ProfileAvatar(String name, String colorKey, String imageUrl, int sizePx) {
        super(name == null ? "" : name);
        setAbbreviation(ProfilePhotoService.computeInitials(name));
        setColorIndex(ProfilePhotoService.colorIndexFor(colorKey != null ? colorKey : name));
        if (imageUrl != null && !imageUrl.isBlank()) {
            setImage(imageUrl);
        }
        String px = sizePx + "px";
        setWidth(px);
        setHeight(px);
        getStyle().set("flex-shrink", "0");
    }

    public static ProfileAvatar forMember(Member m, int sizePx) {
        String key = "M:" + m.id() + ":" + m.nama();
        return new ProfileAvatar(m.nama(), key, m.avatarUrl(), sizePx);
    }

    public static ProfileAvatar forUser(AppUser u, int sizePx) {
        String key = "U:" + u.id() + ":" + u.username();
        return new ProfileAvatar(u.fullName(), key, u.avatarUrl(), sizePx);
    }

    public static ProfileAvatar forPreview(String name, String imageUrl, int sizePx) {
        return new ProfileAvatar(name, name, imageUrl, sizePx);
    }

    public void updateInitials(String name) {
        setName(name == null ? "" : name);
        setAbbreviation(ProfilePhotoService.computeInitials(name));
        setColorIndex(ProfilePhotoService.colorIndexFor(name));
    }

    public void setPreviewBytes(byte[] bytes, String contentType) {
        if (bytes == null || bytes.length == 0) {
            clearImage();
            return;
        }
        String mime = (contentType == null || contentType.isBlank()) ? "image/jpeg" : contentType.trim();
        setImage("data:" + mime + ";base64," + Base64.getEncoder().encodeToString(bytes));
    }

    public void clearImage() {
        setImage(null);
    }
}
