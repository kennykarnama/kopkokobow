package id.kopds.kopkokobow.membership.infrastructure;

import id.kopds.kopkokobow.membership.domain.ActiveLoanItem;
import id.kopds.kopkokobow.membership.domain.Member;
import id.kopds.kopkokobow.membership.domain.MemberExitInvoiceData;
import id.kopds.kopkokobow.membership.domain.MemberExitInvoiceData.SettledLoanLine;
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
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Repository
public class JdbcMemberRepository implements MemberRepository {

    private static final String BASE_SELECT = """
            SELECT m.id, m.no_anggota, m.no_urut, m.nama, m.no_hp, m.tempat_tinggal, m.pekerjaan, m.jenis_kelamin,
                   m.status, m.tgl_gabung, m.tgl_keluar, m.catatan,
                   COALESCE(s.simpanan_pokok, 0) AS pokok,
                   COALESCE(s.simpanan_wajib, 0) AS wajib,
                   COALESCE(s.swk, 0) AS swk,
                   COALESCE(s.simpanan_sukarela, 0) AS sukarela,
                   COALESCE(s.crpjak_dauk, 0) AS crpjak,
                   COALESCE((SELECT SUM(l.sisa_pokok) FROM loans l WHERE l.member_id = m.id AND l.status = 'BERJALAN'), 0) AS active_loan_sum,
                   COALESCE((SELECT COUNT(*) FROM loans l WHERE l.member_id = m.id AND l.status = 'BERJALAN'), 0) AS active_loan_cnt,
                   pp.updated_at AS photo_updated_at
            FROM members m
            LEFT JOIN member_savings s ON s.member_id = m.id
            LEFT JOIN profile_photos pp ON pp.owner_type = 'MEMBER' AND pp.owner_id = m.id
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
    public Long insertMemberWithSavings(int noAnggota, int noUrut, String nama, String noHp, String tempatTinggal, String pekerjaan, String jenisKelamin, LocalDate tglGabung, String catatan, SavingsSnapshot s) {
        KeyHolder kh = new GeneratedKeyHolder();
        jdbc.sql("""
                INSERT INTO members (no_anggota, no_urut, nama, no_hp, tempat_tinggal, pekerjaan, jenis_kelamin, status, tgl_gabung, catatan)
                VALUES (:noAnggota, :noUrut, :nama, :noHp, :tempatTinggal, :pekerjaan, :jenisKelamin, 'AKTIF', :tglGabung, :catatan)
                """)
                .param("noAnggota", noAnggota)
                .param("noUrut", noUrut)
                .param("nama", nama)
                .param("noHp", noHp)
                .param("tempatTinggal", tempatTinggal)
                .param("pekerjaan", pekerjaan)
                .param("jenisKelamin", jenisKelamin)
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
    public void updateProfile(Long memberId, String nama, String noHp, String tempatTinggal, String pekerjaan, String jenisKelamin, LocalDate tglGabung, String catatan) {
        jdbc.sql("""
                UPDATE members
                SET nama = :nama, no_hp = :noHp, tempat_tinggal = :tempatTinggal,
                    pekerjaan = :pekerjaan, jenis_kelamin = :jenisKelamin,
                    tgl_gabung = :tglGabung, catatan = :catatan
                WHERE id = :id
                """)
                .param("nama", nama)
                .param("noHp", noHp)
                .param("tempatTinggal", tempatTinggal)
                .param("pekerjaan", pekerjaan)
                .param("jenisKelamin", jenisKelamin)
                .param("tglGabung", tglGabung == null ? null : tglGabung.toString())
                .param("catatan", catatan)
                .param("id", memberId)
                .update();
    }

    @Override
    public void updateLoanFormProfile(Long memberId, String noHp, String tempatTinggal, String pekerjaan, String jenisKelamin) {
        jdbc.sql("""
                UPDATE members
                SET no_hp = :noHp, tempat_tinggal = :tempatTinggal, pekerjaan = :pekerjaan, jenis_kelamin = :jenisKelamin
                WHERE id = :id
                """)
                .param("noHp", noHp)
                .param("tempatTinggal", tempatTinggal)
                .param("pekerjaan", pekerjaan)
                .param("jenisKelamin", jenisKelamin)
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
    public List<ActiveLoanItem> findActiveLoans(Long memberId) {
        return jdbc.sql("""
                SELECT id, no_pk, loan_type, pokok_awal, tgl_realisasi, tenor_bulan,
                       suku_bunga_persen, atb_bulanan, sisa_pokok, status
                FROM loans
                WHERE member_id = :mid AND status = 'BERJALAN'
                ORDER BY tgl_realisasi ASC, id ASC
                """)
                .param("mid", memberId)
                .query((rs, rowNum) -> {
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
                })
                .list();
    }

    @Override
    public List<SettledLoanLine> settleAllActiveLoans(Long memberId, Long journalId, LocalDate settleDate, Money totalBunga) {
        record ActiveLoan(Long id, String noPk, long pokokAwal, long sisaPokok) {}
        List<ActiveLoan> activeLoans = jdbc.sql("""
                SELECT id, no_pk, pokok_awal, sisa_pokok
                FROM loans
                WHERE member_id = :mid AND status = 'BERJALAN'
                ORDER BY tgl_realisasi ASC, id ASC
                """)
                .param("mid", memberId)
                .query((rs, rowNum) -> new ActiveLoan(
                        rs.getLong("id"),
                        rs.getString("no_pk"),
                        rs.getLong("pokok_awal"),
                        rs.getLong("sisa_pokok")
                ))
                .list();

        long bungaTotal = totalBunga == null ? 0L : Math.max(0L, totalBunga.rupiah());
        long sumSisa = activeLoans.stream().mapToLong(ActiveLoan::sisaPokok).sum();
        long remainingBunga = bungaTotal;
        List<SettledLoanLine> settled = new ArrayList<>();

        for (int i = 0; i < activeLoans.size(); i++) {
            ActiveLoan loan = activeLoans.get(i);
            long allocatedBunga;
            if (bungaTotal == 0L || activeLoans.isEmpty()) {
                allocatedBunga = 0L;
            } else if (i == activeLoans.size() - 1) {
                allocatedBunga = remainingBunga;
            } else if (sumSisa > 0L) {
                allocatedBunga = Math.round((double) bungaTotal * loan.sisaPokok() / sumSisa);
                allocatedBunga = Math.min(remainingBunga, allocatedBunga);
            } else {
                allocatedBunga = 0L;
            }
            remainingBunga -= allocatedBunga;

            jdbc.sql("""
                    INSERT INTO loan_payments (loan_id, journal_id, tgl_bayar, fiscal_year, period_month,
                                               bayar_pokok, bayar_bunga, atb_tercatat, sisa_setelah, is_pelunasan, status)
                    VALUES (:lid, :jid, :tgl, :fy, :pm, :pokok, :bunga, 0, 0, 1, 'POSTED')
                    """)
                    .param("lid", loan.id())
                    .param("jid", journalId)
                    .param("tgl", settleDate.toString())
                    .param("fy", settleDate.getYear())
                    .param("pm", settleDate.getMonthValue())
                    .param("pokok", loan.sisaPokok())
                    .param("bunga", allocatedBunga)
                    .update();

            jdbc.sql("UPDATE loans SET sisa_pokok = 0, status = 'LUNAS' WHERE id = :lid")
                    .param("lid", loan.id())
                    .update();

            settled.add(new SettledLoanLine(
                    loan.noPk(),
                    Money.of(loan.pokokAwal()),
                    Money.of(loan.sisaPokok()),
                    Money.of(allocatedBunga)
            ));
        }
        return settled;
    }

    @Override
    public Optional<MemberExitInvoiceData> findExitInvoiceData(Long memberId, String namaKetua, String namaBendahara) {
        Optional<Member> memberOpt = findById(memberId);
        if (memberOpt.isEmpty()) {
            return Optional.empty();
        }
        Member m = memberOpt.get();
        if (m.status() != MemberStatus.KELUAR) {
            return Optional.empty();
        }

        String refId = String.valueOf(memberId);
        record JournalHeader(Long id, String voucherNo, String entryDate, String createdBy) {}

        Optional<JournalHeader> bkkOpt = jdbc.sql("""
                SELECT id, voucher_no, entry_date, created_by
                FROM journals
                WHERE reference_type = 'MEMBER' AND reference_id = :rid
                  AND journal_type = 'MEMBER_RESIGNATION' AND status = 'POSTED'
                ORDER BY id DESC
                LIMIT 1
                """)
                .param("rid", refId)
                .query((rs, rowNum) -> new JournalHeader(
                        rs.getLong("id"), rs.getString("voucher_no"),
                        rs.getString("entry_date"), rs.getString("created_by")
                ))
                .optional();

        Optional<JournalHeader> bkmOpt = jdbc.sql("""
                SELECT id, voucher_no, entry_date, created_by
                FROM journals
                WHERE reference_type = 'MEMBER' AND reference_id = :rid
                  AND journal_type = 'MEMBER_RESIGNATION_SETTLEMENT' AND status = 'POSTED'
                ORDER BY id DESC
                LIMIT 1
                """)
                .param("rid", refId)
                .query((rs, rowNum) -> new JournalHeader(
                        rs.getLong("id"), rs.getString("voucher_no"),
                        rs.getString("entry_date"), rs.getString("created_by")
                ))
                .optional();

        long pokok = 0L, wajib = 0L, swk = 0L, sukarela = 0L, crpjak = 0L;
        boolean includeCrpjak = false;
        long loanPrincipal = 0L, loanInterest = 0L;
        String cashCode = "1101";

        if (bkkOpt.isPresent()) {
            List<Map<String, Object>> lines = jdbc.sql("""
                    SELECT account_code, debit, credit FROM journal_lines WHERE journal_id = :jid
                    """)
                    .param("jid", bkkOpt.get().id())
                    .query().listOfRows();
            for (Map<String, Object> row : lines) {
                String code = String.valueOf(row.get("account_code"));
                long dr = ((Number) row.get("debit")).longValue();
                long cr = ((Number) row.get("credit")).longValue();
                switch (code) {
                    case "3101" -> pokok += dr;
                    case "3102" -> wajib += dr;
                    case "3103" -> swk += dr;
                    case "2101" -> sukarela += dr;
                    case "2201" -> {
                        crpjak += dr;
                        if (dr > 0) includeCrpjak = true;
                    }
                    case "1201" -> {
                        if (bkmOpt.isEmpty() && cr > 0) loanPrincipal += cr;
                    }
                    case "1101", "1102" -> {
                        if (cr > 0) cashCode = code;
                    }
                    default -> { }
                }
            }
        }

        if (bkmOpt.isPresent()) {
            List<Map<String, Object>> lines = jdbc.sql("""
                    SELECT account_code, debit, credit FROM journal_lines WHERE journal_id = :jid
                    """)
                    .param("jid", bkmOpt.get().id())
                    .query().listOfRows();
            for (Map<String, Object> row : lines) {
                String code = String.valueOf(row.get("account_code"));
                long dr = ((Number) row.get("debit")).longValue();
                long cr = ((Number) row.get("credit")).longValue();
                if ("1201".equals(code)) loanPrincipal += cr;
                else if ("4101".equals(code)) loanInterest += cr;
                else if (("1101".equals(code) || "1102".equals(code)) && dr > 0) cashCode = code;
            }
        }

        Long loanJournalId = bkmOpt.map(JournalHeader::id).orElse(bkkOpt.map(JournalHeader::id).orElse(null));
        List<SettledLoanLine> settledLoans = loanJournalId == null ? List.of() : jdbc.sql("""
                SELECT l.no_pk, l.pokok_awal, lp.bayar_pokok, lp.bayar_bunga
                FROM loan_payments lp
                JOIN loans l ON l.id = lp.loan_id
                WHERE lp.journal_id = :jid AND lp.status = 'POSTED'
                ORDER BY lp.id ASC
                """)
                .param("jid", loanJournalId)
                .query((rs, rowNum) -> new SettledLoanLine(
                        rs.getString("no_pk"),
                        Money.of(rs.getLong("pokok_awal")),
                        Money.of(rs.getLong("bayar_pokok")),
                        Money.of(rs.getLong("bayar_bunga"))
                ))
                .list();

        String alasan = extractExitReason(m.catatan());
        String cashLabel = "1102".equals(cashCode) ? "Bank BRI" : "Kas Tunai";
        String processedBy = bkkOpt.map(JournalHeader::createdBy)
                .orElse(bkmOpt.map(JournalHeader::createdBy).orElse("-"));
        LocalDate exitDate = m.tglKeluar();
        if (exitDate == null) {
            String ds = bkkOpt.map(JournalHeader::entryDate).orElse(bkmOpt.map(JournalHeader::entryDate).orElse(null));
            exitDate = ds == null || ds.isBlank() ? LocalDate.now() : LocalDate.parse(ds);
        }

        return Optional.of(new MemberExitInvoiceData(
                m.id(),
                m.noAnggota().value(),
                m.nama(),
                m.noHp(),
                m.tempatTinggal(),
                m.tglGabung(),
                exitDate,
                alasan,
                bkkOpt.map(JournalHeader::voucherNo).orElse(null),
                bkmOpt.map(JournalHeader::voucherNo).orElse(null),
                cashCode,
                cashLabel,
                Money.of(pokok),
                Money.of(wajib),
                Money.of(swk),
                Money.of(sukarela),
                Money.of(crpjak),
                includeCrpjak,
                settledLoans,
                Money.of(loanPrincipal),
                Money.of(loanInterest),
                namaKetua == null || namaKetua.isBlank() ? "I Gede Suweca" : namaKetua,
                namaBendahara == null || namaBendahara.isBlank() ? "I Dewa Putu Ariyoga" : namaBendahara,
                processedBy
        ));
    }

    private String extractExitReason(String catatan) {
        if (catatan == null || catatan.isBlank()) return "";
        String[] parts = catatan.split("\\|");
        for (int i = parts.length - 1; i >= 0; i--) {
            String p = parts[i].trim();
            if (p.startsWith("Keluar tgl ")) {
                int idx = p.indexOf(':');
                return idx >= 0 && idx + 1 < p.length() ? p.substring(idx + 1).trim() : "";
            }
        }
        return "";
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
                rs.getString("pekerjaan"),
                rs.getString("jenis_kelamin"),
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
                rs.getInt("active_loan_cnt"),
                rs.getString("photo_updated_at")
        );
    }
}
