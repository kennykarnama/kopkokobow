package id.kopds.kopkokobow.membership.infrastructure;

import id.kopds.kopkokobow.accounting.domain.AccountCode;
import id.kopds.kopkokobow.membership.domain.ActiveLoanItem;
import id.kopds.kopkokobow.membership.domain.DuesMonthStatus;
import id.kopds.kopkokobow.membership.domain.LoketReceiptSummary;
import id.kopds.kopkokobow.membership.domain.LoketRepository;
import id.kopds.kopkokobow.shared.domain.Money;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Repository
public class JdbcLoketRepository implements LoketRepository {

    private final JdbcClient jdbc;

    public JdbcLoketRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<DuesMonthStatus> findDuesMatrix(Long memberId, int fiscalYear) {
        Map<Integer, DuesMonthStatus> byMonth = new HashMap<>();
        jdbc.sql("""
                SELECT period_month, wajib_amount, dauk_amount, paid_date, journal_id
                FROM dues_payments
                WHERE member_id = :mid AND fiscal_year = :fy AND status = 'POSTED'
                """)
                .param("mid", memberId)
                .param("fy", fiscalYear)
                .query((rs, rowNum) -> {
                    int m = rs.getInt("period_month");
                    String pd = rs.getString("paid_date");
                    long jv = rs.getLong("journal_id");
                    Long jid = rs.wasNull() ? null : jv;
                    byMonth.put(m, new DuesMonthStatus(
                            m, true,
                            Money.of(rs.getLong("wajib_amount")),
                            Money.of(rs.getLong("dauk_amount")),
                            pd == null || pd.isBlank() ? null : LocalDate.parse(pd),
                            jid
                    ));
                    return null;
                })
                .list();

        List<DuesMonthStatus> matrix = new ArrayList<>(12);
        for (int m = 1; m <= 12; m++) {
            matrix.add(byMonth.getOrDefault(m, DuesMonthStatus.unpaid(m)));
        }
        return matrix;
    }

    @Override
    public List<ActiveLoanItem> findActiveLoans(Long memberId) {
        return jdbc.sql("""
                SELECT id, no_pk, loan_type, pokok_awal, tgl_realisasi, tenor_bulan,
                       suku_bunga_persen, atb_bulanan, sisa_pokok, status
                FROM loans
                WHERE member_id = :mid AND status = 'BERJALAN'
                ORDER BY id ASC
                """)
                .param("mid", memberId)
                .query(this::mapLoan)
                .list();
    }

    @Override
    public List<ActiveLoanItem> findLoansByJournalId(Long journalId) {
        if (journalId == null) {
            return List.of();
        }
        return jdbc.sql("""
                SELECT DISTINCT l.id, l.no_pk, l.loan_type, l.pokok_awal, l.tgl_realisasi, l.tenor_bulan,
                                l.suku_bunga_persen, l.atb_bulanan, l.sisa_pokok, l.status
                FROM loan_payments lp
                JOIN loans l ON l.id = lp.loan_id
                WHERE lp.journal_id = :jid AND lp.status = 'POSTED'
                ORDER BY l.id ASC
                """)
                .param("jid", journalId)
                .query(this::mapLoan)
                .list();
    }

    @Override
    public Optional<ActiveLoanItem> findLoanById(Long loanId) {
        return jdbc.sql("""
                SELECT id, no_pk, loan_type, pokok_awal, tgl_realisasi, tenor_bulan,
                       suku_bunga_persen, atb_bulanan, sisa_pokok, status
                FROM loans
                WHERE id = :id
                """)
                .param("id", loanId)
                .query(this::mapLoan)
                .optional();
    }

    @Override
    public void insertDuesPayment(Long memberId, int fiscalYear, int periodMonth, Money wajib, Money dauk, LocalDate payDate, Long journalId) {
        jdbc.sql("""
                INSERT INTO dues_payments (member_id, fiscal_year, period_month, wajib_amount, dauk_amount, paid_date, journal_id, status)
                VALUES (:mid, :fy, :pm, :wajib, :dauk, :paidDate, :jid, 'POSTED')
                """)
                .param("mid", memberId)
                .param("fy", fiscalYear)
                .param("pm", periodMonth)
                .param("wajib", wajib.rupiah())
                .param("dauk", dauk.rupiah())
                .param("paidDate", payDate.toString())
                .param("jid", journalId)
                .update();
    }

    @Override
    public void addSavingsDelta(Long memberId, Money deltaWajib, Money deltaDauk, Money deltaSukarela) {
        jdbc.sql("""
                UPDATE member_savings
                SET simpanan_wajib = simpanan_wajib + :dw,
                    crpjak_dauk = crpjak_dauk + :dd,
                    simpanan_sukarela = simpanan_sukarela + :ds,
                    updated_at = :now
                WHERE member_id = :mid
                """)
                .param("dw", deltaWajib.rupiah())
                .param("dd", deltaDauk.rupiah())
                .param("ds", deltaSukarela.rupiah())
                .param("now", Instant.now().toString())
                .param("mid", memberId)
                .update();
    }

    @Override
    public void recordLoanInstallment(
            Long loanId, Long journalId, LocalDate payDate,
            Money pokok, Money bunga, Money atbTercatat, Money sisaSetelah, boolean isPelunasan
    ) {
        jdbc.sql("""
                INSERT INTO loan_payments (loan_id, journal_id, tgl_bayar, fiscal_year, period_month,
                                           bayar_pokok, bayar_bunga, atb_tercatat, sisa_setelah, is_pelunasan, status)
                VALUES (:lid, :jid, :tgl, :fy, :pm, :pokok, :bunga, :atb, :sisa, :lunas, 'POSTED')
                """)
                .param("lid", loanId)
                .param("jid", journalId)
                .param("tgl", payDate.toString())
                .param("fy", payDate.getYear())
                .param("pm", payDate.getMonthValue())
                .param("pokok", pokok.rupiah())
                .param("bunga", bunga.rupiah())
                .param("atb", atbTercatat.rupiah())
                .param("sisa", sisaSetelah.rupiah())
                .param("lunas", isPelunasan ? 1 : 0)
                .update();

        jdbc.sql("UPDATE loans SET sisa_pokok = :sisa, status = :status WHERE id = :lid")
                .param("sisa", sisaSetelah.rupiah())
                .param("status", isPelunasan ? "LUNAS" : "BERJALAN")
                .param("lid", loanId)
                .update();
    }

    @Override
    public void reverseLoketSideEffects(Long journalId) {
        // 1. Reverse dues payments
        record DuesAgg(long wajib, long dauk) {}
        DuesAgg duesAgg = jdbc.sql("""
                SELECT COALESCE(SUM(wajib_amount), 0) AS w, COALESCE(SUM(dauk_amount), 0) AS d
                FROM dues_payments
                WHERE journal_id = :jid AND status = 'POSTED'
                """)
                .param("jid", journalId)
                .query((rs, rowNum) -> new DuesAgg(rs.getLong("w"), rs.getLong("d")))
                .single();

        jdbc.sql("UPDATE dues_payments SET status = 'REVERSED' WHERE journal_id = :jid AND status = 'POSTED'")
                .param("jid", journalId)
                .update();

        // 2. Find member_id & Sukarela credit from original journal lines
        record LineAgg(Long memberId, long sukarelaCredit) {}
        LineAgg lineAgg = jdbc.sql("""
                SELECT MAX(member_id) AS mid,
                       COALESCE(SUM(CASE WHEN account_code = :skr THEN credit ELSE 0 END), 0) AS skr
                FROM journal_lines
                WHERE journal_id = :jid
                """)
                .param("skr", AccountCode.SIMPANAN_SUKARELA.code())
                .param("jid", journalId)
                .query((rs, rowNum) -> {
                    long mVal = rs.getLong("mid");
                    Long mid = rs.wasNull() ? null : mVal;
                    return new LineAgg(mid, rs.getLong("skr"));
                })
                .single();

        if (lineAgg.memberId() != null) {
            addSavingsDelta(
                    lineAgg.memberId(),
                    Money.of(-duesAgg.wajib()),
                    Money.of(-duesAgg.dauk()),
                    Money.of(-lineAgg.sukarelaCredit())
            );
        }

        // 3. Reverse loan payments & restore principal
        record LoanPayRow(Long id, Long loanId, long bayarPokok) {}
        List<LoanPayRow> loanPays = jdbc.sql("""
                SELECT id, loan_id, bayar_pokok FROM loan_payments
                WHERE journal_id = :jid AND status = 'POSTED'
                """)
                .param("jid", journalId)
                .query((rs, rowNum) -> new LoanPayRow(rs.getLong("id"), rs.getLong("loan_id"), rs.getLong("bayar_pokok")))
                .list();

        for (LoanPayRow lp : loanPays) {
            jdbc.sql("UPDATE loan_payments SET status = 'REVERSED' WHERE id = :id")
                    .param("id", lp.id())
                    .update();
            jdbc.sql("UPDATE loans SET sisa_pokok = sisa_pokok + :pokok, status = 'BERJALAN' WHERE id = :lid")
                    .param("pokok", lp.bayarPokok())
                    .param("lid", lp.loanId())
                    .update();
        }
    }

    @Override
    public List<LoketReceiptSummary> findRecentReceipts(Long memberId, int fiscalYear, int limit) {
        record HeaderRow(Long id, String voucherNo, String entryDate, String status, int noAgt, String nama) {}
        List<HeaderRow> headers = jdbc.sql("""
                SELECT DISTINCT j.id, j.voucher_no, j.entry_date, j.status, m.no_anggota, m.nama
                FROM journals j
                JOIN journal_lines jl ON jl.journal_id = j.id
                JOIN members m ON m.id = jl.member_id
                WHERE j.journal_type IN ('LOKET_COLLECTION', 'LOAN_PAYMENT')
                  AND j.fiscal_year = :fy
                  AND jl.member_id = :mid
                ORDER BY j.entry_date DESC, j.id DESC
                LIMIT :limit
                """)
                .param("fy", fiscalYear)
                .param("mid", memberId)
                .param("limit", limit)
                .query((rs, rowNum) -> new HeaderRow(
                        rs.getLong("id"),
                        rs.getString("voucher_no"),
                        rs.getString("entry_date"),
                        rs.getString("status"),
                        rs.getInt("no_anggota"),
                        rs.getString("nama")
                ))
                .list();

        List<LoketReceiptSummary> results = new ArrayList<>();
        for (HeaderRow h : headers) {
            Map<String, Long> creditsByAcc = new HashMap<>();
            String cashAcc = AccountCode.KAS_TUNAI.code();
            long grandDebit = 0L;
            List<Map<String, Object>> lines = jdbc.sql("""
                    SELECT account_code, debit, credit FROM journal_lines WHERE journal_id = :jid
                    """)
                    .param("jid", h.id())
                    .query().listOfRows();
            for (Map<String, Object> line : lines) {
                String code = String.valueOf(line.get("account_code"));
                long dr = ((Number) line.get("debit")).longValue();
                long cr = ((Number) line.get("credit")).longValue();
                if (dr > 0 && (AccountCode.KAS_TUNAI.code().equals(code) || AccountCode.BANK_BRI.code().equals(code))) {
                    cashAcc = code;
                    grandDebit += dr;
                }
                if (cr > 0) {
                    creditsByAcc.merge(code, cr, Long::sum);
                }
            }

            List<Integer> months = jdbc.sql("""
                    SELECT period_month FROM dues_payments WHERE journal_id = :jid ORDER BY period_month ASC
                    """)
                    .param("jid", h.id())
                    .query(Integer.class)
                    .list();

            results.add(new LoketReceiptSummary(
                    h.id(),
                    h.voucherNo(),
                    LocalDate.parse(h.entryDate()),
                    h.noAgt(),
                    h.nama(),
                    cashAcc,
                    months,
                    Money.of(creditsByAcc.getOrDefault(AccountCode.SIMPANAN_WAJIB.code(), 0L)),
                    Money.of(creditsByAcc.getOrDefault(AccountCode.CADANGAN_CRPJAK_DAUK.code(), 0L)),
                    Money.of(creditsByAcc.getOrDefault(AccountCode.SIMPANAN_SUKARELA.code(), 0L)),
                    Money.of(creditsByAcc.getOrDefault(AccountCode.PIUTANG_SP.code(), 0L)),
                    Money.of(creditsByAcc.getOrDefault(AccountCode.PENDAPATAN_BUNGA_SP.code(), 0L)),
                    Money.of(grandDebit),
                    h.status()
            ));
        }
        return results;
    }

    private ActiveLoanItem mapLoan(ResultSet rs, int rowNum) throws SQLException {
        String tgl = rs.getString("tgl_realisasi");
        return new ActiveLoanItem(
                rs.getLong("id"),
                rs.getString("no_pk"),
                rs.getString("loan_type"),
                Money.of(rs.getLong("pokok_awal")),
                tgl == null || tgl.isBlank() ? null : LocalDate.parse(tgl),
                rs.getInt("tenor_bulan"),
                rs.getDouble("suku_bunga_persen"),
                Money.of(rs.getLong("atb_bulanan")),
                Money.of(rs.getLong("sisa_pokok")),
                rs.getString("status")
        );
    }
}
