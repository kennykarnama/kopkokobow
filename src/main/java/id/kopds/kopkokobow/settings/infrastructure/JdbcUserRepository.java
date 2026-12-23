package id.kopds.kopkokobow.settings.infrastructure;

import id.kopds.kopkokobow.settings.domain.AppUser;
import id.kopds.kopkokobow.settings.domain.UserRepository;
import id.kopds.kopkokobow.settings.domain.UserRole;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

@Repository
public class JdbcUserRepository implements UserRepository {

    private final JdbcClient jdbc;

    public JdbcUserRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<AppUser> findByUsername(String username) {
        return jdbc.sql("""
                SELECT id, username, password_hash, full_name, role, title, active
                FROM app_users WHERE LOWER(username) = LOWER(:username)
                """)
                .param("username", username)
                .query((rs, rowNum) -> new AppUser(
                        rs.getLong("id"),
                        rs.getString("username"),
                        rs.getString("password_hash"),
                        rs.getString("full_name"),
                        UserRole.valueOf(rs.getString("role")),
                        rs.getString("title"),
                        rs.getInt("active") == 1
                ))
                .optional();
    }

    @Override
    public List<AppUser> findAll() {
        return jdbc.sql("""
                SELECT id, username, password_hash, full_name, role, title, active
                FROM app_users ORDER BY id ASC
                """)
                .query((rs, rowNum) -> new AppUser(
                        rs.getLong("id"),
                        rs.getString("username"),
                        rs.getString("password_hash"),
                        rs.getString("full_name"),
                        UserRole.valueOf(rs.getString("role")),
                        rs.getString("title"),
                        rs.getInt("active") == 1
                ))
                .list();
    }

    @Override
    public void insertIfAbsent(String username, String passwordHash, String fullName, UserRole role, String title) {
        if (findByUsername(username).isPresent()) {
            return;
        }
        jdbc.sql("""
                INSERT INTO app_users (username, password_hash, full_name, role, title, active, created_at)
                VALUES (:username, :passwordHash, :fullName, :role, :title, 1, :createdAt)
                """)
                .param("username", username)
                .param("passwordHash", passwordHash)
                .param("fullName", fullName)
                .param("role", role.name())
                .param("title", title)
                .param("createdAt", Instant.now().toString())
                .update();
    }

    @Override
    public long count() {
        Long c = jdbc.sql("SELECT COUNT(*) FROM app_users").query(Long.class).single();
        return c == null ? 0L : c;
    }
}
