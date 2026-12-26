package id.kopds.kopkokobow.reporting.application;

import id.kopds.kopkokobow.accounting.domain.AccountCode;
import id.kopds.kopkokobow.reporting.domain.AccountLedgerItem;
import id.kopds.kopkokobow.reporting.domain.BuktiPenerimaanKasRow;
import id.kopds.kopkokobow.reporting.domain.DaftarPeminjamRow;
import id.kopds.kopkokobow.reporting.domain.KontrolHutangRow;
import id.kopds.kopkokobow.reporting.domain.KontrolIuranRow;
import id.kopds.kopkokobow.reporting.domain.KontrolWajibRow;
import id.kopds.kopkokobow.reporting.domain.MonthPayStatus;
import id.kopds.kopkokobow.reporting.domain.NominatifSimpananRow;
import id.kopds.kopkokobow.reporting.domain.NominatifUtangRow;
import id.kopds.kopkokobow.reporting.domain.TabelarisRow;
import id.kopds.kopkokobow.reporting.domain.TransactionMonitorRow;
import id.kopds.kopkokobow.reporting.domain.TransactionMonitorRow.JournalLineDetail;
import id.kopds.kopkokobow.shared.domain.Money;
import id.kopds.kopkokobow.shared.domain.PageResult;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
public class ReportingQueryService {

    private final JdbcClient jdbc;

    public ReportingQueryService(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<Integer> listFiscalYears() {
        List<Integer> years = jdbc.sql("SELECT fiscal_year FROM fiscal_years ORDER BY fiscal_year DESC")
                .query(Integer.class)
                .list();
        return years.isEmpty() ? List.of(2026) : years;
    }

    public List<TabelarisRow> getTabelarisKasMasuk(int fiscalYear, Integer month) {
        return queryTabelaris(fiscalYear, month, true);
    }

    public List<TabelarisRow> getTabelarisKasKeluar(int fiscalYear, Integer month) {
        return queryTabelaris(fiscalYear, month, false);
    }

    private List<TabelarisRow> queryTabelaris(int fiscalYear, Integer month, boolean isMasuk) {
        String cashCondition = isMasuk
                ? "EXISTS (SELECT 1 FROM journal_lines cl WHERE cl.journal_id = j.id AND cl.account_code IN ('1101','1102') AND cl.debit > 0)"
                : "EXISTS (SELECT 1 FROM journal_lines cl WHERE cl.journal_id = j.id AND cl.account_code IN ('1101','1102') AND cl.credit > 0)";

        List<Map<String, Object>> headers = jdbc.sql("""
                SELECT id, voucher_no, entry_date, journal_type, description, status
                FROM journals j
                WHERE j.fiscal_year = :fy
                  AND j.status = 'POSTED'
                  AND j.journal_type <> 'OPENING_BALANCE'
                  AND\s""" + cashCondition + " ORDER BY j.entry_date ASC, j.id ASC")
                .param("fy", fiscalYear)
                .query().listOfRows();

        List<TabelarisRow> result = new ArrayList<>();
        for (Map<String, Object> h : headers) {
            LocalDate date = LocalDate.parse(String.valueOf(h.get("entry_date")));
            if (month != null && month >= 1 && month <= 12 && date.getMonthValue() != month) {
                continue;
            }
            Long jid = ((Number) h.get("id")).longValue();
            List<Map<String, Object>> lines = jdbc.sql("""
                    SELECT account_code, debit, credit FROM journal_lines WHERE journal_id = :jid
                    """)
                    .param("jid", jid)
                    .query().listOfRows();

            long cashAmt = 0L;
            Map<String, Money> cols = new LinkedHashMap<>();
            for (Map<String, Object> line : lines) {
                String code = String.valueOf(line.get("account_code"));
                long dr = ((Number) line.get("debit")).longValue();
                long cr = ((Number) line.get("credit")).longValue();
                boolean isCash = AccountCode.KAS_TUNAI.code().equals(code) || AccountCode.BANK_BRI.code().equals(code);
                if (isMasuk) {
                    if (isCash && dr > 0) cashAmt += dr;
                    if (cr > 0) cols.merge(code, Money.of(cr), Money::plus);
                } else {
                    if (isCash && cr > 0) cashAmt += cr;
                    if (dr > 0) cols.merge(code, Money.of(dr), Money::plus);
                }
            }
            result.add(new TabelarisRow(
                    jid,
                    String.valueOf(h.get("voucher_no")),
                    date,
                    String.valueOf(h.get("journal_type")),
                    String.valueOf(h.get("description")),
                    String.valueOf(h.get("status")),
                    Money.of(cashAmt),
                    cols
            ));
        }
        return result;
    }

    public List<NominatifSimpananRow> getNominatifSimpanan() {
        return jdbc.sql("""
                SELECT COALESCE(m.no_urut, m.no_anggota) AS urut, m.no_anggota, m.nama, m.status,
                       COALESCE(s.simpanan_pokok, 0) AS pokok,
                       COALESCE(s.simpanan_wajib, 0) AS wajib,
                       COALESCE(s.swk, 0) AS swk,
                       COALESCE(s.simpanan_sukarela, 0) AS sukarela,
                       COALESCE(s.crpjak_dauk, 0) AS crpjak
                FROM members m
                LEFT JOIN member_savings s ON s.member_id = m.id
                WHERE m.status = 'AKTIF'
                ORDER BY COALESCE(m.no_urut, m.no_anggota) ASC, m.no_anggota ASC
                """)
                .query((rs, rowNum) -> {
                    Money pokok = Money.of(rs.getLong("pokok"));
                    Money wajib = Money.of(rs.getLong("wajib"));
                    Money swk = Money.of(rs.getLong("swk"));
                    Money skr = Money.of(rs.getLong("sukarela"));
                    Money crpjak = Money.of(rs.getLong("crpjak"));
                    Money total = pokok.plus(wajib).plus(swk).plus(skr).plus(crpjak);
                    return new NominatifSimpananRow(
                            rs.getInt("urut"),
                            rs.getInt("no_anggota"),
                            rs.getString("nama"),
                            rs.getString("status"),
                            pokok, wajib, swk, skr, crpjak, total
                    );
                })
                .list();
    }

    public List<NominatifUtangRow> getNominatifUtang(int fiscalYear) {
        Map<Long, long[]> payByLoan = new HashMap<>();
        jdbc.sql("""
                SELECT loan_id,
                       COALESCE(SUM(bayar_pokok), 0) AS sum_pokok,
                       COALESCE(SUM(bayar_bunga), 0) AS sum_bunga
                FROM loan_payments
                WHERE fiscal_year = :fy AND status = 'POSTED'
                GROUP BY loan_id
                """)
                .param("fy", fiscalYear)
                .query((rs, rowNum) -> {
                    payByLoan.put(rs.getLong("loan_id"), new long[]{rs.getLong("sum_pokok"), rs.getLong("sum_bunga")});
                    return null;
                })
                .list();

        return jdbc.sql("""
                SELECT l.id, l.no_pk, m.no_anggota, m.nama, l.origin_category, l.tgl_realisasi,
                       l.tenor_bulan, l.pokok_awal, l.sisa_pokok_awal_tahun, l.sisa_pokok, l.status
                FROM loans l
                JOIN members m ON m.id = l.member_id
                WHERE l.status IN ('BERJALAN','LUNAS')
                ORDER BY l.origin_category ASC, m.no_anggota ASC, l.id ASC
                """)
                .query((rs, rowNum) -> {
                    long lid = rs.getLong("id");
                    long[] paid = payByLoan.getOrDefault(lid, new long[]{0L, 0L});
                    String tgl = rs.getString("tgl_realisasi");
                    return new NominatifUtangRow(
                            rs.getString("no_pk"),
                            rs.getInt("no_anggota"),
                            rs.getString("nama"),
                            rs.getString("origin_category"),
                            tgl == null || tgl.isBlank() ? null : LocalDate.parse(tgl),
                            rs.getInt("tenor_bulan"),
                            Money.of(rs.getLong("pokok_awal")),
                            Money.of(rs.getLong("sisa_pokok_awal_tahun")),
                            Money.of(paid[0]),
                            Money.of(paid[1]),
                            Money.of(rs.getLong("sisa_pokok")),
                            rs.getString("status")
                    );
                })
                .list();
    }

    public List<KontrolIuranRow> getKontrolIuranMatrix(int fiscalYear) {
        Map<Long, long[]> byMember = new HashMap<>();
        jdbc.sql("""
                SELECT member_id, period_month,
                       COALESCE(SUM(wajib_amount + dauk_amount), 0) AS amt
                FROM dues_payments
                WHERE fiscal_year = :fy AND status = 'POSTED'
                GROUP BY member_id, period_month
                """)
                .param("fy", fiscalYear)
                .query((rs, rowNum) -> {
                    long mid = rs.getLong("member_id");
                    int pm = rs.getInt("period_month");
                    long amt = rs.getLong("amt");
                    if (pm >= 1 && pm <= 12) {
                        byMember.computeIfAbsent(mid, k -> new long[12])[pm - 1] += amt;
                    }
                    return null;
                })
                .list();

        return jdbc.sql("""
                SELECT id, COALESCE(no_urut, no_anggota) AS urut, no_anggota, nama
                FROM members
                WHERE status = 'AKTIF'
                ORDER BY COALESCE(no_urut, no_anggota) ASC, no_anggota ASC
                """)
                .query((rs, rowNum) -> {
                    long mid = rs.getLong("id");
                    long[] months = byMember.getOrDefault(mid, new long[12]);
                    long total = 0L;
                    int cnt = 0;
                    for (long v : months) {
                        total += v;
                        if (v > 0) cnt++;
                    }
                    return new KontrolIuranRow(
                            rs.getInt("urut"),
                            rs.getInt("no_anggota"),
                            rs.getString("nama"),
                            months,
                            Money.of(total),
                            cnt
                    );
                })
                .list();
    }

    public List<AccountLedgerItem> getAccountDrillDown(int fiscalYear, String accountCode) {
        return jdbc.sql("""
                SELECT j.id AS journal_id, j.voucher_no, j.entry_date, j.journal_type,
                       j.description, jl.memo, jl.debit, jl.credit, j.status
                FROM journal_lines jl
                JOIN journals j ON j.id = jl.journal_id
                WHERE j.fiscal_year = :fy AND jl.account_code = :code
                ORDER BY j.entry_date DESC, j.id DESC, jl.id ASC
                """)
                .param("fy", fiscalYear)
                .param("code", accountCode)
                .query((rs, rowNum) -> new AccountLedgerItem(
                        rs.getLong("journal_id"),
                        rs.getString("voucher_no"),
                        LocalDate.parse(rs.getString("entry_date")),
                        rs.getString("journal_type"),
                        rs.getString("description"),
                        rs.getString("memo"),
                        Money.of(rs.getLong("debit")),
                        Money.of(rs.getLong("credit")),
                        rs.getString("status")
                ))
                .list();
    }

    public List<BuktiPenerimaanKasRow> getBuktiPenerimaanKasBulanan(int fiscalYear, int month) {
        LocalDate monthStart = LocalDate.of(fiscalYear, month, 1);
        LocalDate monthEnd = monthStart.withDayOfMonth(monthStart.lengthOfMonth());
        String startStr = monthStart.toString();
        String endStr = monthEnd.toString();

        // 1. Actual savings cash credits per member in the selected month: [0]=3101 Pokok, [1]=3102 Wajib, [2]=2201 APJAK
        Map<Long, long[]> savingsByMember = new HashMap<>();
        jdbc.sql("""
                SELECT jl.member_id, jl.account_code, COALESCE(SUM(jl.credit), 0) AS total_cr
                FROM journal_lines jl
                JOIN journals j ON j.id = jl.journal_id
                WHERE j.status = 'POSTED'
                  AND j.journal_type <> 'OPENING_BALANCE'
                  AND jl.member_id IS NOT NULL
                  AND jl.credit > 0
                  AND jl.account_code IN ('3101','3102','2201')
                  AND j.entry_date >= :startDate
                  AND j.entry_date <= :endDate
                GROUP BY jl.member_id, jl.account_code
                """)
                .param("startDate", startStr)
                .param("endDate", endStr)
                .query((rs, rowNum) -> {
                    long mid = rs.getLong("member_id");
                    String acc = rs.getString("account_code");
                    long amt = rs.getLong("total_cr");
                    long[] arr = savingsByMember.computeIfAbsent(mid, k -> new long[3]);
                    if (AccountCode.SIMPANAN_POKOK.code().equals(acc)) arr[0] += amt;
                    else if (AccountCode.SIMPANAN_WAJIB.code().equals(acc)) arr[1] += amt;
                    else if (AccountCode.CADANGAN_CRPJAK_DAUK.code().equals(acc)) arr[2] += amt;
                    return null;
                })
                .list();

        // 2. Loan payments: in selected month, after month-end (to reconstruct exact historical balance), and count <= month-end
        Map<Long, long[]> paidInMonth = new HashMap<>(); // [0]=pokok, [1]=bunga
        jdbc.sql("""
                SELECT loan_id,
                       COALESCE(SUM(bayar_pokok), 0) AS sum_pokok,
                       COALESCE(SUM(bayar_bunga), 0) AS sum_bunga
                FROM loan_payments
                WHERE status = 'POSTED'
                  AND tgl_bayar >= :startDate
                  AND tgl_bayar <= :endDate
                GROUP BY loan_id
                """)
                .param("startDate", startStr)
                .param("endDate", endStr)
                .query((rs, rowNum) -> {
                    paidInMonth.put(rs.getLong("loan_id"), new long[]{rs.getLong("sum_pokok"), rs.getLong("sum_bunga")});
                    return null;
                })
                .list();

        Map<Long, Long> paidAfterMonth = new HashMap<>();
        jdbc.sql("""
                SELECT loan_id, COALESCE(SUM(bayar_pokok), 0) AS sum_pokok
                FROM loan_payments
                WHERE status = 'POSTED'
                  AND tgl_bayar > :endDate
                GROUP BY loan_id
                """)
                .param("endDate", endStr)
                .query((rs, rowNum) -> {
                    paidAfterMonth.put(rs.getLong("loan_id"), rs.getLong("sum_pokok"));
                    return null;
                })
                .list();

        Map<Long, Integer> countUpToMonth = new HashMap<>();
        jdbc.sql("""
                SELECT loan_id, COUNT(*) AS cnt
                FROM loan_payments
                WHERE status = 'POSTED'
                  AND tgl_bayar <= :endDate
                GROUP BY loan_id
                """)
                .param("endDate", endStr)
                .query((rs, rowNum) -> {
                    countUpToMonth.put(rs.getLong("loan_id"), rs.getInt("cnt"));
                    return null;
                })
                .list();

        // 3. Active loans during the selected month grouped by member
        record LoanView(
                boolean sementara,
                long pokokAwal,
                LocalDate tglRealisasi,
                int tenor,
                long bayarPokok,
                long bayarBunga,
                int bayarAngsKe,
                long sisaPokok,
                int sisaAngsKe
        ) {}
        Map<Long, List<LoanView>> loansByMember = new HashMap<>();
        jdbc.sql("""
                SELECT id, member_id, loan_type, pokok_awal, tgl_realisasi, tenor_bulan, atb_bulanan, sisa_pokok
                FROM loans
                WHERE status IN ('BERJALAN','LUNAS')
                ORDER BY member_id ASC, id ASC
                """)
                .query((rs, rowNum) -> {
                    long loanId = rs.getLong("id");
                    long memberId = rs.getLong("member_id");
                    String loanType = rs.getString("loan_type");
                    long pokokAwal = rs.getLong("pokok_awal");
                    String tglStr = rs.getString("tgl_realisasi");
                    LocalDate tglRealisasi = (tglStr == null || tglStr.isBlank()) ? null : LocalDate.parse(tglStr);
                    int tenor = rs.getInt("tenor_bulan");
                    long atbBulanan = rs.getLong("atb_bulanan");
                    long currentSisa = rs.getLong("sisa_pokok");

                    if (tglRealisasi != null && tglRealisasi.isAfter(monthEnd)) {
                        return null;
                    }
                    long[] inMo = paidInMonth.getOrDefault(loanId, new long[]{0L, 0L});
                    long afterPokok = paidAfterMonth.getOrDefault(loanId, 0L);
                    long sisaAtMonthEnd = Math.max(0L, currentSisa + afterPokok);
                    long sisaBeforeMonth = sisaAtMonthEnd + inMo[0];
                    if (sisaBeforeMonth <= 0L && inMo[0] <= 0L && inMo[1] <= 0L) {
                        return null;
                    }

                    long cumulativePaid = Math.max(0L, pokokAwal - sisaAtMonthEnd);
                    long atb = atbBulanan > 0 ? atbBulanan : (tenor > 0 ? Math.round((double) pokokAwal / tenor) : 0L);
                    int angsKe;
                    if (cumulativePaid <= 0L) {
                        angsKe = 0;
                    } else if (atb > 0) {
                        angsKe = Math.min(tenor, Math.max(1, (int) Math.round((double) cumulativePaid / atb)));
                    } else {
                        angsKe = Math.min(tenor, countUpToMonth.getOrDefault(loanId, 0));
                    }
                    int sisaAngs = Math.max(0, tenor - angsKe);

                    loansByMember.computeIfAbsent(memberId, k -> new ArrayList<>()).add(new LoanView(
                            "JANGKA_PENDEK".equals(loanType),
                            pokokAwal,
                            tglRealisasi,
                            tenor,
                            inMo[0],
                            inMo[1],
                            angsKe,
                            sisaAtMonthEnd,
                            sisaAngs
                    ));
                    return null;
                })
                .list();

        // 4. Active members in order
        record MemberRow(long id, int urut, int noAnggota, String nama) {}
        List<MemberRow> members = jdbc.sql("""
                SELECT id, COALESCE(no_urut, no_anggota) AS urut, no_anggota, nama
                FROM members
                WHERE status = 'AKTIF'
                ORDER BY COALESCE(no_urut, no_anggota) ASC, no_anggota ASC
                """)
                .query((rs, rowNum) -> new MemberRow(
                        rs.getLong("id"),
                        rs.getInt("urut"),
                        rs.getInt("no_anggota"),
                        rs.getString("nama")
                ))
                .list();

        List<BuktiPenerimaanKasRow> rows = new ArrayList<>();
        for (MemberRow m : members) {
            long[] sav = savingsByMember.getOrDefault(m.id(), new long[]{0L, 0L, 0L});
            List<LoanView> mLoans = loansByMember.getOrDefault(m.id(), List.of());
            if (mLoans.isEmpty()) {
                rows.add(new BuktiPenerimaanKasRow(
                        m.urut(), m.noAnggota(), m.nama(),
                        false, false, Money.ZERO, null, null,
                        Money.of(sav[0]), Money.of(sav[1]), Money.of(sav[2]),
                        Money.ZERO, Money.ZERO, null, Money.ZERO, null
                ));
            } else {
                for (int i = 0; i < mLoans.size(); i++) {
                    LoanView lv = mLoans.get(i);
                    boolean primary = (i == 0);
                    rows.add(new BuktiPenerimaanKasRow(
                            primary ? m.urut() : null,
                            primary ? m.noAnggota() : null,
                            primary ? m.nama() : m.nama() + " (Pinj. #" + (i + 1) + ")",
                            true,
                            lv.sementara(),
                            Money.of(lv.pokokAwal()),
                            lv.tglRealisasi(),
                            lv.tenor(),
                            primary ? Money.of(sav[0]) : Money.ZERO,
                            primary ? Money.of(sav[1]) : Money.ZERO,
                            primary ? Money.of(sav[2]) : Money.ZERO,
                            Money.of(lv.bayarPokok()),
                            Money.of(lv.bayarBunga()),
                            lv.bayarAngsKe(),
                            Money.of(lv.sisaPokok()),
                            lv.sisaAngsKe()
                    ));
                }
            }
        }
        return rows;
    }

    public int estimateBuktiKasPages(int fiscalYear, int month) {
        int count = getBuktiPenerimaanKasBulanan(fiscalYear, month).size();
        return count <= 15 ? 1 : 1 + (int) Math.ceil((count - 15) / 18.0);
    }

    public List<DaftarPeminjamRow> getDaftarPeminjamBulanan(int fiscalYear, int month) {
        LocalDate monthStart = LocalDate.of(fiscalYear, month, 1);
        LocalDate monthEnd = monthStart.withDayOfMonth(monthStart.lengthOfMonth());

        List<Map<String, Object>> data = jdbc.sql("""
                SELECT m.no_anggota, m.nama, l.pokok_awal, l.tgl_realisasi, l.tenor_bulan,
                       l.potongan_adm, l.adm_persen, l.potongan_swk, l.swk_persen,
                       l.potongan_crppu, l.crppu_persen
                FROM loans l
                JOIN members m ON m.id = l.member_id
                WHERE l.status IN ('BERJALAN','LUNAS')
                  AND l.tgl_realisasi >= :startDate
                  AND l.tgl_realisasi <= :endDate
                ORDER BY l.tgl_realisasi ASC, l.id ASC
                """)
                .param("startDate", monthStart.toString())
                .param("endDate", monthEnd.toString())
                .query().listOfRows();

        List<DaftarPeminjamRow> result = new ArrayList<>(data.size());
        int seq = 1;
        for (Map<String, Object> row : data) {
            long pokok = ((Number) row.get("pokok_awal")).longValue();
            long adm = ((Number) row.get("potongan_adm")).longValue();
            long swk = ((Number) row.get("potongan_swk")).longValue();
            long asuransi = ((Number) row.get("potongan_crppu")).longValue();
            double admPct = row.get("adm_persen") == null ? 0.0 : ((Number) row.get("adm_persen")).doubleValue();
            double swkPct = row.get("swk_persen") == null ? 0.0 : ((Number) row.get("swk_persen")).doubleValue();
            double crppuPct = row.get("crppu_persen") == null ? 0.0 : ((Number) row.get("crppu_persen")).doubleValue();

            double totalPct = admPct + swkPct + crppuPct;
            long totalPot = adm + swk + asuransi;
            if (totalPct <= 0.0001 && totalPot > 0L && pokok > 0L) {
                totalPct = Math.round((totalPot * 10000.0) / pokok) / 100.0;
            }

            String tglStr = row.get("tgl_realisasi") == null ? null : String.valueOf(row.get("tgl_realisasi"));
            LocalDate tgl = (tglStr == null || tglStr.isBlank()) ? null : LocalDate.parse(tglStr);

            result.add(new DaftarPeminjamRow(
                    seq++,
                    ((Number) row.get("no_anggota")).intValue(),
                    String.valueOf(row.get("nama")),
                    Money.of(pokok),
                    tgl,
                    ((Number) row.get("tenor_bulan")).intValue(),
                    Money.of(adm),
                    Money.of(swk),
                    Money.of(asuransi),
                    totalPct
            ));
        }
        return result;
    }

    // ==================== KONTROL SIMPANAN WAJIB & KONTROL HUTANG ====================

    public record UnpaidCounts(
            int totalActiveMembers,
            int wajibUnpaidRefMonth,
            int wajibAnyArrears,
            int totalActiveLoans,
            int hutangUnpaidRefMonth,
            int hutangAnyArrears
    ) {}

    public List<KontrolWajibRow> getKontrolWajib(int fiscalYear, int refMonth, long defaultWajibMonthly) {
        int safeRef = Math.max(1, Math.min(12, refMonth));
        long safeRate = Math.max(0L, defaultWajibMonthly);

        Map<Long, long[]> wajibByMember = new HashMap<>();
        Map<Long, long[]> daukByMember = new HashMap<>();
        jdbc.sql("""
                SELECT member_id, period_month,
                       COALESCE(SUM(wajib_amount), 0) AS w_amt,
                       COALESCE(SUM(dauk_amount), 0) AS d_amt
                FROM dues_payments
                WHERE fiscal_year = :fy AND status = 'POSTED'
                GROUP BY member_id, period_month
                """)
                .param("fy", fiscalYear)
                .query((rs, rowNum) -> {
                    long mid = rs.getLong("member_id");
                    int pm = rs.getInt("period_month");
                    if (pm >= 1 && pm <= 12) {
                        wajibByMember.computeIfAbsent(mid, k -> new long[12])[pm - 1] += rs.getLong("w_amt");
                        daukByMember.computeIfAbsent(mid, k -> new long[12])[pm - 1] += rs.getLong("d_amt");
                    }
                    return null;
                })
                .list();

        return jdbc.sql("""
                SELECT id, COALESCE(no_urut, no_anggota) AS urut, no_anggota, nama, no_hp, tgl_gabung
                FROM members
                WHERE status = 'AKTIF'
                ORDER BY COALESCE(no_urut, no_anggota) ASC, no_anggota ASC
                """)
                .query((rs, rowNum) -> {
                    long mid = rs.getLong("id");
                    long[] wajib = wajibByMember.getOrDefault(mid, new long[12]);
                    long[] dauk = daukByMember.getOrDefault(mid, new long[12]);
                    String tglGabungStr = rs.getString("tgl_gabung");
                    LocalDate tglGabung = (tglGabungStr == null || tglGabungStr.isBlank()) ? null : parseDateSafe(tglGabungStr);

                    int startMonth = 1;
                    if (tglGabung != null) {
                        if (tglGabung.getYear() > fiscalYear) {
                            startMonth = 13;
                        } else if (tglGabung.getYear() == fiscalYear) {
                            startMonth = tglGabung.getMonthValue();
                        }
                    }

                    MonthPayStatus[] statuses = new MonthPayStatus[12];
                    int paidCount = 0;
                    int unpaidCount = 0;
                    long totalWajib = 0L;
                    long totalWajibDauk = 0L;

                    for (int m = 1; m <= 12; m++) {
                        long w = wajib[m - 1];
                        long d = dauk[m - 1];
                        totalWajib += w;
                        totalWajibDauk += (w + d);
                        if (w > 0) {
                            statuses[m - 1] = MonthPayStatus.PAID;
                            paidCount++;
                        } else if (m >= startMonth && m <= safeRef) {
                            statuses[m - 1] = MonthPayStatus.UNPAID;
                            unpaidCount++;
                        } else {
                            statuses[m - 1] = MonthPayStatus.NOT_DUE;
                        }
                    }

                    boolean unpaidInRef = statuses[safeRef - 1] == MonthPayStatus.UNPAID;
                    String hp = rs.getString("no_hp");
                    return new KontrolWajibRow(
                            rs.getInt("urut"),
                            rs.getInt("no_anggota"),
                            rs.getString("nama"),
                            hp == null ? "" : hp,
                            wajib,
                            dauk,
                            statuses,
                            paidCount,
                            unpaidCount,
                            unpaidInRef,
                            Money.of(totalWajib),
                            Money.of(totalWajibDauk),
                            Money.of(unpaidCount * safeRate)
                    );
                })
                .list();
    }

    public List<KontrolHutangRow> getKontrolHutang(int fiscalYear, int refMonth, boolean includeLunas) {
        int safeRef = Math.max(1, Math.min(12, refMonth));
        LocalDate endOfRefMonth = LocalDate.of(fiscalYear, safeRef, 1)
                .withDayOfMonth(LocalDate.of(fiscalYear, safeRef, 1).lengthOfMonth());

        Map<Long, long[]> pokokByLoan = new HashMap<>();
        Map<Long, long[]> bungaByLoan = new HashMap<>();
        jdbc.sql("""
                SELECT loan_id, period_month,
                       COALESCE(SUM(bayar_pokok), 0) AS p_amt,
                       COALESCE(SUM(bayar_bunga), 0) AS b_amt
                FROM loan_payments
                WHERE fiscal_year = :fy AND status = 'POSTED'
                GROUP BY loan_id, period_month
                """)
                .param("fy", fiscalYear)
                .query((rs, rowNum) -> {
                    long lid = rs.getLong("loan_id");
                    int pm = rs.getInt("period_month");
                    if (pm >= 1 && pm <= 12) {
                        pokokByLoan.computeIfAbsent(lid, k -> new long[12])[pm - 1] += rs.getLong("p_amt");
                        bungaByLoan.computeIfAbsent(lid, k -> new long[12])[pm - 1] += rs.getLong("b_amt");
                    }
                    return null;
                })
                .list();

        String statusSql = includeLunas ? "l.status IN ('BERJALAN','LUNAS')" : "l.status = 'BERJALAN'";
        List<Map<String, Object>> raw = jdbc.sql("""
                SELECT l.id, l.no_pk, COALESCE(m.no_urut, m.no_anggota) AS urut, m.no_anggota, m.nama, m.no_hp,
                       l.loan_type, l.tgl_realisasi, l.tenor_bulan, l.pokok_awal, l.atb_bulanan, l.sisa_pokok, l.status
                FROM loans l
                JOIN members m ON m.id = l.member_id
                WHERE\s""" + statusSql + " ORDER BY COALESCE(m.no_urut, m.no_anggota) ASC, m.no_anggota ASC, l.id ASC")
                .query().listOfRows();

        List<KontrolHutangRow> result = new ArrayList<>(raw.size());
        for (Map<String, Object> row : raw) {
            String tglStr = row.get("tgl_realisasi") == null ? null : String.valueOf(row.get("tgl_realisasi"));
            LocalDate tglRealisasi = (tglStr == null || tglStr.isBlank()) ? null : parseDateSafe(tglStr);
            if (tglRealisasi != null && tglRealisasi.getYear() > fiscalYear) {
                continue;
            }

            long lid = ((Number) row.get("id")).longValue();
            String loanStatus = String.valueOf(row.get("status"));
            boolean isLunas = "LUNAS".equals(loanStatus);
            int tenor = ((Number) row.get("tenor_bulan")).intValue();

            long[] pokok = pokokByLoan.getOrDefault(lid, new long[12]);
            long[] bunga = bungaByLoan.getOrDefault(lid, new long[12]);
            long[] total = new long[12];
            int lastPaidMonth = 0;
            long totalSetahun = 0L;
            for (int m = 1; m <= 12; m++) {
                total[m - 1] = pokok[m - 1] + bunga[m - 1];
                totalSetahun += total[m - 1];
                if (total[m - 1] > 0) {
                    lastPaidMonth = m;
                }
            }

            int startMonth = 1;
            if (tglRealisasi != null && tglRealisasi.getYear() == fiscalYear) {
                startMonth = tglRealisasi.getMonthValue() + 1;
            }

            MonthPayStatus[] statuses = new MonthPayStatus[12];
            int paidCount = 0;
            int unpaidCount = 0;
            for (int m = 1; m <= 12; m++) {
                if (total[m - 1] > 0) {
                    statuses[m - 1] = MonthPayStatus.PAID;
                    paidCount++;
                } else if (isLunas && m > lastPaidMonth) {
                    statuses[m - 1] = MonthPayStatus.SETTLED;
                } else if (m >= startMonth && m <= safeRef) {
                    statuses[m - 1] = MonthPayStatus.UNPAID;
                    unpaidCount++;
                } else {
                    statuses[m - 1] = MonthPayStatus.NOT_DUE;
                }
            }

            boolean unpaidInRef = statuses[safeRef - 1] == MonthPayStatus.UNPAID;
            boolean pastMaturity = !isLunas && tglRealisasi != null && tenor > 0
                    && !tglRealisasi.plusMonths(tenor).isAfter(endOfRefMonth);

            String hp = row.get("no_hp") == null ? "" : String.valueOf(row.get("no_hp"));
            result.add(new KontrolHutangRow(
                    lid,
                    String.valueOf(row.get("no_pk")),
                    ((Number) row.get("urut")).intValue(),
                    ((Number) row.get("no_anggota")).intValue(),
                    String.valueOf(row.get("nama")),
                    hp,
                    String.valueOf(row.get("loan_type")),
                    tglRealisasi,
                    tenor,
                    Money.of(((Number) row.get("pokok_awal")).longValue()),
                    Money.of(((Number) row.get("atb_bulanan")).longValue()),
                    Money.of(((Number) row.get("sisa_pokok")).longValue()),
                    loanStatus,
                    pokok,
                    bunga,
                    total,
                    statuses,
                    paidCount,
                    unpaidCount,
                    unpaidInRef,
                    pastMaturity,
                    Money.of(totalSetahun)
            ));
        }
        return result;
    }

    public UnpaidCounts getUnpaidCounts(int fiscalYear, int refMonth) {
        List<KontrolWajibRow> wajib = getKontrolWajib(fiscalYear, refMonth, 0L);
        int wRef = 0;
        int wAny = 0;
        for (KontrolWajibRow r : wajib) {
            if (r.unpaidInRefMonth()) wRef++;
            if (r.unpaidMonthsCount() > 0) wAny++;
        }

        List<KontrolHutangRow> hutang = getKontrolHutang(fiscalYear, refMonth, false);
        int hRef = 0;
        int hAny = 0;
        for (KontrolHutangRow r : hutang) {
            if (r.unpaidInRefMonth()) hRef++;
            if (r.unpaidMonthsCount() > 0) hAny++;
        }

        return new UnpaidCounts(wajib.size(), wRef, wAny, hutang.size(), hRef, hAny);
    }

    // ==================== MONITOR TRANSAKSI (SEKRETARIS / PENGAWAS) ====================

    public PageResult<TransactionMonitorRow> searchTransactions(
            int fiscalYear, Integer month, String typeGroup, String statusFilter, String query, int page, int pageSize
    ) {
        List<TransactionMonitorRow> filtered = listAllFilteredTransactions(fiscalYear, month, typeGroup, statusFilter, query);
        int safePageSize = Math.max(1, pageSize);
        int safePage = Math.max(1, page);
        int total = filtered.size();
        int from = Math.min(total, (safePage - 1) * safePageSize);
        int to = Math.min(total, from + safePageSize);
        return new PageResult<>(filtered.subList(from, to), safePage, safePageSize, total);
    }

    public List<TransactionMonitorRow> listAllFilteredTransactions(
            int fiscalYear, Integer month, String typeGroup, String statusFilter, String query
    ) {
        List<Map<String, Object>> rows = jdbc.sql("""
                SELECT j.id, j.voucher_no, j.entry_date, j.journal_type, j.description,
                       j.status, j.created_by, j.created_at, j.reversal_reason,
                       COALESCE(agg.total_dr, 0) AS total_nominal,
                       agg.member_name
                FROM journals j
                LEFT JOIN (
                    SELECT jl.journal_id,
                           SUM(jl.debit) AS total_dr,
                           MIN(m.nama) AS member_name
                    FROM journal_lines jl
                    LEFT JOIN members m ON m.id = jl.member_id
                    GROUP BY jl.journal_id
                ) agg ON agg.journal_id = j.id
                WHERE j.fiscal_year = :fy
                ORDER BY j.entry_date DESC, j.id DESC
                """)
                .param("fy", fiscalYear)
                .query().listOfRows();

        String group = (typeGroup == null || typeGroup.isBlank()) ? "SEMUA" : typeGroup.trim();
        String status = (statusFilter == null || statusFilter.isBlank()) ? "SEMUA" : statusFilter.trim();
        String q = (query == null) ? "" : query.trim().toLowerCase(Locale.ROOT);
        String monthPrefix = (month != null && month >= 1 && month <= 12)
                ? String.format("%04d-%02d-", fiscalYear, month)
                : null;

        List<TransactionMonitorRow> result = new ArrayList<>();
        for (Map<String, Object> r : rows) {
            String dateStr = r.get("entry_date") == null ? "" : String.valueOf(r.get("entry_date"));
            if (monthPrefix != null && !dateStr.startsWith(monthPrefix)) {
                continue;
            }
            String jType = r.get("journal_type") == null ? "" : String.valueOf(r.get("journal_type"));
            if (!matchesTypeGroup(jType, group)) {
                continue;
            }
            String st = r.get("status") == null ? "" : String.valueOf(r.get("status"));
            if (!"SEMUA".equals(status) && !status.equalsIgnoreCase(st)) {
                continue;
            }
            String voucher = r.get("voucher_no") == null ? "" : String.valueOf(r.get("voucher_no"));
            String desc = r.get("description") == null ? "" : String.valueOf(r.get("description"));
            String actor = r.get("created_by") == null ? "" : String.valueOf(r.get("created_by"));
            String createdAt = r.get("created_at") == null ? "" : String.valueOf(r.get("created_at"));
            String reason = r.get("reversal_reason") == null ? "" : String.valueOf(r.get("reversal_reason"));
            String memberName = r.get("member_name") == null ? "" : String.valueOf(r.get("member_name"));

            if (!q.isEmpty()) {
                boolean match = voucher.toLowerCase(Locale.ROOT).contains(q)
                        || desc.toLowerCase(Locale.ROOT).contains(q)
                        || actor.toLowerCase(Locale.ROOT).contains(q)
                        || memberName.toLowerCase(Locale.ROOT).contains(q)
                        || jType.toLowerCase(Locale.ROOT).contains(q);
                if (!match) continue;
            }

            result.add(new TransactionMonitorRow(
                    ((Number) r.get("id")).longValue(),
                    voucher,
                    parseDateSafe(dateStr),
                    jType,
                    desc,
                    st,
                    actor,
                    createdAt,
                    reason,
                    Money.of(((Number) r.get("total_nominal")).longValue()),
                    memberName
            ));
        }
        return result;
    }

    public List<JournalLineDetail> getJournalDetailLines(Long journalId) {
        if (journalId == null) return List.of();
        return jdbc.sql("""
                SELECT jl.account_code, a.name AS account_name, jl.debit, jl.credit,
                       m.nama AS member_name, jl.memo
                FROM journal_lines jl
                JOIN accounts a ON a.code = jl.account_code
                LEFT JOIN members m ON m.id = jl.member_id
                WHERE jl.journal_id = :jid
                ORDER BY jl.id ASC
                """)
                .param("jid", journalId)
                .query((rs, rowNum) -> new JournalLineDetail(
                        rs.getString("account_code"),
                        rs.getString("account_name"),
                        Money.of(rs.getLong("debit")),
                        Money.of(rs.getLong("credit")),
                        rs.getString("member_name") == null ? "" : rs.getString("member_name"),
                        rs.getString("memo") == null ? "" : rs.getString("memo")
                ))
                .list();
    }

    public static String friendlyJournalType(String raw) {
        if (raw == null) return "-";
        return switch (raw) {
            case "LOKET_COLLECTION" -> "Loket (Iuran/Angs.)";
            case "SAVINGS_DEPOSIT" -> "Setor Simpanan";
            case "LOAN_PAYMENT" -> "Angsuran Pinjaman";
            case "LOAN_DISBURSEMENT" -> "Pencairan Pinjaman";
            case "LOAN_TOPUP" -> "Top-Up Pinjaman";
            case "KOMPARADOR_RECEIPT" -> "Terima Modal P3";
            case "KOMPARADOR_PAYMENT" -> "Bayar Modal P3";
            case "BANK_TRANSFER" -> "Mutasi Kas/Bank";
            case "EXPENSE" -> "Biaya Operasional";
            case "FUND_DISBURSEMENT" -> "Pencairan Pos Dana";
            case "MEMBER_JOIN" -> "Anggota Masuk";
            case "MEMBER_RESIGN" -> "Anggota Keluar";
            case "MEMBER_DEATH_CLAIM" -> "Klaim Duka / APJAK";
            case "SUKARELA_WITHDRAW" -> "Tarik Sukarela";
            case "OPENING_BALANCE" -> "Saldo Awal";
            case "REVERSAL" -> "Jurnal Pembalik";
            case "SHU_CLOSING" -> "Tutup Buku SHU";
            default -> raw;
        };
    }

    private static boolean matchesTypeGroup(String jType, String group) {
        if ("SEMUA".equals(group)) return !"OPENING_BALANCE".equals(jType);
        return switch (group) {
            case "LOKET" -> "LOKET_COLLECTION".equals(jType) || "SAVINGS_DEPOSIT".equals(jType) || "LOAN_PAYMENT".equals(jType);
            case "PINJAMAN" -> "LOAN_DISBURSEMENT".equals(jType) || "LOAN_TOPUP".equals(jType);
            case "KOMPARADOR" -> "KOMPARADOR_RECEIPT".equals(jType) || "KOMPARADOR_PAYMENT".equals(jType);
            case "KAS_BANK" -> "BANK_TRANSFER".equals(jType) || "EXPENSE".equals(jType) || "FUND_DISBURSEMENT".equals(jType);
            case "ANGGOTA" -> "MEMBER_JOIN".equals(jType) || "MEMBER_RESIGN".equals(jType)
                    || "MEMBER_DEATH_CLAIM".equals(jType) || "SUKARELA_WITHDRAW".equals(jType);
            case "SALDO_AWAL" -> "OPENING_BALANCE".equals(jType);
            case "LAINNYA" -> "REVERSAL".equals(jType) || "SHU_CLOSING".equals(jType);
            default -> true;
        };
    }

    private static LocalDate parseDateSafe(String raw) {
        if (raw == null || raw.isBlank()) return null;
        try {
            return LocalDate.parse(raw.length() > 10 ? raw.substring(0, 10) : raw);
        } catch (Exception e) {
            return null;
        }
    }
}
