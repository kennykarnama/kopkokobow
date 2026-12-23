package id.kopds.kopkokobow.lending.infrastructure;

import id.kopds.kopkokobow.lending.domain.LoanApplication;
import id.kopds.kopkokobow.lending.domain.LoanDeductionBreakdown;
import id.kopds.kopkokobow.lending.domain.LoanRepository;
import id.kopds.kopkokobow.lending.domain.LoanStatus;
import id.kopds.kopkokobow.lending.domain.LoanType;
import id.kopds.kopkokobow.reporting.application.DashboardSummaryQueryService.MemberSearchBy;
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
public class JdbcLoanRepository implements LoanRepository {

    private static final String BASE_SELECT = """
            SELECT l.id, l.no_pk, l.member_id, m.no_anggota, m.no_urut, m.nama AS member_nama,
                   l.loan_type, l.origin_category, l.pokok_awal, l.tgl_pengajuan, l.tgl_realisasi,
                   l.tenor_bulan, l.suku_bunga_persen, l.atb_bulanan,
                   l.potongan_adm, l.adm_persen, l.potongan_swk, l.swk_persen,
                   l.potongan_crppu, l.crppu_persen, l.potongan_sukarela, l.sukarela_persen,
                   l.sisa_pokok, l.parent_topup_loan_id, l.topup_payoff_pokok, l.topup_payoff_bunga,
                   l.status, l.cash_account_code, l.requested_by, l.approved_by, l.tgl_acc,
                   l.catatan, l.disbursement_journal_id, l.deduction_journal_id
            FROM loans l
            JOIN members m ON m.id = l.member_id
            """;

    private final JdbcClient jdbc;

    public JdbcLoanRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<LoanApplication> findById(Long id) {
        return jdbc.sql(BASE_SELECT + " WHERE l.id = :id")
                .param("id", id)
                .query(this::mapRow)
                .optional();
    }

    @Override
    public List<LoanApplication> findByMemberId(Long memberId) {
        return jdbc.sql(BASE_SELECT + " WHERE l.member_id = :mid ORDER BY l.id DESC")
                .param("mid", memberId)
                .query(this::mapRow)
                .list();
    }

    @Override
    public PageResult<LoanApplication> searchPage(
            String query, MemberSearchBy searchBy, LoanStatus statusFilter, int page, int pageSize
    ) {
        int safeSize = Math.max(1, pageSize);
        int safePage = Math.max(1, page);
        int offset = (safePage - 1) * safeSize;

        StringBuilder where = new StringBuilder(" WHERE 1=1");
        String q = query == null ? "" : query.trim();
        Integer exactNo = null;
        String textPattern = null;

        if (statusFilter != null) {
            where.append(" AND l.status = :status");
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
                textPattern = "%" + q + "%";
                where.append(" AND (LOWER(m.nama) LIKE LOWER(:pattern) OR LOWER(l.no_pk) LIKE LOWER(:pattern))");
            }
        }

        var countSpec = jdbc.sql("SELECT COUNT(*) FROM loans l JOIN members m ON m.id = l.member_id" + where);
        if (statusFilter != null) countSpec = countSpec.param("status", statusFilter.name());
        if (exactNo != null) countSpec = countSpec.param("exactNo", exactNo);
        if (textPattern != null) countSpec = countSpec.param("pattern", textPattern);
        Long totalObj = countSpec.query(Long.class).single();
        long total = totalObj == null ? 0L : totalObj;

        var listSpec = jdbc.sql(BASE_SELECT + where + " ORDER BY l.id DESC LIMIT :limit OFFSET :offset");
        if (statusFilter != null) listSpec = listSpec.param("status", statusFilter.name());
        if (exactNo != null) listSpec = listSpec.param("exactNo", exactNo);
        if (textPattern != null) listSpec = listSpec.param("pattern", textPattern);
        List<LoanApplication> items = listSpec
                .param("limit", safeSize)
                .param("offset", offset)
                .query(this::mapRow)
                .list();

        return new PageResult<>(items, safePage, safeSize, total);
    }

    @Override
    public long countByStatus(LoanStatus status) {
        Long cnt = jdbc.sql("SELECT COUNT(*) FROM loans WHERE status = :status")
                .param("status", status.name())
                .query(Long.class)
                .single();
        return cnt == null ? 0L : cnt;
    }

    @Override
    public String nextNoPk(int fiscalYear) {
        String prefix = "PK-" + fiscalYear + "-";
        List<String> existing = jdbc.sql("SELECT no_pk FROM loans WHERE no_pk LIKE :prefix")
                .param("prefix", prefix + "%")
                .query(String.class)
                .list();
        int max = 0;
        for (String pk : existing) {
            String suffix = pk.substring(prefix.length());
            if (suffix.matches("\\d+")) {
                max = Math.max(max, Integer.parseInt(suffix));
            }
        }
        return String.format("%s%03d", prefix, max + 1);
    }

    @Override
    public Long insertPendingLoan(
            String noPk, Long memberId, LoanType loanType, Money pokokAwal, LocalDate tglPengajuan,
            int tenorBulan, double sukuBungaPersen, Money atbBulanan, LoanDeductionBreakdown d,
            Long parentTopupLoanId, Money topupPayoffPokok, Money topupPayoffBunga,
            String cashAccountCode, String requestedBy, String catatan
    ) {
        KeyHolder kh = new GeneratedKeyHolder();
        jdbc.sql("""
                INSERT INTO loans (
                    no_pk, member_id, loan_type, origin_category, pokok_awal, tgl_pengajuan, tgl_realisasi,
                    tenor_bulan, suku_bunga_persen, atb_bulanan,
                    potongan_adm, adm_persen, potongan_swk, swk_persen,
                    potongan_crppu, crppu_persen, potongan_sukarela, sukarela_persen,
                    sisa_pokok_awal_tahun, sisa_pokok, parent_topup_loan_id,
                    topup_payoff_pokok, topup_payoff_bunga,
                    status, cash_account_code, requested_by, catatan
                ) VALUES (
                    :noPk, :mid, :loanType, 'NEW_2026', :pokokAwal, :tglPengajuan, NULL,
                    :tenor, :bunga, :atb,
                    :potAdm, :admPct, :potSwk, :swkPct,
                    :potCrppu, :crppuPct, :potSkr, :skrPct,
                    0, :pokokAwal, :parentId,
                    :topupPokok, :topupBunga,
                    'MENUNGGU_ACC', :cashAcc, :reqBy, :catatan
                )
                """)
                .param("noPk", noPk)
                .param("mid", memberId)
                .param("loanType", loanType.name())
                .param("pokokAwal", pokokAwal.rupiah())
                .param("tglPengajuan", tglPengajuan.toString())
                .param("tenor", tenorBulan)
                .param("bunga", sukuBungaPersen)
                .param("atb", atbBulanan.rupiah())
                .param("potAdm", d.potonganAdm().rupiah())
                .param("admPct", d.admPersen())
                .param("potSwk", d.potonganSwk().rupiah())
                .param("swkPct", d.swkPersen())
                .param("potCrppu", d.potonganAsuransi().rupiah())
                .param("crppuPct", d.asuransiPersen())
                .param("potSkr", d.potonganSukarela().rupiah())
                .param("skrPct", d.sukarelaPersen())
                .param("parentId", parentTopupLoanId)
                .param("topupPokok", topupPayoffPokok == null ? 0L : topupPayoffPokok.rupiah())
                .param("topupBunga", topupPayoffBunga == null ? 0L : topupPayoffBunga.rupiah())
                .param("cashAcc", cashAccountCode)
                .param("reqBy", requestedBy)
                .param("catatan", catatan)
                .update(kh, "id");

        return kh.getKey().longValue();
    }

    @Override
    public void updateDeductionsAndTerms(
            Long loanId, LoanDeductionBreakdown d, Money topupPayoffPokok, Money topupPayoffBunga,
            String cashAccountCode, String catatan
    ) {
        jdbc.sql("""
                UPDATE loans
                SET potongan_adm = :potAdm,
                    adm_persen = :admPct,
                    potongan_swk = :potSwk,
                    swk_persen = :swkPct,
                    potongan_crppu = :potCrppu,
                    crppu_persen = :crppuPct,
                    potongan_sukarela = :potSkr,
                    sukarela_persen = :skrPct,
                    topup_payoff_pokok = :topupPokok,
                    topup_payoff_bunga = :topupBunga,
                    cash_account_code = :cashAcc,
                    catatan = :catatan
                WHERE id = :id
                """)
                .param("potAdm", d.potonganAdm().rupiah())
                .param("admPct", d.admPersen())
                .param("potSwk", d.potonganSwk().rupiah())
                .param("swkPct", d.swkPersen())
                .param("potCrppu", d.potonganAsuransi().rupiah())
                .param("crppuPct", d.asuransiPersen())
                .param("potSkr", d.potonganSukarela().rupiah())
                .param("skrPct", d.sukarelaPersen())
                .param("topupPokok", topupPayoffPokok == null ? 0L : topupPayoffPokok.rupiah())
                .param("topupBunga", topupPayoffBunga == null ? 0L : topupPayoffBunga.rupiah())
                .param("cashAcc", cashAccountCode)
                .param("catatan", catatan)
                .param("id", loanId)
                .update();
    }

    @Override
    public void markRealized(
            Long loanId, LocalDate tglRealisasi, LocalDate tglAcc, String approvedBy,
            Long disbursementJournalId, Long deductionJournalId, Money sisaPokok
    ) {
        jdbc.sql("""
                UPDATE loans
                SET status = 'BERJALAN',
                    tgl_realisasi = :tglReal,
                    tgl_acc = :tglAcc,
                    approved_by = :appBy,
                    disbursement_journal_id = :disbJid,
                    deduction_journal_id = :dedJid,
                    sisa_pokok = :sisa
                WHERE id = :id
                """)
                .param("tglReal", tglRealisasi.toString())
                .param("tglAcc", tglAcc.toString())
                .param("appBy", approvedBy)
                .param("disbJid", disbursementJournalId)
                .param("dedJid", deductionJournalId)
                .param("sisa", sisaPokok.rupiah())
                .param("id", loanId)
                .update();
    }

    @Override
    public void markRejected(Long loanId, String approvedBy, LocalDate tglAcc, String reason) {
        jdbc.sql("""
                UPDATE loans
                SET status = 'DITOLAK',
                    approved_by = :appBy,
                    tgl_acc = :tglAcc,
                    catatan = :reason
                WHERE id = :id
                """)
                .param("appBy", approvedBy)
                .param("tglAcc", tglAcc.toString())
                .param("reason", reason)
                .param("id", loanId)
                .update();
    }

    @Override
    public void addMemberLoanSavingsDelta(Long memberId, Money deltaSwk, Money deltaSukarela) {
        jdbc.sql("""
                UPDATE member_savings
                SET swk = swk + :dSwk,
                    simpanan_sukarela = simpanan_sukarela + :dSkr,
                    updated_at = :now
                WHERE member_id = :mid
                """)
                .param("dSwk", deltaSwk.rupiah())
                .param("dSkr", deltaSukarela.rupiah())
                .param("now", Instant.now().toString())
                .param("mid", memberId)
                .update();
    }

    @Override
    public void settleTopUpParentLoan(
            Long parentLoanId, Long deductionJournalId, LocalDate payDate, Money payoffPokok, Money payoffBunga
    ) {
        jdbc.sql("""
                INSERT INTO loan_payments (loan_id, journal_id, tgl_bayar, fiscal_year, period_month,
                                           bayar_pokok, bayar_bunga, atb_tercatat, sisa_setelah, is_pelunasan, status)
                VALUES (:lid, :jid, :tgl, :fy, :pm, :pokok, :bunga, 0, 0, 1, 'POSTED')
                """)
                .param("lid", parentLoanId)
                .param("jid", deductionJournalId)
                .param("tgl", payDate.toString())
                .param("fy", payDate.getYear())
                .param("pm", payDate.getMonthValue())
                .param("pokok", payoffPokok.rupiah())
                .param("bunga", payoffBunga.rupiah())
                .update();

        jdbc.sql("UPDATE loans SET sisa_pokok = 0, status = 'LUNAS' WHERE id = :lid")
                .param("lid", parentLoanId)
                .update();
    }

    private LoanApplication mapRow(ResultSet rs, int rowNum) throws SQLException {
        int noUrutVal = rs.getInt("no_urut");
        Integer noUrut = rs.wasNull() ? null : noUrutVal;
        long parentVal = rs.getLong("parent_topup_loan_id");
        Long parentId = rs.wasNull() ? null : parentVal;
        long disbVal = rs.getLong("disbursement_journal_id");
        Long disbJid = rs.wasNull() ? null : disbVal;
        long dedVal = rs.getLong("deduction_journal_id");
        Long dedJid = rs.wasNull() ? null : dedVal;

        String tglPeng = rs.getString("tgl_pengajuan");
        String tglReal = rs.getString("tgl_realisasi");
        String tglAcc = rs.getString("tgl_acc");

        LoanDeductionBreakdown deductions = new LoanDeductionBreakdown(
                rs.getDouble("swk_persen"),
                Money.of(rs.getLong("potongan_swk")),
                rs.getDouble("crppu_persen"),
                Money.of(rs.getLong("potongan_crppu")),
                rs.getDouble("sukarela_persen"),
                Money.of(rs.getLong("potongan_sukarela")),
                rs.getDouble("adm_persen"),
                Money.of(rs.getLong("potongan_adm"))
        );

        return new LoanApplication(
                rs.getLong("id"),
                rs.getString("no_pk"),
                rs.getLong("member_id"),
                rs.getInt("no_anggota"),
                noUrut,
                rs.getString("member_nama"),
                LoanType.valueOf(rs.getString("loan_type")),
                rs.getString("origin_category"),
                Money.of(rs.getLong("pokok_awal")),
                tglPeng == null || tglPeng.isBlank() ? null : LocalDate.parse(tglPeng),
                tglReal == null || tglReal.isBlank() ? null : LocalDate.parse(tglReal),
                rs.getInt("tenor_bulan"),
                rs.getDouble("suku_bunga_persen"),
                Money.of(rs.getLong("atb_bulanan")),
                deductions,
                Money.of(rs.getLong("sisa_pokok")),
                parentId,
                Money.of(rs.getLong("topup_payoff_pokok")),
                Money.of(rs.getLong("topup_payoff_bunga")),
                LoanStatus.valueOf(rs.getString("status")),
                rs.getString("cash_account_code"),
                rs.getString("requested_by"),
                rs.getString("approved_by"),
                tglAcc == null || tglAcc.isBlank() ? null : LocalDate.parse(tglAcc),
                rs.getString("catatan"),
                disbJid,
                dedJid
        );
    }
}
