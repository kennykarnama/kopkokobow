package id.kopds.kopkokobow.accounting.application;

import id.kopds.kopkokobow.accounting.domain.AuditLogEntry;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * Append-only audit log service recording period locks, revisions, voids, and attachment soft-deletes.
 */
@Service
public class AuditLogService {

    private static final DateTimeFormatter TS_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final JdbcClient jdbc;

    public AuditLogService(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public void record(String actor, String action, String entityType, String entityId, String details) {
        String safeActor = (actor == null || actor.isBlank()) ? "system" : actor.trim();
        String now = LocalDateTime.now().format(TS_FMT);
        jdbc.sql("""
                INSERT INTO audit_logs (actor, action, entity_type, entity_id, details, created_at)
                VALUES (:actor, :action, :etype, :eid, :details, :cat)
                """)
                .param("actor", safeActor)
                .param("action", action == null ? "UNKNOWN" : action)
                .param("etype", entityType)
                .param("eid", entityId)
                .param("details", details == null ? "" : details)
                .param("cat", now)
                .update();
    }

    public List<AuditLogEntry> listRecent(int limit) {
        int safeLimit = Math.max(1, Math.min(500, limit));
        return jdbc.sql("""
                SELECT id, actor, action, entity_type, entity_id, details, created_at
                FROM audit_logs
                ORDER BY id DESC
                LIMIT :lim
                """)
                .param("lim", safeLimit)
                .query((rs, rowNum) -> new AuditLogEntry(
                        rs.getLong("id"),
                        rs.getString("actor"),
                        rs.getString("action"),
                        rs.getString("entity_type"),
                        rs.getString("entity_id"),
                        rs.getString("details"),
                        rs.getString("created_at")
                ))
                .list();
    }

    public List<AuditLogEntry> listFiltered(Integer fiscalYear, Integer month, int limit) {
        if (fiscalYear == null) {
            return listRecent(limit);
        }
        int safeLimit = Math.max(1, Math.min(500, limit));
        String pattern = (month != null && month >= 1 && month <= 12)
                ? String.format("%d-%02d%%", fiscalYear, month)
                : fiscalYear + "-%";
        return jdbc.sql("""
                SELECT id, actor, action, entity_type, entity_id, details, created_at
                FROM audit_logs
                WHERE entity_id LIKE :pat OR details LIKE :pat OR created_at LIKE :pat
                ORDER BY id DESC
                LIMIT :lim
                """)
                .param("pat", pattern)
                .param("lim", safeLimit)
                .query((rs, rowNum) -> new AuditLogEntry(
                        rs.getLong("id"),
                        rs.getString("actor"),
                        rs.getString("action"),
                        rs.getString("entity_type"),
                        rs.getString("entity_id"),
                        rs.getString("details"),
                        rs.getString("created_at")
                ))
                .list();
    }

    public static String friendlyAction(String raw) {
        if (raw == null) return "-";
        return switch (raw) {
            case "PERIOD_LOCKED" -> "Kunci Periode (v1)";
            case "PERIOD_UNLOCKED_FOR_REVISION" -> "Buka Revisi";
            case "PERIOD_REVISED" -> "Simpan Revisi & Kunci";
            case "JOURNAL_POSTED_IN_REVISION" -> "Input Jurnal Saat Revisi";
            case "JOURNAL_VOIDED" -> "Batal / Void Jurnal";
            case "JOURNAL_VOIDED_IN_REVISION" -> "Void Jurnal Saat Revisi";
            case "ATTACHMENT_DELETED" -> "Hapus Lampiran (Soft)";
            default -> raw;
        };
    }
}
