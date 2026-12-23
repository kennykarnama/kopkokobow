package id.kopds.kopkokobow.settings.domain;

public record AppUser(
        Long id,
        String username,
        String passwordHash,
        String fullName,
        UserRole role,
        String title,
        boolean active
) {}
