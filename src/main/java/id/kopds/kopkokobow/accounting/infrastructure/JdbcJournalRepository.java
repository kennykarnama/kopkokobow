package id.kopds.kopkokobow.accounting.infrastructure;

import id.kopds.kopkokobow.accounting.domain.JournalEntry;
import id.kopds.kopkokobow.accounting.domain.JournalLine;
import id.kopds.kopkokobow.accounting.domain.JournalRepository;
import id.kopds.kopkokobow.accounting.domain.JournalStatus;
import id.kopds.kopkokobow.shared.domain.Money;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Repository
public class JdbcJournalRepository implements JournalRepository {

    private final JdbcClient jdbc;

    public JdbcJournalRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public JournalEntry save(JournalEntry entry) {
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbc.sql("""
                INSERT INTO journals (
                    voucher_no, entry_date, fiscal_year, journal_type, description,
                    reference_type, reference_id, status, reversed_by_journal_id,
                    reversal_reason, created_by, created_at
                ) VALUES (
                    :voucherNo, :entryDate, :fiscalYear, :journalType, :description,
                    :referenceType, :referenceId, :status, :reversedBy,
                    :reversalReason, :createdBy, :createdAt
                )
                """)
                .param("voucherNo", entry.voucherNo())
                .param("entryDate", entry.entryDate().toString())
                .param("fiscalYear", entry.fiscalYear())
                .param("journalType", entry.journalType())
                .param("description", entry.description())
                .param("referenceType", entry.referenceType())
                .param("referenceId", entry.referenceId())
                .param("status", entry.status().name())
                .param("reversedBy", entry.reversedByJournalId())
                .param("reversalReason", entry.reversalReason())
                .param("createdBy", entry.createdBy())
                .param("createdAt", entry.createdAt().toString())
                .update(keyHolder, "id");

        Long journalId = keyHolder.getKey().longValue();

        for (JournalLine line : entry.lines()) {
            jdbc.sql("""
                    INSERT INTO journal_lines (journal_id, account_code, debit, credit, member_id, memo)
                    VALUES (:journalId, :accountCode, :debit, :credit, :memberId, :memo)
                    """)
                    .param("journalId", journalId)
                    .param("accountCode", line.accountCode())
                    .param("debit", line.debit().rupiah())
                    .param("credit", line.credit().rupiah())
                    .param("memberId", line.memberId())
                    .param("memo", line.memo())
                    .update();
        }

        return findById(journalId).orElseThrow();
    }

    @Override
    public Optional<JournalEntry> findById(Long id) {
        List<JournalHeader> headers = jdbc.sql("""
                SELECT * FROM journals WHERE id = :id
                """)
                .param("id", id)
                .query(this::mapHeader)
                .list();

        if (headers.isEmpty()) return Optional.empty();
        JournalHeader h = headers.getFirst();
        return Optional.of(toEntry(h, loadLines(h.id())));
    }

    @Override
    public Optional<JournalEntry> findByVoucherNo(String voucherNo) {
        List<JournalHeader> headers = jdbc.sql("""
                SELECT * FROM journals WHERE voucher_no = :voucherNo
                """)
                .param("voucherNo", voucherNo)
                .query(this::mapHeader)
                .list();

        if (headers.isEmpty()) return Optional.empty();
        JournalHeader h = headers.getFirst();
        return Optional.of(toEntry(h, loadLines(h.id())));
    }

    @Override
    public void markReversed(Long journalId, Long reversedByJournalId, String reason) {
        jdbc.sql("""
                UPDATE journals
                SET status = 'REVERSED', reversed_by_journal_id = :revId, reversal_reason = :reason
                WHERE id = :id
                """)
                .param("revId", reversedByJournalId)
                .param("reason", reason)
                .param("id", journalId)
                .update();
    }

    @Override
    public List<JournalEntry> findByFiscalYear(int fiscalYear) {
        List<JournalHeader> headers = jdbc.sql("""
                SELECT * FROM journals WHERE fiscal_year = :fy ORDER BY entry_date DESC, id DESC
                """)
                .param("fy", fiscalYear)
                .query(this::mapHeader)
                .list();

        return headers.stream()
                .map(h -> toEntry(h, loadLines(h.id())))
                .toList();
    }

    @Override
    public Map<String, Money> sumNetBalancesByAccount(int fiscalYear) {
        Map<String, Money> result = new HashMap<>();
        jdbc.sql("""
                SELECT
                    a.code,
                    a.normal_side,
                    COALESCE(SUM(CASE WHEN j.id IS NOT NULL THEN jl.debit ELSE 0 END), 0) AS total_debit,
                    COALESCE(SUM(CASE WHEN j.id IS NOT NULL THEN jl.credit ELSE 0 END), 0) AS total_credit
                FROM accounts a
                LEFT JOIN journal_lines jl ON jl.account_code = a.code
                LEFT JOIN journals j ON j.id = jl.journal_id AND j.fiscal_year = :fy
                GROUP BY a.code, a.normal_side
                """)
                .param("fy", fiscalYear)
                .query((rs, rowNum) -> {
                    String code = rs.getString("code");
                    String normalSide = rs.getString("normal_side");
                    long dr = rs.getLong("total_debit");
                    long cr = rs.getLong("total_credit");
                    long net = "DEBIT".equals(normalSide) ? (dr - cr) : (cr - dr);
                    result.put(code, Money.of(net));
                    return null;
                })
                .list();
        return result;
    }

    @Override
    public long countNonOpeningJournals() {
        Long count = jdbc.sql("SELECT COUNT(*) FROM journals WHERE journal_type <> 'OPENING_BALANCE'")
                .query(Long.class)
                .single();
        return count == null ? 0L : count;
    }

    @Override
    public void deleteByJournalType(String journalType) {
        jdbc.sql("DELETE FROM journal_lines WHERE journal_id IN (SELECT id FROM journals WHERE journal_type = :jt)")
                .param("jt", journalType)
                .update();
        jdbc.sql("DELETE FROM journals WHERE journal_type = :jt")
                .param("jt", journalType)
                .update();
    }

    @Override
    public void deleteByJournalTypeAndFiscalYear(String journalType, int fiscalYear) {
        jdbc.sql("DELETE FROM journal_lines WHERE journal_id IN (SELECT id FROM journals WHERE journal_type = :jt AND fiscal_year = :fy)")
                .param("jt", journalType)
                .param("fy", fiscalYear)
                .update();
        jdbc.sql("DELETE FROM journals WHERE journal_type = :jt AND fiscal_year = :fy")
                .param("jt", journalType)
                .param("fy", fiscalYear)
                .update();
    }

    private List<JournalLine> loadLines(Long journalId) {
        return jdbc.sql("""
                SELECT id, account_code, debit, credit, member_id, memo
                FROM journal_lines
                WHERE journal_id = :journalId
                ORDER BY id ASC
                """)
                .param("journalId", journalId)
                .query((rs, rowNum) -> {
                    long memberVal = rs.getLong("member_id");
                    Long memberId = rs.wasNull() ? null : memberVal;
                    return new JournalLine(
                            rs.getLong("id"),
                            rs.getString("account_code"),
                            Money.of(rs.getLong("debit")),
                            Money.of(rs.getLong("credit")),
                            memberId,
                            rs.getString("memo")
                    );
                })
                .list();
    }

    private JournalHeader mapHeader(java.sql.ResultSet rs, int rowNum) throws java.sql.SQLException {
        long revVal = rs.getLong("reversed_by_journal_id");
        Long revId = rs.wasNull() ? null : revVal;
        return new JournalHeader(
                rs.getLong("id"),
                rs.getString("voucher_no"),
                LocalDate.parse(rs.getString("entry_date")),
                rs.getInt("fiscal_year"),
                rs.getString("journal_type"),
                rs.getString("description"),
                rs.getString("reference_type"),
                rs.getString("reference_id"),
                JournalStatus.valueOf(rs.getString("status")),
                revId,
                rs.getString("reversal_reason"),
                rs.getString("created_by"),
                Instant.parse(rs.getString("created_at"))
        );
    }

    private JournalEntry toEntry(JournalHeader h, List<JournalLine> lines) {
        return new JournalEntry(
                h.id(), h.voucherNo(), h.entryDate(), h.fiscalYear(), h.journalType(),
                h.description(), h.referenceType(), h.referenceId(), h.status(),
                h.reversedByJournalId(), h.reversalReason(), h.createdBy(), h.createdAt(), lines
        );
    }

    private record JournalHeader(
            Long id,
            String voucherNo,
            LocalDate entryDate,
            int fiscalYear,
            String journalType,
            String description,
            String referenceType,
            String referenceId,
            JournalStatus status,
            Long reversedByJournalId,
            String reversalReason,
            String createdBy,
            Instant createdAt
    ) {}
}
