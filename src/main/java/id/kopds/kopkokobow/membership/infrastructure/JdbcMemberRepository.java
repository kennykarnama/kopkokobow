package id.kopds.kopkokobow.membership.infrastructure;

import id.kopds.kopkokobow.membership.domain.Member;
import id.kopds.kopkokobow.membership.domain.MemberJournalItem;
import id.kopds.kopkokobow.membership.domain.MemberRepository;
import id.kopds.kopkokobow.membership.domain.MemberStatus;
import id.kopds.kopkokobow.membership.domain.SavingsSnapshot;
import id.kopds.kopkokobow.reporting.application.DashboardSummaryQueryService.MemberSearchBy;
import id.kopds.kopkokobow.shared.domain.MemberNumber;
import id.kopds.kopkokobow.shared.domain.Money;
import id.kopds.kopkokobow.shared.domain.PageResult;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Repository
public class JdbcMemberRepository implements MemberRepository {

    private static final String BASE_SELECT = """
            SELECT m.id, m.no_anggota, m.no_urut, m.nama, m.no_hp, m.tempat_tinggal, m.status, m.tgl_gabung, m.tgl_keluar, m.catatan,
                   COALESCE(s.simpanan_pokok, 0) AS pokok,
                   COALESCE(s.simpanan_wajib, 0) AS wajib,
                   COALESCE(s.swk, 0) AS swk,
                   COALESCE(s.simpanan_sukarela, 0) AS sukarela,
                   COALESCE(s.crpjak_dauk, 0) AS crpjak,
                   COALESCE((SELECT SUM(l.sisa_pokok) FROM loans l WHERE l.member_id = m.id AND l.status = 'BERJALAN'), 0) AS active_loan_sum,
                   COALESCE((SELECT COUNT(*) FROM loans l WHERE l.member_id = m.id AND l.status = 'BERJALAN'), 0) AS active_loan_cnt
            FROM members m
            LEFT JOIN member_savings s ON s.member_id = m.id
            """;

    private final JdbcClient jdbc;

    public JdbcMemberRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<Member> findById(Long id) {
        return jdbc.sql(BASE_SELECT + " WHERE m.id = :id")
                .param("id", id)
                .query(this::mapMember)
                .optional();
    }

    @Override
    public Optional<Member> findByNoAnggota(int noAnggota) {
        return jdbc.sql(BASE_SELECT + " WHERE m.no_anggota = :noAnggota")
                .param("noAnggota", noAnggota)
                .query(this::mapMember)
                .optional();
    }

    @Override
    public PageResult<Member> searchPage(String query, MemberSearchBy searchBy, MemberStatus statusFilter, int page, int pageSize) {
        int safeSize = Math.max(1, pageSize);
        int safePage = Math.max(1, page);
        int offset = (safePage - 1) * safeSize;

        StringBuilder where = new StringBuilder(" WHERE 1=1");
        String q = query == null ? "" : query.trim();
        Integer exactNo = null;
        String namePattern = null;

        if (statusFilter != null) {
            where.append(" AND m.status = :status");
        }
        if (!q.isEmpty()) {
            MemberSearchBy mode = searchBy == null ? MemberSearchBy.NAMA : searchBy;
            if (mode == MemberSearchBy.NO_URUT || mode == MemberSearchBy.NO_ANGGOTA) {
                String cleaned = q.startsWith("#") ? q.substring(1).trim() : q;
                if (!cleaned.matches("\\d+")) {
                    return new PageResult<>(List.of(), 1, safeSize, 0L);
                }
                exactNo = Integer.parseInt(cleaned);
                where.append(mode == MemberSearchBy.NO_URUT ? " AND m.no_urut = :exactNo" : " AND m.no_anggota = :exactNo");
            } else {
                namePattern = "%" + q + "%";
                where.append(" AND LOWER(m.nama) LIKE LOWER(:pattern)");
            }
        }

        var countSpec = jdbc.sql("SELECT COUNT(*) FROM members m" + where);
        if (statusFilter != null) countSpec = countSpec.param("status", statusFilter.name());
        if (exactNo != null) countSpec = countSpec.param("exactNo", exactNo);
        if (namePattern != null) countSpec = countSpec.param("pattern", namePattern);
        Long totalObj = countSpec.query(Long.class).single();
        long total = totalObj == null ? 0L : totalObj;

        var listSpec = jdbc.sql(BASE_SELECT + where + " ORDER BY m.no_urut ASC, m.no_anggota ASC LIMIT :limit OFFSET :offset");
        if (statusFilter != null) listSpec = listSpec.param("status", statusFilter.name());
        if (exactNo != null) listSpec = listSpec.param("exactNo", exactNo);
        if (namePattern != null) listSpec = listSpec.param("pattern", namePattern);
        List<Member> items = listSpec.param("limit", safeSize).param("offset", offset).query(this::mapMember).list();

        return new PageResult<>(items, safePage, safeSize, total);
    }

    @Override
    public int nextNoAnggota() {
        Integer max = jdbc.sql("SELECT COALESCE(MAX(no_anggota), 0) FROM members").query(Integer.class).single();
        return (max == null ? 0 : max) + 1;
    }

    @Override
    public int nextNoUrut() {
        Integer max = jdbc.sql("SELECT COALESCE(MAX(no_urut), 0) FROM members").query(Integer.class).single();
        return (max == null ? 0 : max) + 1;
    }

    @Override
    public Long insertMemberWithSavings(int noAnggota, int noUrut, String nama, String noHp, String tempatTinggal, LocalDate tglGabung, String catatan, SavingsSnapshot s) {
        KeyHolder kh = new GeneratedKeyHolder();
        jdbc.sql("""
                INSERT INTO members (no_anggota, no_urut, nama, no_hp, tempat_tinggal, status, tgl_gabung, catatan)
                VALUES (:noAnggota, :noUrut, :nama, :noHp, :tempatTinggal, 'AKTIF', :tglGabung, :catatan)
                """)
                .param("noAnggota", noAnggota)
                .param("noUrut", noUrut)
                .param("nama", nama)
                .param("noHp", noHp)
                .param("tempatTinggal", tempatTinggal)
                .param("tglGabung", tglGabung == null ? null : tglGabung.toString())
                .param("catatan", catatan)
                .update(kh, "id");

        Long memberId = kh.getKey().longValue();

        jdbc.sql("""
                INSERT INTO member_savings (member_id, simpanan_pokok, simpanan_wajib, swk, simpanan_sukarela, crpjak_dauk, updated_at)
                VALUES (:mid, :pokok, :wajib, :swk, :sukarela, :crpjak, :now)
                """)
                .param("mid", memberId)
                .param("pokok", s.simpananPokok().rupiah())
                .param("wajib", s.simpananWajib().rupiah())
                .param("swk", s.swk().rupiah())
                .param("sukarela", s.simpananSukarela().rupiah())
                .param("crpjak", s.crpjakDauk().rupiah())
                .param("now", Instant.now().toString())
                .update();

        return memberId;
    }

    @Override
    public void updateProfile(Long memberId, String nama, String noHp, String tempatTinggal, LocalDate tglGabung, String catatan) {
        jdbc.sql("""
                UPDATE members
                SET nama = :nama, no_hp = :noHp, tempat_tinggal = :tempatTinggal, tgl_gabung = :tglGabung, catatan = :catatan
                WHERE id = :id
                """)
                .param("nama", nama)
                .param("noHp", noHp)
                .param("tempatTinggal", tempatTinggal)
                .param("tglGabung", tglGabung == null ? null : tglGabung.toString())
                .param("catatan", catatan)
                .param("id", memberId)
                .update();
    }

    @Override
    public void updateSavings(Long memberId, SavingsSnapshot s) {
        jdbc.sql("""
                UPDATE member_savings
                SET simpanan_pokok = :pokok,
                    simpanan_wajib = :wajib,
                    swk = :swk,
                    simpanan_sukarela = :sukarela,
                    crpjak_dauk = :crpjak,
                    updated_at = :now
                WHERE member_id = :mid
                """)
                .param("pokok", s.simpananPokok().rupiah())
                .param("wajib", s.simpananWajib().rupiah())
                .param("swk", s.swk().rupiah())
                .param("sukarela", s.simpananSukarela().rupiah())
                .param("crpjak", s.crpjakDauk().rupiah())
                .param("now", Instant.now().toString())
                .param("mid", memberId)
                .update();
    }

    @Override
    public void updateStatusAndExitDate(Long memberId, MemberStatus status, LocalDate exitDate, String catatan) {
        jdbc.sql("""
                UPDATE members
                SET status = :status, tgl_keluar = :exitDate, catatan = :catatan
                WHERE id = :id
                """)
                .param("status", status.name())
                .param("exitDate", exitDate == null ? null : exitDate.toString())
                .param("catatan", catatan)
                .param("id", memberId)
                .update();
    }

    @Override
    public void insertInitialDues(Long memberId, int fiscalYear, int periodMonth, Money wajib, Money dauk, LocalDate paidDate, Long journalId) {
        jdbc.sql("""
                INSERT INTO dues_payments (member_id, fiscal_year, period_month, wajib_amount, dauk_amount, paid_date, journal_id, status)
                VALUES (:mid, :fy, :pm, :wajib, :dauk, :paidDate, :jid, 'POSTED')
                """)
                .param("mid", memberId)
                .param("fy", fiscalYear)
                .param("pm", periodMonth)
                .param("wajib", wajib.rupiah())
                .param("dauk", dauk.rupiah())
                .param("paidDate", paidDate == null ? null : paidDate.toString())
                .param("jid", journalId)
                .update();
    }

    @Override
    public void settleAllActiveLoans(Long memberId, Long journalId, LocalDate settleDate) {
        record ActiveLoan(Long id, long sisaPokok) {}
        List<ActiveLoan> activeLoans = jdbc.sql("""
                SELECT id, sisa_pokok FROM loans WHERE member_id = :mid AND status = 'BERJALAN'
                """)
                .param("mid", memberId)
                .query((rs, rowNum) -> new ActiveLoan(rs.getLong("id"), rs.getLong("sisa_pokok")))
                .list();

        for (ActiveLoan loan : activeLoans) {
            jdbc.sql("""
                    INSERT INTO loan_payments (loan_id, journal_id, tgl_bayar, fiscal_year, period_month,
                                               bayar_pokok, bayar_bunga, atb_tercatat, sisa_setelah, is_pelunasan, status)
                    VALUES (:lid, :jid, :tgl, :fy, :pm, :pokok, 0, 0, 0, 1, 'POSTED')
                    """)
                    .param("lid", loan.id())
                    .param("jid", journalId)
                    .param("tgl", settleDate.toString())
                    .param("fy", settleDate.getYear())
                    .param("pm", settleDate.getMonthValue())
                    .param("pokok", loan.sisaPokok())
                    .update();

            jdbc.sql("UPDATE loans SET sisa_pokok = 0, status = 'LUNAS' WHERE id = :lid")
                    .param("lid", loan.id())
                    .update();
        }
    }

    @Override
    public List<MemberJournalItem> findMemberHistory(Long memberId, int limit) {
        return jdbc.sql("""
                SELECT j.id AS journal_id, j.voucher_no, j.entry_date, j.journal_type,
                       jl.account_code, a.name AS account_name, jl.debit, jl.credit, jl.memo, j.status
                FROM journal_lines jl
                JOIN journals j ON j.id = jl.journal_id
                JOIN accounts a ON a.code = jl.account_code
                WHERE jl.member_id = :mid
                ORDER BY j.entry_date DESC, j.id DESC, jl.id ASC
                LIMIT :limit
                """)
                .param("mid", memberId)
                .param("limit", limit)
                .query((rs, rowNum) -> new MemberJournalItem(
                        rs.getLong("journal_id"),
                        rs.getString("voucher_no"),
                        LocalDate.parse(rs.getString("entry_date")),
                        rs.getString("journal_type"),
                        rs.getString("account_code"),
                        rs.getString("account_name"),
                        Money.of(rs.getLong("debit")),
                        Money.of(rs.getLong("credit")),
                        rs.getString("memo"),
                        rs.getString("status")
                ))
                .list();
    }

    private Member mapMember(ResultSet rs, int rowNum) throws SQLException {
        String tglGabungStr = rs.getString("tgl_gabung");
        String tglKeluarStr = rs.getString("tgl_keluar");
        int noUrutVal = rs.getInt("no_urut");
        Integer noUrut = rs.wasNull() ? null : noUrutVal;
        return new Member(
                rs.getLong("id"),
                new MemberNumber(rs.getInt("no_anggota")),
                noUrut,
                rs.getString("nama"),
                rs.getString("no_hp"),
                rs.getString("tempat_tinggal"),
                MemberStatus.valueOf(rs.getString("status")),
                tglGabungStr == null || tglGabungStr.isBlank() ? null : LocalDate.parse(tglGabungStr),
                tglKeluarStr == null || tglKeluarStr.isBlank() ? null : LocalDate.parse(tglKeluarStr),
                rs.getString("catatan"),
                new SavingsSnapshot(
                        Money.of(rs.getLong("pokok")),
                        Money.of(rs.getLong("wajib")),
                        Money.of(rs.getLong("swk")),
                        Money.of(rs.getLong("sukarela")),
                        Money.of(rs.getLong("crpjak"))
                ),
                Money.of(rs.getLong("active_loan_sum")),
                rs.getInt("active_loan_cnt")
        );
    }
}
