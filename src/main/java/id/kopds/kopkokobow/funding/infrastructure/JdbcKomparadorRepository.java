package id.kopds.kopkokobow.funding.infrastructure;

import id.kopds.kopkokobow.funding.domain.KomparadorLender;
import id.kopds.kopkokobow.funding.domain.KomparadorPaymentItem;
import id.kopds.kopkokobow.funding.domain.KomparadorRepository;
import id.kopds.kopkokobow.funding.domain.KomparadorSummary;
import id.kopds.kopkokobow.funding.domain.KomparadorTranche;
import id.kopds.kopkokobow.funding.domain.LenderType;
import id.kopds.kopkokobow.funding.domain.TrancheStatus;
import id.kopds.kopkokobow.shared.domain.Money;
import id.kopds.kopkokobow.shared.domain.PageResult;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

@Repository
public class JdbcKomparadorRepository implements KomparadorRepository {

    private static final String TRANCHE_SELECT = """
            SELECT t.id, t.lender_id, l.nama AS lender_nama, l.jenis AS lender_jenis,
                   t.kode_tranche, t.pokok_awal, t.cicilan_pokok_bulanan, t.bunga_bulanan,
                   t.angsuran_ke, t.sisa_pokok, t.tenor_bulan, t.tgl_mulai, t.status
            FROM komparador_tranches t
            JOIN komparador_lenders l ON l.id = t.lender_id
            """;

    private final JdbcClient jdbc;

    public JdbcKomparadorRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<KomparadorLender> findAllLenders() {
        return jdbc.sql("SELECT id, nama, jenis, catatan FROM komparador_lenders ORDER BY nama ASC")
                .query(this::mapLender)
                .list();
    }

    @Override
    public Optional<KomparadorLender> findLenderById(Long id) {
        return jdbc.sql("SELECT id, nama, jenis, catatan FROM komparador_lenders WHERE id = :id")
                .param("id", id)
                .query(this::mapLender)
                .optional();
    }

    @Override
    public Optional<KomparadorLender> findLenderByNameIgnoreCase(String nama) {
        return jdbc.sql("SELECT id, nama, jenis, catatan FROM komparador_lenders WHERE LOWER(nama) = LOWER(:nama)")
                .param("nama", nama)
                .query(this::mapLender)
                .optional();
    }

    @Override
    public Long insertLender(String nama, LenderType jenis, String catatan) {
        KeyHolder kh = new GeneratedKeyHolder();
        jdbc.sql("""
                INSERT INTO komparador_lenders (nama, jenis, catatan)
                VALUES (:nama, :jenis, :catatan)
                """)
                .param("nama", nama)
                .param("jenis", jenis.name())
                .param("catatan", catatan)
                .update(kh, "id");
        return kh.getKey().longValue();
    }

    @Override
    public Optional<KomparadorTranche> findTrancheById(Long id) {
        return jdbc.sql(TRANCHE_SELECT + " WHERE t.id = :id")
                .param("id", id)
                .query(this::mapTranche)
                .optional();
    }

    @Override
    public List<KomparadorTranche> findTranchesByMonth(int fiscalYear, int month) {
        LocalDate start = LocalDate.of(fiscalYear, month, 1);
        LocalDate end = start.withDayOfMonth(start.lengthOfMonth());
        return jdbc.sql(TRANCHE_SELECT + """
                 WHERE t.tgl_mulai >= :startDate AND t.tgl_mulai <= :endDate
                 ORDER BY t.tgl_mulai ASC, t.id ASC
                """)
                .param("startDate", start.toString())
                .param("endDate", end.toString())
                .query(this::mapTranche)
                .list();
    }

    @Override
    public List<KomparadorTranche> findTranches(String query, TrancheStatus statusFilter) {
        StringBuilder where = new StringBuilder(" WHERE 1=1");
        String q = query == null ? "" : query.trim();
        String pattern = null;
        if (statusFilter != null) {
            where.append(" AND t.status = :status");
        }
        if (!q.isEmpty()) {
            pattern = "%" + q + "%";
            where.append(" AND (LOWER(l.nama) LIKE LOWER(:pattern) OR LOWER(t.kode_tranche) LIKE LOWER(:pattern))");
        }
        var spec = jdbc.sql(TRANCHE_SELECT + where + " ORDER BY t.status ASC, l.nama ASC, t.id ASC");
        if (statusFilter != null) spec = spec.param("status", statusFilter.name());
        if (pattern != null) spec = spec.param("pattern", pattern);
        return spec.query(this::mapTranche).list();
    }

    @Override
    public KomparadorSummary computeSummary() {
        Integer lenderCount = jdbc.sql("SELECT COUNT(*) FROM komparador_lenders")
                .query(Integer.class).single();
        return jdbc.sql("""
                SELECT COUNT(*) AS active_cnt,
                       COALESCE(SUM(sisa_pokok), 0) AS sum_sisa,
                       COALESCE(SUM(cicilan_pokok_bulanan), 0) AS sum_pokok_bln,
                       COALESCE(SUM(bunga_bulanan), 0) AS sum_bunga_bln
                FROM komparador_tranches
                WHERE status = 'AKTIF'
                """)
                .query((rs, rowNum) -> new KomparadorSummary(
                        rs.getInt("active_cnt"),
                        lenderCount == null ? 0 : lenderCount,
                        Money.of(rs.getLong("sum_sisa")),
                        Money.of(rs.getLong("sum_pokok_bln")),
                        Money.of(rs.getLong("sum_bunga_bln"))
                ))
                .single();
    }

    @Override
    public String nextTrancheCode(String lenderName, Money cicilanPokok) {
        String slug = lenderName.toUpperCase(Locale.ROOT)
                .replaceAll("[^A-Z0-9]+", "_")
                .replaceAll("^_+|_+$", "");
        long k = cicilanPokok == null ? 0L : Math.max(0L, cicilanPokok.rupiah() / 1000L);
        String base = slug + "_" + k + "K";
        String candidate = base;
        int suffix = 2;
        while (trancheCodeExists(candidate)) {
            candidate = base + "-" + suffix;
            suffix++;
        }
        return candidate;
    }

    private boolean trancheCodeExists(String code) {
        Long cnt = jdbc.sql("SELECT COUNT(*) FROM komparador_tranches WHERE kode_tranche = :code")
                .param("code", code)
                .query(Long.class).single();
        return cnt != null && cnt > 0;
    }

    @Override
    public Long insertTranche(
            Long lenderId, String kodeTranche, Money pokokAwal, Money cicilanPokokBulanan,
            Money bungaBulanan, int angsuranKe, Money sisaPokok, int tenorBulan, LocalDate tglMulai, TrancheStatus status
    ) {
        KeyHolder kh = new GeneratedKeyHolder();
        jdbc.sql("""
                INSERT INTO komparador_tranches (
                    lender_id, kode_tranche, pokok_awal, cicilan_pokok_bulanan,
                    bunga_bulanan, angsuran_ke, sisa_pokok, tenor_bulan, tgl_mulai, status
                ) VALUES (
                    :lid, :kode, :pokokAwal, :cicilan, :bunga, :angsKe, :sisa, :tenor, :tgl, :status
                )
                """)
                .param("lid", lenderId)
                .param("kode", kodeTranche)
                .param("pokokAwal", pokokAwal.rupiah())
                .param("cicilan", cicilanPokokBulanan.rupiah())
                .param("bunga", bungaBulanan.rupiah())
                .param("angsKe", angsuranKe)
                .param("sisa", sisaPokok.rupiah())
                .param("tenor", tenorBulan)
                .param("tgl", tglMulai == null ? null : tglMulai.toString())
                .param("status", status.name())
                .update(kh, "id");
        return kh.getKey().longValue();
    }

    @Override
    public void updateTrancheTerms(
            Long trancheId, Money pokokAwal, Money sisaPokok, Money cicilanPokokBulanan,
            Money bungaBulanan, int angsuranKe, int tenorBulan, TrancheStatus status
    ) {
        jdbc.sql("""
                UPDATE komparador_tranches
                SET pokok_awal = :pokokAwal,
                    sisa_pokok = :sisa,
                    cicilan_pokok_bulanan = :cicilan,
                    bunga_bulanan = :bunga,
                    angsuran_ke = :angsKe,
                    tenor_bulan = :tenor,
                    status = :status
                WHERE id = :id
                """)
                .param("pokokAwal", pokokAwal.rupiah())
                .param("sisa", sisaPokok.rupiah())
                .param("cicilan", cicilanPokokBulanan.rupiah())
                .param("bunga", bungaBulanan.rupiah())
                .param("angsKe", angsuranKe)
                .param("tenor", tenorBulan)
                .param("status", status.name())
                .param("id", trancheId)
                .update();
    }

    @Override
    public void applyTranchePayment(Long trancheId, int newAngsuranKe, Money newSisaPokok, TrancheStatus newStatus) {
        jdbc.sql("""
                UPDATE komparador_tranches
                SET angsuran_ke = :angsKe,
                    sisa_pokok = :sisa,
                    status = :status
                WHERE id = :id
                """)
                .param("angsKe", newAngsuranKe)
                .param("sisa", newSisaPokok.rupiah())
                .param("status", newStatus.name())
                .param("id", trancheId)
                .update();
    }

    @Override
    public void insertPayment(
            Long trancheId, Long journalId, LocalDate payDate,
            int angsuranKe, Money bayarPokok, Money bayarBunga
    ) {
        jdbc.sql("""
                INSERT INTO komparador_payments (tranche_id, journal_id, tgl_bayar, angsuran_ke, bayar_pokok, bayar_bunga, status)
                VALUES (:tid, :jid, :tgl, :angsKe, :pokok, :bunga, 'POSTED')
                """)
                .param("tid", trancheId)
                .param("jid", journalId)
                .param("tgl", payDate.toString())
                .param("angsKe", angsuranKe)
                .param("pokok", bayarPokok.rupiah())
                .param("bunga", bayarBunga.rupiah())
                .update();
    }

    @Override
    public PageResult<KomparadorPaymentItem> findPaymentsPage(int page, int pageSize) {
        int safeSize = Math.max(1, pageSize);
        int safePage = Math.max(1, page);
        int offset = (safePage - 1) * safeSize;

        Long totalObj = jdbc.sql("SELECT COUNT(*) FROM komparador_payments").query(Long.class).single();
        long total = totalObj == null ? 0L : totalObj;

        List<KomparadorPaymentItem> items = jdbc.sql("""
                SELECT p.id AS payment_id, p.tranche_id, p.journal_id, j.voucher_no,
                       p.tgl_bayar, l.nama AS lender_nama, t.kode_tranche,
                       p.angsuran_ke, p.bayar_pokok, p.bayar_bunga, p.status
                FROM komparador_payments p
                JOIN komparador_tranches t ON t.id = p.tranche_id
                JOIN komparador_lenders l ON l.id = t.lender_id
                LEFT JOIN journals j ON j.id = p.journal_id
                ORDER BY p.tgl_bayar DESC, p.id DESC
                LIMIT :limit OFFSET :offset
                """)
                .param("limit", safeSize)
                .param("offset", offset)
                .query((rs, rowNum) -> {
                    long jVal = rs.getLong("journal_id");
                    Long jid = rs.wasNull() ? null : jVal;
                    return new KomparadorPaymentItem(
                            rs.getLong("payment_id"),
                            rs.getLong("tranche_id"),
                            jid,
                            rs.getString("voucher_no"),
                            LocalDate.parse(rs.getString("tgl_bayar")),
                            rs.getString("lender_nama"),
                            rs.getString("kode_tranche"),
                            rs.getInt("angsuran_ke"),
                            Money.of(rs.getLong("bayar_pokok")),
                            Money.of(rs.getLong("bayar_bunga")),
                            rs.getString("status")
                    );
                })
                .list();

        return new PageResult<>(items, safePage, safeSize, total);
    }

    @Override
    public List<KomparadorPaymentItem> findPaymentsByTrancheId(Long trancheId) {
        return jdbc.sql("""
                SELECT p.id AS payment_id, p.tranche_id, p.journal_id, j.voucher_no,
                       p.tgl_bayar, l.nama AS lender_nama, t.kode_tranche,
                       p.angsuran_ke, p.bayar_pokok, p.bayar_bunga, p.status
                FROM komparador_payments p
                JOIN komparador_tranches t ON t.id = p.tranche_id
                JOIN komparador_lenders l ON l.id = t.lender_id
                LEFT JOIN journals j ON j.id = p.journal_id
                WHERE p.tranche_id = :tid
                ORDER BY p.angsuran_ke DESC, p.tgl_bayar DESC, p.id DESC
                """)
                .param("tid", trancheId)
                .query((rs, rowNum) -> {
                    long jVal = rs.getLong("journal_id");
                    Long jid = rs.wasNull() ? null : jVal;
                    return new KomparadorPaymentItem(
                            rs.getLong("payment_id"),
                            rs.getLong("tranche_id"),
                            jid,
                            rs.getString("voucher_no"),
                            LocalDate.parse(rs.getString("tgl_bayar")),
                            rs.getString("lender_nama"),
                            rs.getString("kode_tranche"),
                            rs.getInt("angsuran_ke"),
                            Money.of(rs.getLong("bayar_pokok")),
                            Money.of(rs.getLong("bayar_bunga")),
                            rs.getString("status")
                    );
                })
                .list();
    }

    @Override
    public void reversePaymentsByJournalId(Long journalId) {
        record PayRow(Long id, Long trancheId, long bayarPokok) {}
        List<PayRow> rows = jdbc.sql("""
                SELECT id, tranche_id, bayar_pokok
                FROM komparador_payments
                WHERE journal_id = :jid AND status = 'POSTED'
                """)
                .param("jid", journalId)
                .query((rs, rowNum) -> new PayRow(
                        rs.getLong("id"), rs.getLong("tranche_id"), rs.getLong("bayar_pokok")
                ))
                .list();

        for (PayRow r : rows) {
            jdbc.sql("UPDATE komparador_payments SET status = 'REVERSED' WHERE id = :id")
                    .param("id", r.id())
                    .update();

            jdbc.sql("""
                    UPDATE komparador_tranches
                    SET angsuran_ke = CASE WHEN angsuran_ke > 0 THEN angsuran_ke - 1 ELSE 0 END,
                        sisa_pokok = CASE WHEN pokok_awal > 0 THEN sisa_pokok + :pokok ELSE sisa_pokok END,
                        status = 'AKTIF'
                    WHERE id = :tid
                    """)
                    .param("pokok", r.bayarPokok())
                    .param("tid", r.trancheId())
                    .update();
        }
    }

    private KomparadorLender mapLender(ResultSet rs, int rowNum) throws SQLException {
        return new KomparadorLender(
                rs.getLong("id"),
                rs.getString("nama"),
                LenderType.valueOf(rs.getString("jenis")),
                rs.getString("catatan")
        );
    }

    private KomparadorTranche mapTranche(ResultSet rs, int rowNum) throws SQLException {
        String tgl = rs.getString("tgl_mulai");
        return new KomparadorTranche(
                rs.getLong("id"),
                rs.getLong("lender_id"),
                rs.getString("lender_nama"),
                LenderType.valueOf(rs.getString("lender_jenis")),
                rs.getString("kode_tranche"),
                Money.of(rs.getLong("pokok_awal")),
                Money.of(rs.getLong("cicilan_pokok_bulanan")),
                Money.of(rs.getLong("bunga_bulanan")),
                rs.getInt("angsuran_ke"),
                Money.of(rs.getLong("sisa_pokok")),
                rs.getInt("tenor_bulan"),
                tgl == null || tgl.isBlank() ? null : LocalDate.parse(tgl),
                TrancheStatus.valueOf(rs.getString("status"))
        );
    }
}
