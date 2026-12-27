package id.kopds.kopkokobow.accounting.application;

import id.kopds.kopkokobow.accounting.domain.AuditLogEntry;
import id.kopds.kopkokobow.accounting.domain.DeletedAttachmentAuditRow;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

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

    public List<AuditLogEntry> searchLogs(
            Integer fiscalYear,
            Integer month,
            String actionFilter,
            String actorFilter,
            String query,
            int limit
    ) {
        int safeLimit = Math.max(1, Math.min(500, limit));
        String periodPattern = null;
        if (fiscalYear != null) {
            periodPattern = (month != null && month >= 1 && month <= 12)
                    ? String.format("%d-%02d", fiscalYear, month)
                    : fiscalYear + "-";
        }
        String normAction = (actionFilter == null || actionFilter.isBlank() || "SEMUA".equalsIgnoreCase(actionFilter))
                ? null : actionFilter.trim();
        String normActor = (actorFilter == null || actorFilter.isBlank() || "SEMUA".equalsIgnoreCase(actorFilter))
                ? null : actorFilter.trim().toLowerCase(Locale.ROOT);
        String normQuery = (query == null || query.isBlank()) ? null : query.trim().toLowerCase(Locale.ROOT);

        final String pat = periodPattern;
        return listRecent(500).stream()
                .filter(e -> {
                    if (pat != null) {
                        boolean match = contains(e.entityId(), pat)
                                || contains(e.details(), pat)
                                || contains(e.createdAt(), pat);
                        if (!match) return false;
                    }
                    if (normAction != null && !normAction.equalsIgnoreCase(e.action())) {
                        return false;
                    }
                    if (normActor != null && (e.actor() == null || !e.actor().trim().toLowerCase(Locale.ROOT).equals(normActor))) {
                        return false;
                    }
                    if (normQuery != null) {
                        String friendly = friendlyAction(e.action()).toLowerCase(Locale.ROOT);
                        boolean hit = containsIgnoreCase(e.actor(), normQuery)
                                || containsIgnoreCase(e.action(), normQuery)
                                || friendly.contains(normQuery)
                                || containsIgnoreCase(e.entityId(), normQuery)
                                || containsIgnoreCase(e.details(), normQuery);
                        if (!hit) return false;
                    }
                    return true;
                })
                .limit(safeLimit)
                .toList();
    }

    public List<String> listDistinctActors() {
        return jdbc.sql("SELECT DISTINCT actor FROM audit_logs ORDER BY actor ASC")
                .query(String.class)
                .list();
    }

    public List<DeletedAttachmentAuditRow> listDeletedAttachments(Integer fiscalYear) {
        if (fiscalYear != null) {
            return jdbc.sql("""
                    SELECT ta.id, j.voucher_no, j.entry_date, ta.file_name,
                           ta.uploaded_by, ta.uploaded_at, ta.deleted_by, ta.deleted_at, ta.delete_reason
                    FROM transaction_attachments ta
                    LEFT JOIN journals j ON j.id = ta.journal_id
                    WHERE ta.deleted_at IS NOT NULL
                      AND (j.fiscal_year = :fy OR j.fiscal_year IS NULL)
                    ORDER BY ta.id DESC
                    LIMIT 200
                    """)
                    .param("fy", fiscalYear)
                    .query((rs, rowNum) -> new DeletedAttachmentAuditRow(
                            rs.getLong("id"),
                            rs.getString("voucher_no"),
                            rs.getString("entry_date"),
                            rs.getString("file_name"),
                            rs.getString("uploaded_by"),
                            rs.getString("uploaded_at"),
                            rs.getString("deleted_by"),
                            rs.getString("deleted_at"),
                            rs.getString("delete_reason")
                    ))
                    .list();
        }
        return jdbc.sql("""
                SELECT ta.id, j.voucher_no, j.entry_date, ta.file_name,
                       ta.uploaded_by, ta.uploaded_at, ta.deleted_by, ta.deleted_at, ta.delete_reason
                FROM transaction_attachments ta
                LEFT JOIN journals j ON j.id = ta.journal_id
                WHERE ta.deleted_at IS NOT NULL
                ORDER BY ta.id DESC
                LIMIT 200
                """)
                .query((rs, rowNum) -> new DeletedAttachmentAuditRow(
                        rs.getLong("id"),
                        rs.getString("voucher_no"),
                        rs.getString("entry_date"),
                        rs.getString("file_name"),
                        rs.getString("uploaded_by"),
                        rs.getString("uploaded_at"),
                        rs.getString("deleted_by"),
                        rs.getString("deleted_at"),
                        rs.getString("delete_reason")
                ))
                .list();
    }

    private static boolean contains(String haystack, String needle) {
        return haystack != null && haystack.contains(needle);
    }

    private static boolean containsIgnoreCase(String haystack, String lowerNeedle) {
        return haystack != null && haystack.toLowerCase(Locale.ROOT).contains(lowerNeedle);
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
