package id.kopds.kopkokobow.reporting.application;

import id.kopds.kopkokobow.accounting.application.AccountingService;
import id.kopds.kopkokobow.shared.domain.Money;
import id.kopds.kopkokobow.shared.domain.PageResult;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

@Service
public class DashboardSummaryQueryService {

    private final JdbcClient jdbc;
    private final AccountingService accountingService;

    public DashboardSummaryQueryService(JdbcClient jdbc, AccountingService accountingService) {
        this.jdbc = jdbc;
        this.accountingService = accountingService;
    }

    public DashboardKpi getKpi(int fiscalYear) {
        long activeMembers = count("SELECT COUNT(*) FROM members WHERE status = 'AKTIF'");
        long activeLoans = count("SELECT COUNT(*) FROM loans WHERE status = 'BERJALAN'");
        long totalSimpanan = sum("""
                SELECT COALESCE(SUM(simpanan_pokok + simpanan_wajib + swk + simpanan_sukarela + crpjak_dauk), 0)
                FROM member_savings
                """);
        long totalPiutangSubledger = sum("SELECT COALESCE(SUM(sisa_pokok), 0) FROM loans WHERE status = 'BERJALAN'");
        long activeKomparadorTranches = count("SELECT COUNT(*) FROM komparador_tranches WHERE status = 'AKTIF'");

        Map<String, Money> balances = accountingService.getAccountBalances(fiscalYear);
        Money kasTunai = balances.getOrDefault("1101", Money.ZERO);
        Money bankBri = balances.getOrDefault("1102", Money.ZERO);
        AccountingService.NeracaSnapshot neraca = accountingService.getNeracaSnapshot(fiscalYear);

        return new DashboardKpi(
                activeMembers,
                Money.of(totalSimpanan),
                activeLoans,
                Money.of(totalPiutangSubledger),
                kasTunai.plus(bankBri),
                kasTunai,
                bankBri,
                activeKomparadorTranches,
                neraca.selisih(),
                neraca.isBalanced()
        );
    }

    public enum MemberSearchBy {
        NAMA("Nama"),
        NO_URUT("No. Urut"),
        NO_ANGGOTA("No. Anggota");

        private final String label;

        MemberSearchBy(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    public PageResult<MemberRow> searchMembersPage(String query, MemberSearchBy searchBy, int page, int pageSize) {
        int safePageSize = Math.max(1, pageSize);
        int safePage = Math.max(1, page);
        int offset = (safePage - 1) * safePageSize;

        String q = query == null ? "" : query.trim();
        if (q.isEmpty()) {
            long total = count("SELECT COUNT(*) FROM members");
            List<MemberRow> items = jdbc.sql("""
                    SELECT m.no_anggota, m.no_urut, m.nama, m.status,
                           COALESCE(s.simpanan_pokok, 0) AS pokok,
                           COALESCE(s.simpanan_wajib, 0) AS wajib,
                           COALESCE(s.swk, 0) AS swk,
                           COALESCE(s.simpanan_sukarela, 0) AS sukarela,
                           COALESCE(s.crpjak_dauk, 0) AS crpjak,
                           COALESCE((SELECT SUM(l.sisa_pokok) FROM loans l WHERE l.member_id = m.id AND l.status = 'BERJALAN'), 0) AS sisa_utang
                    FROM members m
                    LEFT JOIN member_savings s ON s.member_id = m.id
                    ORDER BY m.no_urut ASC, m.no_anggota ASC
                    LIMIT :limit OFFSET :offset
                    """)
                    .param("limit", safePageSize)
                    .param("offset", offset)
                    .query(this::mapMemberRow)
                    .list();
            return new PageResult<>(items, safePage, safePageSize, total);
        }

        MemberSearchBy mode = searchBy == null ? MemberSearchBy.NAMA : searchBy;
        if (mode == MemberSearchBy.NO_URUT || mode == MemberSearchBy.NO_ANGGOTA) {
            String cleaned = q.startsWith("#") ? q.substring(1).trim() : q;
            if (!cleaned.matches("\\d+")) {
                return new PageResult<>(List.of(), 1, safePageSize, 0L);
            }
            int exactNo = Integer.parseInt(cleaned);
            String column = mode == MemberSearchBy.NO_URUT ? "m.no_urut" : "m.no_anggota";
            Long total = jdbc.sql("SELECT COUNT(*) FROM members m WHERE " + column + " = :exactNo")
                    .param("exactNo", exactNo)
                    .query(Long.class)
                    .single();
            long safeTotal = total == null ? 0L : total;
            List<MemberRow> items = jdbc.sql("""
                    SELECT m.no_anggota, m.no_urut, m.nama, m.status,
                           COALESCE(s.simpanan_pokok, 0) AS pokok,
                           COALESCE(s.simpanan_wajib, 0) AS wajib,
                           COALESCE(s.swk, 0) AS swk,
                           COALESCE(s.simpanan_sukarela, 0) AS sukarela,
                           COALESCE(s.crpjak_dauk, 0) AS crpjak,
                           COALESCE((SELECT SUM(l.sisa_pokok) FROM loans l WHERE l.member_id = m.id AND l.status = 'BERJALAN'), 0) AS sisa_utang
                    FROM members m
                    LEFT JOIN member_savings s ON s.member_id = m.id
                    WHERE %s = :exactNo
                    ORDER BY m.no_urut ASC, m.no_anggota ASC
                    LIMIT :limit OFFSET :offset
                    """.formatted(column))
                    .param("exactNo", exactNo)
                    .param("limit", safePageSize)
                    .param("offset", offset)
                    .query(this::mapMemberRow)
                    .list();
            return new PageResult<>(items, safePage, safePageSize, safeTotal);
        }

        String pattern = "%" + q + "%";
        Long total = jdbc.sql("SELECT COUNT(*) FROM members m WHERE LOWER(m.nama) LIKE LOWER(:pattern)")
                .param("pattern", pattern)
                .query(Long.class)
                .single();
        long safeTotal = total == null ? 0L : total;
        List<MemberRow> items = jdbc.sql("""
                SELECT m.no_anggota, m.no_urut, m.nama, m.status,
                       COALESCE(s.simpanan_pokok, 0) AS pokok,
                       COALESCE(s.simpanan_wajib, 0) AS wajib,
                       COALESCE(s.swk, 0) AS swk,
                       COALESCE(s.simpanan_sukarela, 0) AS sukarela,
                       COALESCE(s.crpjak_dauk, 0) AS crpjak,
                       COALESCE((SELECT SUM(l.sisa_pokok) FROM loans l WHERE l.member_id = m.id AND l.status = 'BERJALAN'), 0) AS sisa_utang
                FROM members m
                LEFT JOIN member_savings s ON s.member_id = m.id
                WHERE LOWER(m.nama) LIKE LOWER(:pattern)
                ORDER BY m.no_urut ASC, m.no_anggota ASC
                LIMIT :limit OFFSET :offset
                """)
                .param("pattern", pattern)
                .param("limit", safePageSize)
                .param("offset", offset)
                .query(this::mapMemberRow)
                .list();
        return new PageResult<>(items, safePage, safePageSize, safeTotal);
    }

    public List<MemberRow> searchMembers(String query, MemberSearchBy searchBy, int limit) {
        return searchMembersPage(query, searchBy, 1, limit).items();
    }

    public List<MemberRow> searchMembers(String query, int limit) {
        String q = query == null ? "" : query.trim();
        String cleaned = q.startsWith("#") ? q.substring(1).trim() : q;
        MemberSearchBy mode = cleaned.matches("\\d+") ? MemberSearchBy.NO_ANGGOTA : MemberSearchBy.NAMA;
        return searchMembers(query, mode, limit);
    }

    private MemberRow mapMemberRow(java.sql.ResultSet rs, int rowNum) throws java.sql.SQLException {
        long pokok = rs.getLong("pokok");
        long wajib = rs.getLong("wajib");
        long swk = rs.getLong("swk");
        long sukarela = rs.getLong("sukarela");
        long crpjak = rs.getLong("crpjak");
        return new MemberRow(
                rs.getInt("no_anggota"),
                rs.getInt("no_urut"),
                rs.getString("nama"),
                rs.getString("status"),
                Money.of(pokok + wajib + swk + sukarela + crpjak),
                Money.of(rs.getLong("sisa_utang"))
        );
    }

    private long count(String sql) {
        Long c = jdbc.sql(sql).query(Long.class).single();
        return c == null ? 0L : c;
    }

    private long sum(String sql) {
        Long s = jdbc.sql(sql).query(Long.class).single();
        return s == null ? 0L : s;
    }

    public record DashboardKpi(
            long activeMembers,
            Money totalSimpanan,
            long activeLoans,
            Money totalPiutang,
            Money totalKasBank,
            Money kasTunai,
            Money bankBri,
            long activeKomparadorTranches,
            Money neracaSelisih,
            boolean neracaBalanced
    ) {}

    public record MemberRow(
            int noAnggota,
            int noUrut,
            String nama,
            String status,
            Money totalSimpanan,
            Money sisaUtang
    ) {}
}
