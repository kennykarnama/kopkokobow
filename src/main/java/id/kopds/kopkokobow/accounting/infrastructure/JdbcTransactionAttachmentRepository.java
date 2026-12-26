package id.kopds.kopkokobow.accounting.infrastructure;

import id.kopds.kopkokobow.accounting.domain.TransactionAttachment;
import id.kopds.kopkokobow.accounting.domain.TransactionAttachmentRepository;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Repository
public class JdbcTransactionAttachmentRepository implements TransactionAttachmentRepository {

    private static final DateTimeFormatter TS_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final JdbcClient jdbc;

    public JdbcTransactionAttachmentRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public TransactionAttachment insert(
            Long journalId,
            Long expenseRequestId,
            String fileName,
            String contentType,
            byte[] content,
            String uploadedBy
    ) {
        String now = LocalDateTime.now().format(TS_FMT);
        KeyHolder kh = new GeneratedKeyHolder();
        jdbc.sql("""
                INSERT INTO transaction_attachments
                    (journal_id, expense_request_id, file_name, content_type, file_size_bytes, content, uploaded_by, uploaded_at)
                VALUES
                    (:jid, :eid, :fname, :ctype, :fsize, :content, :uby, :uat)
                """)
                .param("jid", journalId)
                .param("eid", expenseRequestId)
                .param("fname", fileName)
                .param("ctype", contentType)
                .param("fsize", (long) content.length)
                .param("content", content)
                .param("uby", uploadedBy == null || uploadedBy.isBlank() ? "system" : uploadedBy)
                .param("uat", now)
                .update(kh, "id");
        Long id = kh.getKey().longValue();
        return new TransactionAttachment(
                id, journalId, expenseRequestId, fileName, contentType, content.length,
                uploadedBy == null || uploadedBy.isBlank() ? "system" : uploadedBy, now
        );
    }

    @Override
    public List<TransactionAttachment> findByJournalId(Long journalId) {
        if (journalId == null) return List.of();
        return jdbc.sql("""
                SELECT id, journal_id, expense_request_id, file_name, content_type, file_size_bytes, uploaded_by, uploaded_at
                FROM transaction_attachments
                WHERE deleted_at IS NULL
                  AND (journal_id = :jid
                       OR expense_request_id IN (SELECT id FROM expense_requests WHERE journal_id = :jid))
                ORDER BY id ASC
                """)
                .param("jid", journalId)
                .query((rs, rowNum) -> mapRow(rs))
                .list();
    }

    @Override
    public List<TransactionAttachment> findByExpenseRequestId(Long expenseRequestId) {
        if (expenseRequestId == null) return List.of();
        return jdbc.sql("""
                SELECT id, journal_id, expense_request_id, file_name, content_type, file_size_bytes, uploaded_by, uploaded_at
                FROM transaction_attachments
                WHERE deleted_at IS NULL
                  AND (expense_request_id = :eid
                       OR (journal_id IS NOT NULL AND journal_id = (SELECT journal_id FROM expense_requests WHERE id = :eid)))
                ORDER BY id ASC
                """)
                .param("eid", expenseRequestId)
                .query((rs, rowNum) -> mapRow(rs))
                .list();
    }

    @Override
    public Optional<byte[]> findContentById(Long attachmentId) {
        if (attachmentId == null) return Optional.empty();
        return jdbc.sql("SELECT content FROM transaction_attachments WHERE id = :id AND deleted_at IS NULL")
                .param("id", attachmentId)
                .query((rs, rowNum) -> rs.getBytes("content"))
                .optional();
    }

    @Override
    public Map<Long, Integer> countByJournalIds(Collection<Long> journalIds) {
        if (journalIds == null || journalIds.isEmpty()) return Map.of();
        List<Long> clean = journalIds.stream().filter(id -> id != null).distinct().toList();
        if (clean.isEmpty()) return Map.of();
        Map<Long, Integer> counts = new HashMap<>();
        jdbc.sql("""
                SELECT t.jid, COUNT(DISTINCT t.att_id) AS cnt
                FROM (
                    SELECT journal_id AS jid, id AS att_id
                    FROM transaction_attachments
                    WHERE deleted_at IS NULL AND journal_id IN (:ids)
                    UNION
                    SELECT er.journal_id AS jid, a.id AS att_id
                    FROM transaction_attachments a
                    JOIN expense_requests er ON er.id = a.expense_request_id
                    WHERE a.deleted_at IS NULL AND er.journal_id IN (:ids)
                ) t
                GROUP BY t.jid
                """)
                .param("ids", clean)
                .query((rs, rowNum) -> {
                    counts.put(rs.getLong("jid"), rs.getInt("cnt"));
                    return null;
                })
                .list();
        return counts;
    }

    @Override
    public Map<Long, Integer> countByExpenseRequestIds(Collection<Long> expenseRequestIds) {
        if (expenseRequestIds == null || expenseRequestIds.isEmpty()) return Map.of();
        List<Long> clean = expenseRequestIds.stream().filter(id -> id != null).distinct().toList();
        if (clean.isEmpty()) return Map.of();
        Map<Long, Integer> counts = new HashMap<>();
        jdbc.sql("""
                SELECT t.eid, COUNT(DISTINCT t.att_id) AS cnt
                FROM (
                    SELECT expense_request_id AS eid, id AS att_id
                    FROM transaction_attachments
                    WHERE deleted_at IS NULL AND expense_request_id IN (:ids)
                    UNION
                    SELECT er.id AS eid, a.id AS att_id
                    FROM transaction_attachments a
                    JOIN expense_requests er ON er.journal_id = a.journal_id
                    WHERE a.deleted_at IS NULL AND er.id IN (:ids) AND er.journal_id IS NOT NULL
                ) t
                GROUP BY t.eid
                """)
                .param("ids", clean)
                .query((rs, rowNum) -> {
                    counts.put(rs.getLong("eid"), rs.getInt("cnt"));
                    return null;
                })
                .list();
        return counts;
    }

    @Override
    public void linkExpenseAttachmentsToJournal(Long expenseRequestId, Long journalId) {
        if (expenseRequestId == null || journalId == null) return;
        jdbc.sql("""
                UPDATE transaction_attachments
                SET journal_id = :jid
                WHERE expense_request_id = :eid AND journal_id IS NULL
                """)
                .param("jid", journalId)
                .param("eid", expenseRequestId)
                .update();
    }

    @Override
    public Optional<LocalDate> findJournalEntryDateByJournalId(Long journalId) {
        if (journalId == null) return Optional.empty();
        return jdbc.sql("SELECT entry_date FROM journals WHERE id = :id")
                .param("id", journalId)
                .query(String.class)
                .optional()
                .filter(s -> s != null && s.length() >= 10)
                .map(s -> LocalDate.parse(s.substring(0, 10)));
    }

    @Override
    public Optional<LocalDate> findJournalEntryDateByAttachmentId(Long attachmentId) {
        if (attachmentId == null) return Optional.empty();
        return jdbc.sql("""
                SELECT j.entry_date
                FROM transaction_attachments a
                LEFT JOIN expense_requests er ON er.id = a.expense_request_id
                LEFT JOIN journals j ON j.id = COALESCE(a.journal_id, er.journal_id)
                WHERE a.id = :id
                """)
                .param("id", attachmentId)
                .query(String.class)
                .optional()
                .filter(s -> s != null && s.length() >= 10)
                .map(s -> LocalDate.parse(s.substring(0, 10)));
    }

    @Override
    public void softDeleteById(Long attachmentId, String actor, String reason) {
        if (attachmentId == null) return;
        String now = LocalDateTime.now().format(TS_FMT);
        String safeActor = (actor == null || actor.isBlank()) ? "system" : actor.trim();
        String safeReason = (reason == null || reason.isBlank()) ? "Dihapus pengguna" : reason.trim();
        jdbc.sql("""
                UPDATE transaction_attachments
                SET deleted_at = :dat, deleted_by = :dby, delete_reason = :dreason
                WHERE id = :id AND deleted_at IS NULL
                """)
                .param("dat", now)
                .param("dby", safeActor)
                .param("dreason", safeReason)
                .param("id", attachmentId)
                .update();
    }

    @Override
    public void deleteById(Long attachmentId) {
        softDeleteById(attachmentId, "system", "Dihapus");
    }

    private TransactionAttachment mapRow(ResultSet rs) throws SQLException {
        long jidRaw = rs.getLong("journal_id");
        Long jid = rs.wasNull() ? null : jidRaw;
        long eidRaw = rs.getLong("expense_request_id");
        Long eid = rs.wasNull() ? null : eidRaw;
        return new TransactionAttachment(
                rs.getLong("id"),
                jid,
                eid,
                rs.getString("file_name"),
                rs.getString("content_type"),
                rs.getLong("file_size_bytes"),
                rs.getString("uploaded_by"),
                rs.getString("uploaded_at")
        );
    }
}
