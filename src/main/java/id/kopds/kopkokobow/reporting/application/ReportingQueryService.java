package id.kopds.kopkokobow.reporting.application;

import id.kopds.kopkokobow.accounting.domain.AccountCode;
import id.kopds.kopkokobow.reporting.domain.AccountLedgerItem;
import id.kopds.kopkokobow.reporting.domain.KontrolIuranRow;
import id.kopds.kopkokobow.reporting.domain.NominatifSimpananRow;
import id.kopds.kopkokobow.reporting.domain.NominatifUtangRow;
import id.kopds.kopkokobow.reporting.domain.TabelarisRow;
import id.kopds.kopkokobow.shared.domain.Money;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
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
}
