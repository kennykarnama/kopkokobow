package id.kopds.kopkokobow.settings.domain;

import java.util.Map;

public interface SettingsRepository {
    Map<String, String> findAll();
    void saveAll(Map<String, String> values);
}
