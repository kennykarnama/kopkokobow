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

    private static final String BASE_SELECT = """
            SELECT u.id, u.username, u.password_hash, u.full_name, u.role, u.title, u.active,
                   pp.updated_at AS photo_updated_at
            FROM app_users u
            LEFT JOIN profile_photos pp ON pp.owner_type = 'USER' AND pp.owner_id = u.id
            """;

    private final JdbcClient jdbc;

    public JdbcUserRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<AppUser> findById(Long id) {
        return jdbc.sql(BASE_SELECT + " WHERE u.id = :id")
                .param("id", id)
                .query(this::mapUser)
                .optional();
    }

    @Override
    public Optional<AppUser> findByUsername(String username) {
        return jdbc.sql(BASE_SELECT + " WHERE LOWER(u.username) = LOWER(:username)")
                .param("username", username)
                .query(this::mapUser)
                .optional();
    }

    @Override
    public List<AppUser> findAll() {
        return jdbc.sql(BASE_SELECT + " ORDER BY u.id ASC")
                .query(this::mapUser)
                .list();
    }

    private AppUser mapUser(java.sql.ResultSet rs, int rowNum) throws java.sql.SQLException {
        return new AppUser(
                rs.getLong("id"),
                rs.getString("username"),
                rs.getString("password_hash"),
                rs.getString("full_name"),
                UserRole.valueOf(rs.getString("role")),
                rs.getString("title"),
                rs.getInt("active") == 1,
                rs.getString("photo_updated_at")
        );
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
