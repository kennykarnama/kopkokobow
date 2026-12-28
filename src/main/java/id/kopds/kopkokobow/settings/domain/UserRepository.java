package id.kopds.kopkokobow.settings.domain;

import java.util.List;
import java.util.Optional;

public interface UserRepository {
    Optional<AppUser> findById(Long id);
    Optional<AppUser> findByUsername(String username);
    List<AppUser> findAll();
    void insertIfAbsent(String username, String passwordHash, String fullName, UserRole role, String title);
    long count();
}
