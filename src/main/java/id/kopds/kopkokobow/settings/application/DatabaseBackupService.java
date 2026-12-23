package id.kopds.kopkokobow.settings.application;

import id.kopds.kopkokobow.settings.infrastructure.DatabaseConfig.DatabaseInfo;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;

@Service
public class DatabaseBackupService {

    private static final List<String> EXPORT_TABLES = List.of(
            "accounts",
            "fiscal_years",
            "app_settings",
            "members",
            "member_savings",
            "dues_payments",
            "loans",
            "loan_payments",
            "komparador_lenders",
            "komparador_tranches",
            "komparador_payments",
            "journals",
            "journal_lines"
    );

    private final DatabaseInfo databaseInfo;
    private final JdbcClient jdbc;

    public DatabaseBackupService(DatabaseInfo databaseInfo, JdbcClient jdbc) {
        this.databaseInfo = databaseInfo;
        this.jdbc = jdbc;
    }

    public DatabaseInfo getDatabaseInfo() {
        return databaseInfo;
    }

    /**
     * Generates a portable logical JSON snapshot of all cooperative tables.
     */
    public byte[] createJsonSnapshotBytes() {
        StringBuilder sb = new StringBuilder(65536);
        sb.append("{\n");
        sb.append("  \"exportedAt\": ").append(jsonString(Instant.now().toString())).append(",\n");
        sb.append("  \"database\": ").append(jsonString(databaseInfo.providerLabel())).append(",\n");
        sb.append("  \"tables\": {\n");

        for (int t = 0; t < EXPORT_TABLES.size(); t++) {
            String table = EXPORT_TABLES.get(t);
            List<Map<String, Object>> rows = jdbc.sql("SELECT * FROM " + table).query().listOfRows();
            sb.append("    ").append(jsonString(table)).append(": [\n");
            for (int r = 0; r < rows.size(); r++) {
                sb.append("      {");
                Map<String, Object> row = rows.get(r);
                int c = 0;
                for (Map.Entry<String, Object> e : row.entrySet()) {
                    if (c++ > 0) sb.append(", ");
                    sb.append(jsonString(e.getKey())).append(": ").append(jsonValue(e.getValue()));
                }
                sb.append("}").append(r < rows.size() - 1 ? "," : "").append("\n");
            }
            sb.append("    ]").append(t < EXPORT_TABLES.size() - 1 ? "," : "").append("\n");
        }

        sb.append("  }\n}\n");
        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    private String jsonValue(Object val) {
        if (val == null) return "null";
        if (val instanceof Number || val instanceof Boolean) return String.valueOf(val);
        return jsonString(String.valueOf(val));
    }

    private String jsonString(String s) {
        StringBuilder out = new StringBuilder(s.length() + 4);
        out.append('"');
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            switch (ch) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\b' -> out.append("\\b");
                case '\f' -> out.append("\\f");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> {
                    if (ch < 0x20) {
                        out.append(String.format("\\u%04x", (int) ch));
                    } else {
                        out.append(ch);
                    }
                }
            }
        }
        out.append('"');
        return out.toString();
    }
}
