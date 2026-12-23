package id.kopds.kopkokobow.treasury.infrastructure;

import id.kopds.kopkokobow.accounting.domain.AccountCode;
import id.kopds.kopkokobow.shared.domain.Money;
import id.kopds.kopkokobow.shared.domain.PageResult;
import id.kopds.kopkokobow.treasury.domain.BankTransferItem;
import id.kopds.kopkokobow.treasury.domain.ExpenseRequest;
import id.kopds.kopkokobow.treasury.domain.ExpenseRequestStatus;
import id.kopds.kopkokobow.treasury.domain.TransferDirection;
import id.kopds.kopkokobow.treasury.domain.TreasuryRepository;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Repository
public class JdbcTreasuryRepository implements TreasuryRepository {

    private static final String BASE_SELECT = """
            SELECT er.id, er.request_no, er.tgl_transaksi, er.account_code, a.name AS account_name,
                   er.source_account_code, er.nominal, er.uraian, er.status,
                   er.requested_by, er.approved_by, er.journal_id,
                   j.voucher_no, j.status AS journal_status
            FROM expense_requests er
            JOIN accounts a ON a.code = er.account_code
            LEFT JOIN journals j ON j.id = er.journal_id
            """;

    private final JdbcClient jdbc;

    public JdbcTreasuryRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<ExpenseRequest> findById(Long id) {
        return jdbc.sql(BASE_SELECT + " WHERE er.id = :id")
                .param("id", id)
                .query(this::mapRequest)
                .optional();
    }

    @Override
    public PageResult<ExpenseRequest> searchPage(ExpenseRequestStatus statusFilter, int page, int pageSize) {
        int safeSize = Math.max(1, pageSize);
        int safePage = Math.max(1, page);
        int offset = (safePage - 1) * safeSize;

        String where = statusFilter != null ? " WHERE er.status = :status" : "";

        var countSpec = jdbc.sql("SELECT COUNT(*) FROM expense_requests er" + where);
        if (statusFilter != null) countSpec = countSpec.param("status", statusFilter.name());
        Long totalObj = countSpec.query(Long.class).single();
        long total = totalObj == null ? 0L : totalObj;

        var listSpec = jdbc.sql(BASE_SELECT + where + " ORDER BY er.tgl_transaksi DESC, er.id DESC LIMIT :limit OFFSET :offset");
        if (statusFilter != null) listSpec = listSpec.param("status", statusFilter.name());
        List<ExpenseRequest> items = listSpec
                .param("limit", safeSize)
                .param("offset", offset)
                .query(this::mapRequest)
                .list();

        return new PageResult<>(items, safePage, safeSize, total);
    }

    @Override
    public long countPending() {
        Long cnt = jdbc.sql("SELECT COUNT(*) FROM expense_requests WHERE status = 'MENUNGGU_ACC'")
                .query(Long.class).single();
        return cnt == null ? 0L : cnt;
    }

    @Override
    public PageResult<BankTransferItem> findBankTransfersPage(int fiscalYear, int page, int pageSize) {
        int safeSize = Math.max(1, pageSize);
        int safePage = Math.max(1, page);
        int offset = (safePage - 1) * safeSize;

        Long totalObj = jdbc.sql("""
                SELECT COUNT(*) FROM journals
                WHERE journal_type = 'BANK_TRANSFER' AND fiscal_year = :fy
                """)
                .param("fy", fiscalYear)
                .query(Long.class).single();
        long total = totalObj == null ? 0L : totalObj;

        List<Map<String, Object>> headers = jdbc.sql("""
                SELECT id, voucher_no, entry_date, description, status, created_by
                FROM journals
                WHERE journal_type = 'BANK_TRANSFER' AND fiscal_year = :fy
                ORDER BY entry_date DESC, id DESC
                LIMIT :limit OFFSET :offset
                """)
                .param("fy", fiscalYear)
                .param("limit", safeSize)
                .param("offset", offset)
                .query().listOfRows();

        List<BankTransferItem> items = new ArrayList<>(headers.size());
        for (Map<String, Object> h : headers) {
            Long jid = ((Number) h.get("id")).longValue();
            List<Map<String, Object>> lines = jdbc.sql("""
                    SELECT account_code, debit, credit FROM journal_lines WHERE journal_id = :jid
                    """)
                    .param("jid", jid)
                    .query().listOfRows();

            TransferDirection dir = TransferDirection.SETOR_KE_BANK;
            long nominal = 0L;
            for (Map<String, Object> line : lines) {
                String code = String.valueOf(line.get("account_code"));
                long dr = ((Number) line.get("debit")).longValue();
                if (dr > 0) {
                    nominal = dr;
                    dir = AccountCode.BANK_BRI.code().equals(code)
                            ? TransferDirection.SETOR_KE_BANK
                            : TransferDirection.TARIK_DARI_BANK;
                }
            }

            items.add(new BankTransferItem(
                    jid,
                    String.valueOf(h.get("voucher_no")),
                    LocalDate.parse(String.valueOf(h.get("entry_date"))),
                    dir,
                    Money.of(nominal),
                    String.valueOf(h.get("description")),
                    String.valueOf(h.get("status")),
                    String.valueOf(h.get("created_by"))
            ));
        }
        return new PageResult<>(items, safePage, safeSize, total);
    }

    @Override
    public String nextRequestNo(int fiscalYear) {
        String prefix = "REQ-" + fiscalYear + "-";
        List<String> existing = jdbc.sql("SELECT request_no FROM expense_requests WHERE request_no LIKE :prefix")
                .param("prefix", prefix + "%")
                .query(String.class)
                .list();
        int max = 0;
        for (String r : existing) {
            String suffix = r.substring(prefix.length());
            if (suffix.matches("\\d+")) {
                max = Math.max(max, Integer.parseInt(suffix));
            }
        }
        return String.format("%s%03d", prefix, max + 1);
    }

    @Override
    public Long insertRequest(
            String requestNo, LocalDate tglTransaksi, String accountCode, String sourceAccountCode,
            Money nominal, String uraian, ExpenseRequestStatus status,
            String requestedBy, String approvedBy, Long journalId
    ) {
        KeyHolder kh = new GeneratedKeyHolder();
        jdbc.sql("""
                INSERT INTO expense_requests (
                    request_no, tgl_transaksi, account_code, source_account_code,
                    nominal, uraian, status, requested_by, approved_by, journal_id
                ) VALUES (
                    :reqNo, :tgl, :acc, :srcAcc,
                    :nominal, :uraian, :status, :reqBy, :appBy, :jid
                )
                """)
                .param("reqNo", requestNo)
                .param("tgl", tglTransaksi.toString())
                .param("acc", accountCode)
                .param("srcAcc", sourceAccountCode)
                .param("nominal", nominal.rupiah())
                .param("uraian", uraian)
                .param("status", status.name())
                .param("reqBy", requestedBy)
                .param("appBy", approvedBy)
                .param("jid", journalId)
                .update(kh, "id");
        return kh.getKey().longValue();
    }

    @Override
    public void markApproved(Long id, String approvedBy, Long journalId) {
        jdbc.sql("""
                UPDATE expense_requests
                SET status = 'DISETUJUI', approved_by = :appBy, journal_id = :jid
                WHERE id = :id
                """)
                .param("appBy", approvedBy)
                .param("jid", journalId)
                .param("id", id)
                .update();
    }

    @Override
    public void markRejected(Long id, String approvedBy, String reason) {
        jdbc.sql("""
                UPDATE expense_requests
                SET status = 'DITOLAK',
                    approved_by = :appBy,
                    uraian = uraian || ' [Ditolak: ' || :reason || ']'
                WHERE id = :id
                """)
                .param("appBy", approvedBy)
                .param("reason", reason)
                .param("id", id)
                .update();
    }

    private ExpenseRequest mapRequest(ResultSet rs, int rowNum) throws SQLException {
        long jVal = rs.getLong("journal_id");
        Long jid = rs.wasNull() ? null : jVal;
        return new ExpenseRequest(
                rs.getLong("id"),
                rs.getString("request_no"),
                LocalDate.parse(rs.getString("tgl_transaksi")),
                rs.getString("account_code"),
                rs.getString("account_name"),
                rs.getString("source_account_code"),
                Money.of(rs.getLong("nominal")),
                rs.getString("uraian"),
                ExpenseRequestStatus.valueOf(rs.getString("status")),
                rs.getString("requested_by"),
                rs.getString("approved_by"),
                jid,
                rs.getString("voucher_no"),
                rs.getString("journal_status")
        );
    }
}
