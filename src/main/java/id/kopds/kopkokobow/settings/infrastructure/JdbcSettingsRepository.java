package id.kopds.kopkokobow.settings.infrastructure;

import id.kopds.kopkokobow.settings.domain.SettingsRepository;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

@Repository
public class JdbcSettingsRepository implements SettingsRepository {

    private final JdbcClient jdbc;

    public JdbcSettingsRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Map<String, String> findAll() {
        Map<String, String> result = new LinkedHashMap<>();
        jdbc.sql("SELECT setting_key, setting_value FROM app_settings ORDER BY setting_key ASC")
                .query((rs, rowNum) -> {
                    result.put(rs.getString("setting_key"), rs.getString("setting_value"));
                    return null;
                })
                .list();
        return result;
    }

    @Override
    public void saveAll(Map<String, String> values) {
        String now = Instant.now().toString();
        for (Map.Entry<String, String> e : values.entrySet()) {
            jdbc.sql("""
                    UPDATE app_settings
                    SET setting_value = :val, updated_at = :now
                    WHERE setting_key = :key
                    """)
                    .param("val", e.getValue())
                    .param("now", now)
                    .param("key", e.getKey())
                    .update();
        }
    }
}
