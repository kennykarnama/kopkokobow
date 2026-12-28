package id.kopds.kopkokobow.settings.domain;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

public record AppUser(
        Long id,
        String username,
        String passwordHash,
        String fullName,
        UserRole role,
        String title,
        boolean active,
        String profilePhotoUpdatedAt
) {
    public boolean hasProfilePhoto() {
        return profilePhotoUpdatedAt != null && !profilePhotoUpdatedAt.isBlank();
    }

    public String avatarUrl() {
        if (!hasProfilePhoto() || id == null) {
            return null;
        }
        return "/api/avatars/users/" + id + "?v=" + URLEncoder.encode(profilePhotoUpdatedAt, StandardCharsets.UTF_8);
    }
}
