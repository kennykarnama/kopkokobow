package id.kopds.kopkokobow.reporting.application;

import id.kopds.kopkokobow.accounting.application.PeriodLockGuard;
import id.kopds.kopkokobow.accounting.domain.AccountCode;
import id.kopds.kopkokobow.reporting.domain.AccountLedgerItem;
import id.kopds.kopkokobow.reporting.domain.BuktiPenerimaanKasRow;
import id.kopds.kopkokobow.reporting.domain.DaftarPeminjamRow;
import id.kopds.kopkokobow.reporting.domain.KasPeriodeSummary;
import id.kopds.kopkokobow.reporting.domain.KasPeriodeSummary.CategoryLine;
import id.kopds.kopkokobow.reporting.domain.KontrolHutangRow;
import id.kopds.kopkokobow.reporting.infrastructure.PoiExcelReportWriter;
import id.kopds.kopkokobow.reporting.domain.KontrolIuranRow;
import id.kopds.kopkokobow.reporting.domain.KontrolWajibRow;
import id.kopds.kopkokobow.reporting.domain.LaporanPosisiKeuanganSnapshot;
import id.kopds.kopkokobow.reporting.domain.LaporanPosisiKeuanganSnapshot.LpkRow;
import id.kopds.kopkokobow.reporting.domain.MonthPayStatus;
import id.kopds.kopkokobow.reporting.domain.MonthlyAttachmentItem;
import id.kopds.kopkokobow.reporting.domain.NeracaLajurReport;
import id.kopds.kopkokobow.reporting.domain.NeracaLajurReport.NeracaLajurRow;
import id.kopds.kopkokobow.reporting.domain.NominatifKomparadorRow;
import id.kopds.kopkokobow.reporting.domain.NominatifSimpananRow;
import id.kopds.kopkokobow.reporting.domain.NominatifUtangRow;
import id.kopds.kopkokobow.reporting.domain.TabelarisRow;
import id.kopds.kopkokobow.reporting.domain.TransactionMonitorRow;
import id.kopds.kopkokobow.reporting.domain.TransactionMonitorRow.JournalLineDetail;
import id.kopds.kopkokobow.shared.domain.DomainException;
import id.kopds.kopkokobow.shared.domain.Money;
import id.kopds.kopkokobow.shared.domain.PageResult;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.Map;

@Service
public class ReportingQueryService {

    private final JdbcClient jdbc;
    private final PeriodLockGuard periodLockGuard;

    public ReportingQueryService(JdbcClient jdbc, PeriodLockGuard periodLockGuard) {
        this.jdbc = jdbc;
        this.periodLockGuard = periodLockGuard;
    }

    public List<Integer> listFiscalYears() {
        List<Integer> years = jdbc.sql("SELECT fiscal_year FROM fiscal_years ORDER BY fiscal_year DESC")
                .query(Integer.class)
                .list();
        return years.isEmpty() ? List.of(2026) : years;
    }

    private static final String[] MONTHS_FULL = {
            "Januari", "Februari", "Maret", "April", "Mei", "Juni",
            "Juli", "Agustus", "September", "Oktober", "November", "Desember"
    };

    public record TabelarisTotals(Money cashTotal, Map<String, Money> colTotals) {
        public static final TabelarisTotals ZERO = new TabelarisTotals(Money.ZERO, Map.of());

        public Money amountFor(String accountCode) {
            return colTotals.getOrDefault(accountCode, Money.ZERO);
        }
    }

    public List<TabelarisRow> getTabelarisKasMasuk(int fiscalYear, Integer month) {
        if (month != null && month >= 1 && month <= 12) {
            return buildGroupedKasMasukMonth(fiscalYear, month);
        }
        List<TabelarisRow> all = new ArrayList<>();
        for (int m = 1; m <= 12; m++) {
            List<TabelarisRow> monthRows = buildGroupedKasMasukMonth(fiscalYear, m);
            if (!monthRows.isEmpty()) {
                all.add(TabelarisRow.monthHeader(MONTHS_FULL[m - 1] + " " + fiscalYear, LocalDate.of(fiscalYear, m, 1)));
                all.addAll(monthRows);
            }
        }
        return all;
    }

    public List<TabelarisRow> getTabelarisKasKeluar(int fiscalYear, Integer month) {
        if (month != null && month >= 1 && month <= 12) {
            return buildGroupedKasKeluarMonth(fiscalYear, month);
        }
        List<TabelarisRow> all = new ArrayList<>();
        for (int m = 1; m <= 12; m++) {
            List<TabelarisRow> monthRows = buildGroupedKasKeluarMonth(fiscalYear, m);
            if (!monthRows.isEmpty()) {
                all.add(TabelarisRow.monthHeader(MONTHS_FULL[m - 1] + " " + fiscalYear, LocalDate.of(fiscalYear, m, 1)));
                all.addAll(monthRows);
            }
        }
        return all;
    }

    public TabelarisTotals getTabelarisPriorTotals(int fiscalYear, int month, boolean isMasuk) {
        if (month <= 1) {
            return TabelarisTotals.ZERO;
        }
        LocalDate fyStart = LocalDate.of(fiscalYear, 1, 1);
        LocalDate monthStart = LocalDate.of(fiscalYear, month, 1);
        String lineSideCol = isMasuk ? "jl.credit" : "jl.debit";
        String cashOp = isMasuk ? "cl.debit > 0" : "cl.credit > 0";

        Map<String, Money> colSums = new LinkedHashMap<>();
        long[] cashSum = {0L};
        String sql = """
                SELECT jl.account_code, COALESCE(SUM(%s), 0) AS amt
                FROM journals j
                JOIN journal_lines jl ON jl.journal_id = j.id
                WHERE j.fiscal_year = :fy
                  AND j.status = 'POSTED'
                  AND j.journal_type NOT IN ('OPENING_BALANCE', 'REVERSAL')
                  AND j.entry_date >= :fyStart
                  AND j.entry_date < :monthStart
                  AND %s > 0
                  AND jl.account_code <> '1101'
                  AND (
                        (j.journal_type <> 'BANK_TRANSFER' AND EXISTS (
                            SELECT 1 FROM journal_lines cl
                            WHERE cl.journal_id = j.id AND cl.account_code IN ('1101','1102') AND %s
                        ))
                        OR (j.journal_type = 'BANK_TRANSFER' AND EXISTS (
                            SELECT 1 FROM journal_lines cl
                            WHERE cl.journal_id = j.id AND cl.account_code = '1101' AND %s
                        ))
                  )
                GROUP BY jl.account_code
                ORDER BY jl.account_code ASC
                """.formatted(lineSideCol, lineSideCol, cashOp, cashOp);

        jdbc.sql(sql)
                .param("fy", fiscalYear)
                .param("fyStart", fyStart.toString())
                .param("monthStart", monthStart.toString())
                .query((rs, rowNum) -> {
                    String code = rs.getString("account_code");
                    long amt = rs.getLong("amt");
                    if (amt > 0L) {
                        colSums.put(code, Money.of(amt));
                        cashSum[0] += amt;
                    }
                    return null;
                })
                .list();

        return new TabelarisTotals(Money.of(cashSum[0]), colSums);
    }

    public static String defaultNoKas(int month, boolean isMasuk) {
        return String.valueOf(isMasuk ? (month * 2 - 1) : (month * 2));
    }

    private static String noKasSettingKey(int fiscalYear, int month, boolean isMasuk) {
        return "tabelaris.no_kas." + (isMasuk ? "M" : "K") + "." + fiscalYear + "." + String.format("%02d", month);
    }

    public String getEffectiveNoKas(int fiscalYear, int month, boolean isMasuk) {
        String key = noKasSettingKey(fiscalYear, month, isMasuk);
        List<String> found = jdbc.sql("SELECT setting_value FROM app_settings WHERE setting_key = :key")
                .param("key", key)
                .query(String.class)
                .list();
        if (!found.isEmpty() && found.getFirst() != null && !found.getFirst().isBlank()) {
            return found.getFirst().trim();
        }
        return defaultNoKas(month, isMasuk);
    }

    public boolean hasNoKasOverride(int fiscalYear, int month, boolean isMasuk) {
        String key = noKasSettingKey(fiscalYear, month, isMasuk);
        List<String> found = jdbc.sql("SELECT setting_value FROM app_settings WHERE setting_key = :key")
                .param("key", key)
                .query(String.class)
                .list();
        return !found.isEmpty() && found.getFirst() != null && !found.getFirst().isBlank();
    }

    public void saveNoKasOverride(int fiscalYear, int month, boolean isMasuk, String customValue) {
        if (month < 1 || month > 12) {
            throw new DomainException("Bulan No. Kas harus antara 1 sampai 12.");
        }
        periodLockGuard.assertWritable(fiscalYear, month);
        String key = noKasSettingKey(fiscalYear, month, isMasuk);
        String trimmed = customValue == null ? "" : customValue.trim();
        String defVal = defaultNoKas(month, isMasuk);
        if (trimmed.isEmpty() || trimmed.equals(defVal)) {
            jdbc.sql("DELETE FROM app_settings WHERE setting_key = :key")
                    .param("key", key)
                    .update();
            return;
        }
        if (trimmed.length() > 24) {
            throw new DomainException("No. Kas maksimal 24 karakter.");
        }
        String now = Instant.now().toString();
        int updated = jdbc.sql("""
                UPDATE app_settings
                SET setting_value = :val, updated_at = :now
                WHERE setting_key = :key
                """)
                .param("val", trimmed)
                .param("now", now)
                .param("key", key)
                .update();
        if (updated == 0) {
            String desc = "Override No. Kas (" + (isMasuk ? "Masuk" : "Keluar") + ") "
                    + MONTHS_FULL[month - 1] + " " + fiscalYear;
            jdbc.sql("""
                    INSERT INTO app_settings (setting_key, setting_value, category, description, updated_at)
                    VALUES (:key, :val, 'TABELARIS', :desc, :now)
                    """)
                    .param("key", key)
                    .param("val", trimmed)
                    .param("desc", desc)
                    .param("now", now)
                    .update();
        }
    }

    private List<TabelarisRow> buildGroupedKasMasukMonth(int fiscalYear, int month) {
        LocalDate start = LocalDate.of(fiscalYear, month, 1);
        LocalDate monthEnd = start.withDayOfMonth(start.lengthOfMonth());
        String noKasM = getEffectiveNoKas(fiscalYear, month, true);

        // Single bulk JOIN query: eliminates N+1 round-trips on CockroachDB Cloud
        List<Map<String, Object>> joined = jdbc.sql("""
                SELECT j.id AS jid, j.journal_type, j.description, j.reference_type, j.reference_id,
                       jl.account_code, jl.credit, jl.member_id, m.nama AS member_name
                FROM journals j
                JOIN journal_lines jl ON jl.journal_id = j.id AND jl.credit > 0
                LEFT JOIN members m ON m.id = jl.member_id
                WHERE j.fiscal_year = :fy
                  AND j.status = 'POSTED'
                  AND j.journal_type NOT IN ('OPENING_BALANCE', 'REVERSAL')
                  AND j.entry_date >= :startDate
                  AND j.entry_date <= :endDate
                  AND (
                        (j.journal_type <> 'BANK_TRANSFER' AND EXISTS (
                            SELECT 1 FROM journal_lines cl
                            WHERE cl.journal_id = j.id AND cl.account_code IN ('1101','1102') AND cl.debit > 0
                        ))
                        OR (j.journal_type = 'BANK_TRANSFER' AND EXISTS (
                            SELECT 1 FROM journal_lines cl
                            WHERE cl.journal_id = j.id AND cl.account_code = '1101' AND cl.debit > 0
                        ))
                  )
                ORDER BY j.entry_date ASC, j.id ASC, jl.id ASC
                """)
                .param("fy", fiscalYear)
                .param("startDate", start.toString())
                .param("endDate", monthEnd.toString())
                .query().listOfRows();

        if (joined.isEmpty()) {
            return List.of();
        }

        record JournalMeta(Long id, String journalType, String description, String refType, String refId,
                           List<Map<String, Object>> lines) {}
        Map<Long, JournalMeta> byJournal = new LinkedHashMap<>();
        boolean needsKomparador = false;
        for (Map<String, Object> row : joined) {
            Long jid = ((Number) row.get("jid")).longValue();
            if ("2102".equals(String.valueOf(row.get("account_code")))) needsKomparador = true;
            JournalMeta jm = byJournal.computeIfAbsent(jid, k -> new JournalMeta(
                    jid,
                    row.get("journal_type") == null ? "" : String.valueOf(row.get("journal_type")),
                    row.get("description") == null ? "" : String.valueOf(row.get("description")),
                    row.get("reference_type") == null ? "" : String.valueOf(row.get("reference_type")),
                    row.get("reference_id") == null ? "" : String.valueOf(row.get("reference_id")),
                    new ArrayList<>()
            ));
            jm.lines().add(row);
        }

        Map<String, String> lenderByTranche = new HashMap<>();
        if (needsKomparador) {
            jdbc.sql("""
                    SELECT t.kode_tranche, l.nama
                    FROM komparador_tranches t
                    JOIN komparador_lenders l ON l.id = t.lender_id
                    """)
                    .query((rs, rowNum) -> {
                        lenderByTranche.put(rs.getString("kode_tranche"), rs.getString("nama"));
                        return null;
                    })
                    .list();
        }

        long sumPokok = 0L;
        long sumBunga = 0L;
        long sumSimpPokok = 0L;
        long sumSimpWajib = 0L;
        long sumApjak = 0L;
        long sumSukarelaLoket = 0L;

        record LoanDeductEntry(Long journalId, String borrowerName, long swk, long adm, long crppu, long sukarela) {}
        record KomparadorEntry(Long journalId, String lenderName, long amount) {}
        record BankEntry(Long journalId, String label, long amount) {}
        record MiscEntry(Long journalId, String journalType, String description, long total, Map<String, Money> cols) {}

        List<LoanDeductEntry> loanDeducts = new ArrayList<>();
        List<KomparadorEntry> komparadors = new ArrayList<>();
        List<BankEntry> bankWithdrawals = new ArrayList<>();
        List<MiscEntry> miscEntries = new ArrayList<>();

        for (JournalMeta jm : byJournal.values()) {
            Long jid = jm.id();
            String jType = jm.journalType();
            String desc = jm.description();
            String refType = jm.refType();
            String refId = jm.refId();
            List<Map<String, Object>> lines = jm.lines();

            long swk = 0L, adm = 0L, crppu = 0L, loanSukarela = 0L;
            long kompAmt = 0L;
            long bankAmt = 0L;
            long miscTotal = 0L;
            Map<String, Money> miscCols = new LinkedHashMap<>();
            String memberNameFromLine = null;

            for (Map<String, Object> line : lines) {
                String code = String.valueOf(line.get("account_code"));
                long cr = ((Number) line.get("credit")).longValue();
                if (cr <= 0) continue;
                if (memberNameFromLine == null && line.get("member_name") != null) {
                    String mn = String.valueOf(line.get("member_name")).trim();
                    if (!mn.isEmpty()) memberNameFromLine = mn;
                }
                if (AccountCode.KAS_TUNAI.code().equals(code)) {
                    continue;
                }
                switch (code) {
                    case "1201" -> sumPokok += cr;
                    case "4101" -> sumBunga += cr;
                    case "3101" -> sumSimpPokok += cr;
                    case "3102" -> sumSimpWajib += cr;
                    case "2201" -> sumApjak += cr;
                    case "2101" -> {
                        if ("LOAN_DEDUCTION".equals(jType)) loanSukarela += cr;
                        else sumSukarelaLoket += cr;
                    }
                    case "3103" -> swk += cr;
                    case "4102" -> adm += cr;
                    case "2202" -> crppu += cr;
                    case "2102" -> kompAmt += cr;
                    case "1102" -> {
                        if ("BANK_TRANSFER".equals(jType)) {
                            bankAmt += cr;
                        } else {
                            miscTotal += cr;
                            miscCols.merge(code, Money.of(cr), Money::plus);
                        }
                    }
                    default -> {
                        miscTotal += cr;
                        miscCols.merge(code, Money.of(cr), Money::plus);
                    }
                }
            }

            if (swk > 0 || adm > 0 || crppu > 0 || loanSukarela > 0) {
                String borrower = resolveBorrowerName(memberNameFromLine, refType, refId, desc);
                loanDeducts.add(new LoanDeductEntry(jid, borrower, swk, adm, crppu, loanSukarela));
            }
            if (kompAmt > 0) {
                String lender = resolveLenderName(lenderByTranche, refType, refId, desc);
                komparadors.add(new KomparadorEntry(jid, lender, kompAmt));
            }
            if (bankAmt > 0) {
                String label = formatBankWithdrawalLabel(desc);
                bankWithdrawals.add(new BankEntry(jid, label, bankAmt));
            }
            if (miscTotal > 0) {
                miscEntries.add(new MiscEntry(jid, jType, desc, miscTotal, miscCols));
            }
        }

        List<TabelarisRow> out = new ArrayList<>();
        int groupNo = 1;

        boolean hasGroup1 = (sumPokok + sumBunga + sumSimpPokok + sumSimpWajib + sumApjak + sumSukarelaLoket) > 0;
        if (hasGroup1) {
            out.add(TabelarisRow.groupHeader(groupNo++, "Diterima pembayaran", monthEnd));
            out.add(TabelarisRow.item(null, null, noKasM, monthEnd, "LOKET_SUMMARY", "Pokok hutang anggota",
                    Money.of(sumPokok), mapIfPositive("1201", sumPokok)));
            out.add(TabelarisRow.item(null, null, noKasM, monthEnd, "LOKET_SUMMARY", "Bunga pinjaman",
                    Money.of(sumBunga), mapIfPositive("4101", sumBunga)));
            out.add(TabelarisRow.item(null, null, noKasM, monthEnd, "LOKET_SUMMARY", "Simpanan pokok",
                    Money.of(sumSimpPokok), mapIfPositive("3101", sumSimpPokok)));
            out.add(TabelarisRow.item(null, null, noKasM, monthEnd, "LOKET_SUMMARY", "Simpanan Wajib",
                    Money.of(sumSimpWajib), mapIfPositive("3102", sumSimpWajib)));
            out.add(TabelarisRow.item(null, null, noKasM, monthEnd, "LOKET_SUMMARY", "APJAK",
                    Money.of(sumApjak), mapIfPositive("2201", sumApjak)));
            if (sumSukarelaLoket > 0) {
                out.add(TabelarisRow.item(null, null, noKasM, monthEnd, "LOKET_SUMMARY", "Simpanan sukarela",
                        Money.of(sumSukarelaLoket), mapIfPositive("2101", sumSukarelaLoket)));
            }
        }

        if (!loanDeducts.isEmpty()) {
            out.add(TabelarisRow.groupHeader(groupNo++, "Diterima pembayaran simpanan", monthEnd));
            out.add(TabelarisRow.subHeader("atas nama:", monthEnd));
            for (LoanDeductEntry ld : loanDeducts) {
                out.add(TabelarisRow.subHeader(ld.borrowerName(), monthEnd));
                out.add(TabelarisRow.item(null, ld.journalId(), noKasM, monthEnd, "LOAN_DEDUCTION", "SWK",
                        Money.of(ld.swk()), mapIfPositive("3103", ld.swk())));
                out.add(TabelarisRow.item(null, ld.journalId(), noKasM, monthEnd, "LOAN_DEDUCTION", "Administrasi pinjam",
                        Money.of(ld.adm()), mapIfPositive("4102", ld.adm())));
                out.add(TabelarisRow.item(null, ld.journalId(), noKasM, monthEnd, "LOAN_DEDUCTION", "CRPPU",
                        Money.of(ld.crppu()), mapIfPositive("2202", ld.crppu())));
                if (ld.sukarela() > 0) {
                    out.add(TabelarisRow.item(null, ld.journalId(), noKasM, monthEnd, "LOAN_DEDUCTION", "Simpanan sukarela",
                            Money.of(ld.sukarela()), mapIfPositive("2101", ld.sukarela())));
                }
            }
        }

        if (!komparadors.isEmpty()) {
            out.add(TabelarisRow.groupHeader(groupNo++, "Diterima modal dari Komparador", monthEnd));
            for (KomparadorEntry k : komparadors) {
                out.add(TabelarisRow.item(null, k.journalId(), noKasM, monthEnd, "KOMPARADOR_RECEIPT", k.lenderName(),
                        Money.of(k.amount()), mapIfPositive("2102", k.amount())));
            }
        }

        for (BankEntry b : bankWithdrawals) {
            out.add(TabelarisRow.item(groupNo++, b.journalId(), noKasM, monthEnd, "BANK_TRANSFER", b.label(),
                    Money.of(b.amount()), mapIfPositive("1102", b.amount())));
        }

        for (MiscEntry me : miscEntries) {
            out.add(TabelarisRow.item(groupNo++, me.journalId(), noKasM, monthEnd, me.journalType(), me.description(),
                    Money.of(me.total()), me.cols()));
        }

        return out;
    }

    private static Map<String, Money> mapIfPositive(String accountCode, long amount) {
        return amount > 0 ? Map.of(accountCode, Money.of(amount)) : Map.of();
    }

    private String resolveBorrowerName(String memberNameFromLine, String refType, String refId, String desc) {
        if (memberNameFromLine != null && !memberNameFromLine.isBlank()) {
            return memberNameFromLine;
        }
        if ("LOAN".equalsIgnoreCase(refType) && refId != null && !refId.isBlank()) {
            try {
                long loanId = Long.parseLong(refId.trim());
                List<String> names = jdbc.sql("""
                        SELECT m.nama FROM loans l JOIN members m ON m.id = l.member_id WHERE l.id = :lid
                        """)
                        .param("lid", loanId)
                        .query(String.class)
                        .list();
                if (!names.isEmpty() && names.getFirst() != null && !names.getFirst().isBlank()) {
                    return names.getFirst().trim();
                }
            } catch (NumberFormatException ignored) {
                // fallback below
            }
        }
        int dashIdx = desc.indexOf("— ");
        if (dashIdx >= 0) {
            String tail = desc.substring(dashIdx + 2).trim();
            if (tail.startsWith("#")) {
                int sp = tail.indexOf(' ');
                if (sp >= 0 && sp + 1 < tail.length()) {
                    tail = tail.substring(sp + 1).trim();
                }
            }
            if (!tail.isEmpty()) return tail;
        }
        return desc;
    }

    private static String resolveLenderName(Map<String, String> lenderByTranche, String refType, String refId, String desc) {
        if ("KOMPARADOR".equalsIgnoreCase(refType) && refId != null && !refId.isBlank()) {
            String found = lenderByTranche.get(refId.trim());
            if (found != null && !found.isBlank()) {
                return found.trim();
            }
        }
        String cleaned = desc;
        int dashIdx = cleaned.indexOf("— ");
        if (dashIdx >= 0) {
            cleaned = cleaned.substring(dashIdx + 2).trim();
        }
        int parenIdx = cleaned.lastIndexOf(" (");
        if (parenIdx > 0 && cleaned.endsWith(")")) {
            cleaned = cleaned.substring(0, parenIdx).trim();
        }
        return cleaned.isEmpty() ? desc : cleaned;
    }

    private static String formatBankWithdrawalLabel(String desc) {
        String base = "Diterima uang dari Bank BRI";
        if (desc == null || desc.isBlank()) return base;
        String trimmed = desc.trim();
        String lower = trimmed.toLowerCase(Locale.ROOT);
        if (lower.startsWith("tarik dari bank") || lower.startsWith("tarik tunai dari bank")
                || lower.equalsIgnoreCase(base)) {
            return base;
        }
        return base + " (" + trimmed + ")";
    }

    private List<TabelarisRow> buildGroupedKasKeluarMonth(int fiscalYear, int month) {
        LocalDate start = LocalDate.of(fiscalYear, month, 1);
        LocalDate monthEnd = start.withDayOfMonth(start.lengthOfMonth());
        String noKasK = getEffectiveNoKas(fiscalYear, month, false);

        // Single bulk JOIN query: eliminates N+1 round-trips on CockroachDB Cloud
        List<Map<String, Object>> joined = jdbc.sql("""
                SELECT j.id AS jid, j.journal_type, j.description, j.reference_type, j.reference_id,
                       jl.account_code, jl.debit, jl.member_id, m.nama AS member_name
                FROM journals j
                JOIN journal_lines jl ON jl.journal_id = j.id AND jl.debit > 0
                LEFT JOIN members m ON m.id = jl.member_id
                WHERE j.fiscal_year = :fy
                  AND j.status = 'POSTED'
                  AND j.journal_type NOT IN ('OPENING_BALANCE', 'REVERSAL')
                  AND j.entry_date >= :startDate
                  AND j.entry_date <= :endDate
                  AND (
                        (j.journal_type <> 'BANK_TRANSFER' AND EXISTS (
                            SELECT 1 FROM journal_lines cl
                            WHERE cl.journal_id = j.id AND cl.account_code IN ('1101','1102') AND cl.credit > 0
                        ))
                        OR (j.journal_type = 'BANK_TRANSFER' AND EXISTS (
                            SELECT 1 FROM journal_lines cl
                            WHERE cl.journal_id = j.id AND cl.account_code = '1101' AND cl.credit > 0
                        ))
                  )
                ORDER BY j.entry_date ASC, j.id ASC, jl.id ASC
                """)
                .param("fy", fiscalYear)
                .param("startDate", start.toString())
                .param("endDate", monthEnd.toString())
                .query().listOfRows();

        if (joined.isEmpty()) {
            return List.of();
        }

        record JournalMeta(Long id, String journalType, String description, String refType, String refId,
                           List<Map<String, Object>> lines) {}
        Map<Long, JournalMeta> byJournal = new LinkedHashMap<>();
        List<Long> kompJournalIds = new ArrayList<>();
        for (Map<String, Object> row : joined) {
            Long jid = ((Number) row.get("jid")).longValue();
            boolean isNew = !byJournal.containsKey(jid);
            JournalMeta jm = byJournal.computeIfAbsent(jid, k -> new JournalMeta(
                    jid,
                    row.get("journal_type") == null ? "" : String.valueOf(row.get("journal_type")),
                    row.get("description") == null ? "" : String.valueOf(row.get("description")),
                    row.get("reference_type") == null ? "" : String.valueOf(row.get("reference_type")),
                    row.get("reference_id") == null ? "" : String.valueOf(row.get("reference_id")),
                    new ArrayList<>()
            ));
            if (isNew && "KOMPARADOR_PAYMENT".equals(jm.journalType())) {
                kompJournalIds.add(jid);
            }
            jm.lines().add(row);
        }

        // Single bulk query for all komparador_payments in this month
        Map<Long, List<Map<String, Object>>> kompByJournal = new HashMap<>();
        if (!kompJournalIds.isEmpty()) {
            List<Map<String, Object>> allKp = jdbc.sql("""
                    SELECT p.journal_id, l.nama AS lender_name, p.angsuran_ke, t.tenor_bulan,
                           t.angsuran_ke AS current_angsuran_ke, t.status AS tranche_status,
                           p.bayar_pokok, p.bayar_bunga
                    FROM komparador_payments p
                    JOIN komparador_tranches t ON t.id = p.tranche_id
                    JOIN komparador_lenders l ON l.id = t.lender_id
                    WHERE p.status = 'POSTED' AND p.journal_id IN (:jids)
                    ORDER BY p.id ASC
                    """)
                    .param("jids", kompJournalIds)
                    .query().listOfRows();
            for (Map<String, Object> kp : allKp) {
                Long jid = ((Number) kp.get("journal_id")).longValue();
                kompByJournal.computeIfAbsent(jid, k -> new ArrayList<>()).add(kp);
            }
        }

        record NamedAmount(Long journalId, String label, long amount) {}
        record AccountOutEntry(Long journalId, String journalType, String accountCode, String label, long amount) {}
        record MemberExitGroup(String headerLabel, String journalType, Long journalId, List<AccountOutEntry> lines) {}
        record MiscOutEntry(Long journalId, String journalType, String description, long total, Map<String, Money> cols) {}

        List<NamedAmount> kompPokokItems = new ArrayList<>();
        List<NamedAmount> kompBungaItems = new ArrayList<>();
        List<NamedAmount> loanDisbItems = new ArrayList<>();
        List<NamedAmount> bankDeposits = new ArrayList<>();
        List<AccountOutEntry> singleOutItems = new ArrayList<>();
        List<MemberExitGroup> memberExitGroups = new ArrayList<>();
        List<NamedAmount> sukarelaWithdrawals = new ArrayList<>();
        List<MiscOutEntry> miscEntries = new ArrayList<>();

        for (JournalMeta jm : byJournal.values()) {
            Long jid = jm.id();
            String jType = jm.journalType();
            String desc = jm.description();
            String refType = jm.refType();
            String refId = jm.refId();
            List<Map<String, Object>> lines = jm.lines();

            long dr2102Total = 0L;
            long dr5101Total = 0L;
            String memberNameFromLine = null;
            List<AccountOutEntry> exitLines = new ArrayList<>();
            long miscTotal = 0L;
            Map<String, Money> miscCols = new LinkedHashMap<>();

            for (Map<String, Object> line : lines) {
                String code = String.valueOf(line.get("account_code"));
                long dr = ((Number) line.get("debit")).longValue();
                if (dr <= 0) continue;
                if (memberNameFromLine == null && line.get("member_name") != null) {
                    String mn = String.valueOf(line.get("member_name")).trim();
                    if (!mn.isEmpty()) memberNameFromLine = mn;
                }
                if (AccountCode.KAS_TUNAI.code().equals(code)) {
                    continue;
                }
                if ("MEMBER_RESIGNATION".equals(jType) || "DEATH_CLAIM".equals(jType)) {
                    String subLbl = memberExitSubLabel(code, desc);
                    exitLines.add(new AccountOutEntry(jid, jType, code, subLbl, dr));
                    continue;
                }
                if ("SUKARELA_WITHDRAW".equals(jType) && AccountCode.SIMPANAN_SUKARELA.code().equals(code)) {
                    String mName = resolveBorrowerName(memberNameFromLine, refType, refId, desc);
                    sukarelaWithdrawals.add(new NamedAmount(jid, "Penarikan Simpanan Sukarela a/n: " + mName, dr));
                    continue;
                }
                switch (code) {
                    case "2102" -> dr2102Total += dr;
                    case "5101" -> dr5101Total += dr;
                    case "1201" -> {
                        String borrower = resolveBorrowerName(memberNameFromLine, refType, refId, desc);
                        loanDisbItems.add(new NamedAmount(jid, borrower, dr));
                    }
                    case "1102" -> {
                        if ("BANK_TRANSFER".equals(jType)) {
                            bankDeposits.add(new NamedAmount(jid, formatBankDepositLabel(desc), dr));
                        } else {
                            miscTotal += dr;
                            miscCols.merge(code, Money.of(dr), Money::plus);
                        }
                    }
                    case "5102", "5103", "2103", "2301", "2302", "2303", "2304", "2305", "2306", "3201", "2202" ->
                            singleOutItems.add(new AccountOutEntry(jid, jType, code, formatKasKeluarAccountLabel(code, desc), dr));
                    default -> {
                        miscTotal += dr;
                        miscCols.merge(code, Money.of(dr), Money::plus);
                    }
                }
            }

            if ("KOMPARADOR_PAYMENT".equals(jType)) {
                List<Map<String, Object>> kpRows = kompByJournal.getOrDefault(jid, List.of());

                long coveredPokok = 0L;
                long coveredBunga = 0L;
                for (Map<String, Object> kp : kpRows) {
                    String lName = kp.get("lender_name") == null ? "Pihak Ketiga" : String.valueOf(kp.get("lender_name")).trim();
                    int angsKe = kp.get("angsuran_ke") == null ? 0 : ((Number) kp.get("angsuran_ke")).intValue();
                    int tenor = kp.get("tenor_bulan") == null ? 0 : ((Number) kp.get("tenor_bulan")).intValue();
                    int curAngs = kp.get("current_angsuran_ke") == null ? 0 : ((Number) kp.get("current_angsuran_ke")).intValue();
                    String tStatus = kp.get("tranche_status") == null ? "" : String.valueOf(kp.get("tranche_status"));
                    boolean isLunas = (tenor > 0 && angsKe >= tenor)
                            || ("LUNAS".equalsIgnoreCase(tStatus) && angsKe == curAngs);
                    String lbl = lName + " (" + angsKe + "X)" + (isLunas ? " Lunas" : "");
                    long bp = kp.get("bayar_pokok") == null ? 0L : ((Number) kp.get("bayar_pokok")).longValue();
                    long bb = kp.get("bayar_bunga") == null ? 0L : ((Number) kp.get("bayar_bunga")).longValue();
                    if (bp > 0) {
                        kompPokokItems.add(new NamedAmount(jid, lbl, bp));
                        coveredPokok += bp;
                    }
                    if (bb > 0) {
                        kompBungaItems.add(new NamedAmount(jid, lbl, bb));
                        coveredBunga += bb;
                    }
                }
                if (dr2102Total > coveredPokok) {
                    kompPokokItems.add(new NamedAmount(jid, desc, dr2102Total - coveredPokok));
                }
                if (dr5101Total > coveredBunga) {
                    kompBungaItems.add(new NamedAmount(jid, desc, dr5101Total - coveredBunga));
                }
            } else {
                if (dr2102Total > 0) {
                    kompPokokItems.add(new NamedAmount(jid, desc, dr2102Total));
                }
                if (dr5101Total > 0) {
                    kompBungaItems.add(new NamedAmount(jid, desc, dr5101Total));
                }
            }

            if (!exitLines.isEmpty()) {
                String mName = resolveBorrowerName(memberNameFromLine, refType, refId, desc);
                String hdr = "DEATH_CLAIM".equals(jType)
                        ? "Dikeluarkan Dana Cadangan Perlindungan Jiwa a/n: " + mName
                        : "Keluar anggota a/n: " + mName;
                memberExitGroups.add(new MemberExitGroup(hdr, jType, jid, exitLines));
            }
            if (miscTotal > 0) {
                miscEntries.add(new MiscOutEntry(jid, jType, desc, miscTotal, miscCols));
            }
        }

        List<TabelarisRow> out = new ArrayList<>();
        int groupNo = 1;

        if (!kompPokokItems.isEmpty() || !kompBungaItems.isEmpty()) {
            out.add(TabelarisRow.groupHeader(groupNo++, "Dikeluarkan uang kas untuk", monthEnd));
            if (!kompPokokItems.isEmpty()) {
                out.add(TabelarisRow.subHeader("pembayaran pokok pinjaman", monthEnd));
                for (NamedAmount item : kompPokokItems) {
                    out.add(TabelarisRow.item(null, item.journalId(), noKasK, monthEnd, "KOMPARADOR_PAYMENT",
                            item.label(), Money.of(item.amount()), mapIfPositive("2102", item.amount())));
                }
            }
            if (!kompBungaItems.isEmpty()) {
                out.add(TabelarisRow.subHeader("Pembayaran bunga pinjaman", monthEnd));
                for (NamedAmount item : kompBungaItems) {
                    out.add(TabelarisRow.item(null, item.journalId(), noKasK, monthEnd, "KOMPARADOR_PAYMENT",
                            item.label(), Money.of(item.amount()), mapIfPositive("5101", item.amount())));
                }
            }
        }

        if (!loanDisbItems.isEmpty()) {
            out.add(TabelarisRow.groupHeader(groupNo++, "Dikeluarkan pinjaman anggota a/n:", monthEnd));
            for (NamedAmount item : loanDisbItems) {
                out.add(TabelarisRow.item(null, item.journalId(), noKasK, monthEnd, "LOAN_DISBURSEMENT",
                        item.label(), Money.of(item.amount()), mapIfPositive("1201", item.amount())));
            }
        }

        for (NamedAmount bd : bankDeposits) {
            out.add(TabelarisRow.item(groupNo++, bd.journalId(), noKasK, monthEnd, "BANK_TRANSFER",
                    bd.label(), Money.of(bd.amount()), mapIfPositive("1102", bd.amount())));
        }

        for (AccountOutEntry so : singleOutItems) {
            out.add(TabelarisRow.item(groupNo++, so.journalId(), noKasK, monthEnd, so.journalType(),
                    so.label(), Money.of(so.amount()), mapIfPositive(so.accountCode(), so.amount())));
        }

        for (MemberExitGroup eg : memberExitGroups) {
            out.add(TabelarisRow.groupHeader(groupNo++, eg.headerLabel(), monthEnd));
            for (AccountOutEntry line : eg.lines()) {
                out.add(TabelarisRow.item(null, line.journalId(), noKasK, monthEnd, line.journalType(),
                        line.label(), Money.of(line.amount()), mapIfPositive(line.accountCode(), line.amount())));
            }
        }

        for (NamedAmount sw : sukarelaWithdrawals) {
            out.add(TabelarisRow.item(groupNo++, sw.journalId(), noKasK, monthEnd, "SUKARELA_WITHDRAW",
                    sw.label(), Money.of(sw.amount()), mapIfPositive("2101", sw.amount())));
        }

        for (MiscOutEntry me : miscEntries) {
            out.add(TabelarisRow.item(groupNo++, me.journalId(), noKasK, monthEnd, me.journalType(),
                    me.description(), Money.of(me.total()), me.cols()));
        }

        return out;
    }

    private static String formatBankDepositLabel(String desc) {
        String base = "Disetorkan ke Bank BRI";
        if (desc == null || desc.isBlank()) return base;
        String trimmed = desc.trim();
        String lower = trimmed.toLowerCase(Locale.ROOT);
        if (lower.startsWith("setor ke bank") || lower.startsWith("setor tunai ke bank")
                || lower.startsWith("disetorkan ke bank") || lower.startsWith("disetorkan uang ke bank")) {
            return base;
        }
        return base + " (" + trimmed + ")";
    }

    private static String formatKasKeluarAccountLabel(String accountCode, String desc) {
        String cleanDesc = desc == null ? "" : desc.trim();
        String lower = cleanDesc.toLowerCase(Locale.ROOT);
        return switch (accountCode) {
            case "5102" -> {
                if (cleanDesc.isEmpty()) yield "BO + BU";
                if (lower.startsWith("bo + bu") || lower.startsWith("bo & bu") || lower.startsWith("biaya ")) yield cleanDesc;
                yield "BO + BU — " + cleanDesc;
            }
            case "5103" -> {
                if (cleanDesc.isEmpty()) yield "Bayar PPH Final";
                if (lower.contains("pph") || lower.contains("pajak")) yield cleanDesc;
                yield "Bayar PPH Final — " + cleanDesc;
            }
            case "2103" -> cleanDesc.isEmpty() ? "Bayar Hutang PPh" : "Bayar Hutang PPh — " + cleanDesc;
            case "2301" -> appendLabel("Dikeluarkan Dana Pengurus", cleanDesc);
            case "2302" -> appendLabel("Dikeluarkan Dana Karyawan", cleanDesc);
            case "2303" -> appendLabel("Dikeluarkan Dana Pendidikan", cleanDesc);
            case "2304" -> appendLabel("Dikeluarkan Dana Sosial", cleanDesc);
            case "2305" -> appendLabel("Dikeluarkan Dana Pembangunan Daerah Kerja", cleanDesc);
            case "2306" -> appendLabel("Dikeluarkan Insentif Pengurus dan Pengawas", cleanDesc);
            case "3201" -> appendLabel("Dikeluarkan Dana Cadangan", cleanDesc);
            case "2202" -> appendLabel("Dikeluarkan Cadangan Resiko Perlindungan Pinjaman", cleanDesc);
            default -> cleanDesc.isEmpty() ? accountCode : cleanDesc;
        };
    }

    private static String appendLabel(String prefix, String desc) {
        if (desc == null || desc.isBlank()) return prefix;
        String lower = desc.toLowerCase(Locale.ROOT);
        if (lower.startsWith(prefix.toLowerCase(Locale.ROOT))) return desc;
        return prefix + " — " + desc;
    }

    private static String memberExitSubLabel(String accountCode, String desc) {
        return switch (accountCode) {
            case "3101" -> "Simpanan Pokok";
            case "3102" -> "Simpanan Wajib";
            case "3103" -> "SWK";
            case "2101" -> "Sukarela";
            case "2201" -> "Asuransi Perlindungan Jiwa Anggota";
            case "2202" -> "Cadangan Resiko Perlindungan Pinjaman";
            default -> desc == null || desc.isBlank() ? accountCode : desc;
        };
    }

    public List<NominatifSimpananRow> getNominatifSimpanan() {
        return getNominatifSimpanan(2026);
    }

    private static boolean isMemberActiveInPeriod(
            String status, String tglGabungStr, String tglKeluarStr, LocalDate periodStart, LocalDate periodEnd
    ) {
        LocalDate gabung = parseDateSafe(tglGabungStr);
        LocalDate keluar = parseDateSafe(tglKeluarStr);
        if (gabung != null && gabung.isAfter(periodEnd)) {
            return false;
        }
        if (keluar != null) {
            return !keluar.isBefore(periodStart);
        }
        return "AKTIF".equalsIgnoreCase(status);
    }

    public List<NominatifSimpananRow> getNominatifSimpanan(int fiscalYear) {
        LocalDate fyStart = LocalDate.of(fiscalYear, 1, 1);
        LocalDate fyEnd = LocalDate.of(fiscalYear, 12, 31);
        String fyEndStr = fyEnd.toString();

        // Point-in-time: subtract all non-opening movements AFTER 31 Dec <fy> from member_savings
        // [0]=pokok(3101), [1]=wajib(3102), [2]=swk(3103), [3]=sukarela(2101), [4]=crpjak(2201)
        Map<Long, long[]> afterFyMovements = new HashMap<>();
        jdbc.sql("""
                SELECT jl.member_id, jl.account_code,
                       COALESCE(SUM(jl.credit - jl.debit), 0) AS net_amt
                FROM journal_lines jl
                JOIN journals j ON j.id = jl.journal_id
                WHERE j.entry_date > :fyEnd
                  AND j.journal_type <> 'OPENING_BALANCE'
                  AND jl.member_id IS NOT NULL
                  AND jl.account_code IN ('3101', '3102', '3103', '2101', '2201')
                GROUP BY jl.member_id, jl.account_code
                """)
                .param("fyEnd", fyEndStr)
                .query((rs, rowNum) -> {
                    long mid = rs.getLong("member_id");
                    String acc = rs.getString("account_code");
                    long net = rs.getLong("net_amt");
                    long[] arr = afterFyMovements.computeIfAbsent(mid, k -> new long[5]);
                    switch (acc) {
                        case "3101" -> arr[0] += net;
                        case "3102" -> arr[1] += net;
                        case "3103" -> arr[2] += net;
                        case "2101" -> arr[3] += net;
                        case "2201" -> arr[4] += net;
                    }
                    return null;
                })
                .list();

        Map<Long, long[]> fyMovements = new HashMap<>(); // [0]=swk (3103), [1]=sukarela (2101)
        jdbc.sql("""
                SELECT jl.member_id, jl.account_code,
                       COALESCE(SUM(jl.credit - jl.debit), 0) AS net_amt
                FROM journal_lines jl
                JOIN journals j ON j.id = jl.journal_id
                WHERE j.fiscal_year = :fy
                  AND j.journal_type <> 'OPENING_BALANCE'
                  AND jl.member_id IS NOT NULL
                  AND jl.account_code IN ('3103', '2101')
                GROUP BY jl.member_id, jl.account_code
                """)
                .param("fy", fiscalYear)
                .query((rs, rowNum) -> {
                    long mid = rs.getLong("member_id");
                    String acc = rs.getString("account_code");
                    long net = rs.getLong("net_amt");
                    long[] arr = fyMovements.computeIfAbsent(mid, k -> new long[2]);
                    if (AccountCode.SIMPANAN_SWK.code().equals(acc)) arr[0] += net;
                    else if (AccountCode.SIMPANAN_SUKARELA.code().equals(acc)) arr[1] += net;
                    return null;
                })
                .list();

        String crpjakMode = jdbc.sql("SELECT setting_value FROM app_settings WHERE setting_key = 'iuran.crpjak_mode'")
                .query(String.class).optional().orElse("EQUAL_POOL_SHARE");
        boolean equalPoolMode = !"AKUMULASI_INDIVIDU".equalsIgnoreCase(crpjakMode.trim());

        List<NominatifSimpananRow> rows = new ArrayList<>();
        jdbc.sql("""
                SELECT m.id, COALESCE(m.no_urut, m.no_anggota) AS urut, m.no_anggota, m.nama, m.status,
                       m.tgl_gabung, m.tgl_keluar,
                       COALESCE(s.simpanan_pokok, 0) AS pokok,
                       COALESCE(s.simpanan_wajib, 0) AS wajib,
                       COALESCE(s.swk, 0) AS swk,
                       COALESCE(s.simpanan_sukarela, 0) AS sukarela,
                       COALESCE(s.crpjak_dauk, 0) AS crpjak
                FROM members m
                LEFT JOIN member_savings s ON s.member_id = m.id
                ORDER BY COALESCE(m.no_urut, m.no_anggota) ASC, m.no_anggota ASC
                """)
                .query((rs, rowNum) -> {
                    String status = rs.getString("status");
                    String tglKeluarStr = rs.getString("tgl_keluar");
                    if (!isMemberActiveInPeriod(status, rs.getString("tgl_gabung"), tglKeluarStr, fyStart, fyEnd)) {
                        return null;
                    }
                    long mid = rs.getLong("id");
                    long[] after = afterFyMovements.getOrDefault(mid, new long[5]);
                    long[] mov = fyMovements.getOrDefault(mid, new long[]{0L, 0L});

                    Money pokok = Money.of(Math.max(0L, rs.getLong("pokok") - after[0]));
                    Money wajib = Money.of(Math.max(0L, rs.getLong("wajib") - after[1]));
                    long swkTotalRaw = Math.max(0L, rs.getLong("swk") - after[2]);
                    long skrTotalRaw = Math.max(0L, rs.getLong("sukarela") - after[3]);
                    Money crpjak = Money.of(Math.max(0L, rs.getLong("crpjak") - after[4]));

                    LocalDate keluar = parseDateSafe(tglKeluarStr);
                    if (keluar != null && !keluar.isAfter(fyEnd)
                            && pokok.isZero() && wajib.isZero() && swkTotalRaw == 0L
                            && skrTotalRaw == 0L && crpjak.isZero()) {
                        return null;
                    }

                    long swkFyRaw = mov[0];
                    Money swkPrev = Money.of(swkTotalRaw - swkFyRaw);
                    Money swkFy = Money.of(swkFyRaw);
                    Money swk = Money.of(swkTotalRaw);
                    long skrFyRaw = mov[1];
                    Money skrPrev = Money.of(skrTotalRaw - skrFyRaw);
                    Money skrFy = Money.of(skrFyRaw);
                    Money skr = Money.of(skrTotalRaw);
                    // Exact Form 1771-V formula: Col 13 = Pokok + Wajib + SWK Total + Sukarela Total (excludes CRPJAK)
                    Money total = pokok.plus(wajib).plus(swk).plus(skr);
                    rows.add(new NominatifSimpananRow(
                            rs.getInt("urut"),
                            rs.getInt("no_anggota"),
                            rs.getString("nama"),
                            status,
                            crpjak,
                            pokok,
                            wajib,
                            swkPrev,
                            swkFy,
                            swk,
                            skrPrev,
                            skrFy,
                            skr,
                            total
                    ));
                    return null;
                })
                .list();

        if (equalPoolMode && !rows.isEmpty()) {
            long totalCrpjak = rows.stream().mapToLong(r -> r.crpjak().rupiah()).sum();
            int n = rows.size();
            long baseShare = totalCrpjak / n;
            long rem = totalCrpjak % n;
            List<NominatifSimpananRow> pooled = new ArrayList<>(n);
            for (int i = 0; i < n; i++) {
                NominatifSimpananRow r = rows.get(i);
                Money equalShare = Money.of(baseShare + (i < rem ? 1L : 0L));
                pooled.add(new NominatifSimpananRow(
                        r.noUrut(), r.noAnggota(), r.nama(), r.status(),
                        equalShare, r.pokok(), r.wajib(),
                        r.swkPrev(), r.swkFy(), r.swk(),
                        r.sukarelaPrev(), r.sukarelaFy(), r.sukarela(),
                        r.total()
                ));
            }
            return pooled;
        }
        return rows;
    }

    public record UnallocatedDuesDrift(Money wajibDrift, Money crpjakDrift) {
        public boolean hasDrift() {
            return !wajibDrift.isZero() || !crpjakDrift.isZero();
        }
    }

    public UnallocatedDuesDrift getUnallocatedDuesDrift(int fiscalYear) {
        long[] drift = {0L, 0L};
        jdbc.sql("""
                SELECT jl.account_code, COALESCE(SUM(jl.credit - jl.debit), 0) AS net_amt
                FROM journal_lines jl
                JOIN journals j ON j.id = jl.journal_id
                WHERE j.fiscal_year = :fy
                  AND j.status = 'POSTED'
                  AND j.journal_type <> 'REVERSAL'
                  AND j.reference_type = 'DUES_DRIFT_ADJ'
                  AND jl.account_code IN ('3102', '2201')
                GROUP BY jl.account_code
                """)
                .param("fy", fiscalYear)
                .query((rs, rowNum) -> {
                    String code = rs.getString("account_code");
                    if ("3102".equals(code)) drift[0] += rs.getLong("net_amt");
                    else if ("2201".equals(code)) drift[1] += rs.getLong("net_amt");
                    return null;
                })
                .list();
        return new UnallocatedDuesDrift(Money.of(drift[0]), Money.of(drift[1]));
    }

    public LaporanPosisiKeuanganSnapshot getLaporanPosisiKeuangan(int fiscalYear) {
        int prevYear = fiscalYear - 1;
        Map<String, Long> cur = loadSignedBalancesForFy(fiscalYear);
        long curShu = computeShuFromBalances(cur);

        Long prevNonOpening = jdbc.sql("""
                SELECT COUNT(*) FROM journals
                WHERE fiscal_year = :prevFy AND status = 'POSTED' AND journal_type NOT IN ('OPENING_BALANCE', 'REVERSAL')
                """)
                .param("prevFy", prevYear).query(Long.class).single();
        boolean hasPrevFy = prevNonOpening != null && prevNonOpening > 0L;

        Map<String, Long> prev;
        String priorLabel;
        if (hasPrevFy) {
            prev = loadSignedBalancesForFy(prevYear);
            priorLabel = "31-Dec-" + prevYear;
        } else {
            prev = loadOpeningBalancesForFy(fiscalYear);
            priorLabel = "31-Dec-" + prevYear + " (Saldo Awal)";
        }
        long prevShu = computeShuFromBalances(prev);

        Money kasCur = Money.of(cur.getOrDefault("1101", 0L));
        Money kasPrev = Money.of(prev.getOrDefault("1101", 0L));
        Money briCur = Money.of(cur.getOrDefault("1102", 0L));
        Money briPrev = Money.of(prev.getOrDefault("1102", 0L));
        Money piuCur = Money.of(cur.getOrDefault("1201", 0L));
        Money piuPrev = Money.of(prev.getOrDefault("1201", 0L));
        Money jmlHartaLancarCur = kasCur.plus(briCur).plus(piuCur);
        Money jmlHartaLancarPrev = kasPrev.plus(briPrev).plus(piuPrev);

        List<LpkRow> aktiva = new ArrayList<>();
        aktiva.add(LpkRow.header("I", "Harta Lancar"));
        aktiva.add(LpkRow.item("1", "1101", "Kas, Uang Tunai Pada Bendahara", kasCur, kasPrev));
        aktiva.add(LpkRow.item("2", "1102", "Bank BRI No Rek. 4768-01-006396-53-0", briCur, briPrev));
        aktiva.add(LpkRow.item("3", "1201", "Sisa Piutang, Pinjaman Anggota", piuCur, piuPrev));
        aktiva.add(LpkRow.subtotal("Jumlah Harta Lancar", jmlHartaLancarCur, jmlHartaLancarPrev));
        aktiva.add(LpkRow.header("II", "Investasi Jangka Panjang"));
        aktiva.add(LpkRow.item("5", null, "Simpanan Pokok Pada ………", Money.ZERO, Money.ZERO));
        aktiva.add(LpkRow.item("6", null, "Simpanan Wajib Pada ………", Money.ZERO, Money.ZERO));
        aktiva.add(LpkRow.item("7", null, "Simpanan Sukarela Pada ………", Money.ZERO, Money.ZERO));
        aktiva.add(LpkRow.subtotal("Jumlah Investasi Jangka Panjang", Money.ZERO, Money.ZERO));
        aktiva.add(LpkRow.header("III", "Harta Tetap"));
        aktiva.add(LpkRow.memoItem("8", "Inventaris Kantor (Nilai Perolehan: Rp 200.000)", Money.ZERO, Money.ZERO));
        aktiva.add(LpkRow.memoItem("9", "Akumulasi Penyusutan: Rp 200.000", Money.ZERO, Money.ZERO));
        aktiva.add(LpkRow.subtotal("Jumlah Harta Tetap", Money.ZERO, Money.ZERO));

        // IV. Kewajiban Jangka Pendek
        Money dPengCur = Money.of(cur.getOrDefault("2301", 0L)), dPengPrev = Money.of(prev.getOrDefault("2301", 0L));
        Money dKarCur = Money.of(cur.getOrDefault("2302", 0L)), dKarPrev = Money.of(prev.getOrDefault("2302", 0L));
        Money dPendCur = Money.of(cur.getOrDefault("2303", 0L)), dPendPrev = Money.of(prev.getOrDefault("2303", 0L));
        Money dSosCur = Money.of(cur.getOrDefault("2304", 0L)), dSosPrev = Money.of(prev.getOrDefault("2304", 0L));
        Money dPdkCur = Money.of(cur.getOrDefault("2305", 0L)), dPdkPrev = Money.of(prev.getOrDefault("2305", 0L));
        Money sisaInsCur = Money.of(cur.getOrDefault("2306", 0L)), sisaInsPrev = Money.of(prev.getOrDefault("2306", 0L));
        Money pphCur = Money.of(cur.getOrDefault("2103", 0L)), pphPrev = Money.of(prev.getOrDefault("2103", 0L));
        Money penyInsCur = Money.of(cur.getOrDefault("2307", 0L)), penyInsPrev = Money.of(prev.getOrDefault("2307", 0L));
        Money jmlKwjPendekCur = dPengCur.plus(dKarCur).plus(dPendCur).plus(dSosCur).plus(dPdkCur).plus(sisaInsCur).plus(pphCur).plus(penyInsCur);
        Money jmlKwjPendekPrev = dPengPrev.plus(dKarPrev).plus(dPendPrev).plus(dSosPrev).plus(dPdkPrev).plus(sisaInsPrev).plus(pphPrev).plus(penyInsPrev);

        // V. Kewajiban Jangka Panjang
        Money pihak3Cur = Money.of(cur.getOrDefault("2102", 0L)), pihak3Prev = Money.of(prev.getOrDefault("2102", 0L));

        // VI. Kekayaan Bersih (Ekuitas) — official DHS classification
        Money spCur = Money.of(cur.getOrDefault("3101", 0L)), spPrev = Money.of(prev.getOrDefault("3101", 0L));
        Money swCur = Money.of(cur.getOrDefault("3102", 0L)), swPrev = Money.of(prev.getOrDefault("3102", 0L));
        Money crppuCur = Money.of(cur.getOrDefault("2202", 0L)), crppuPrev = Money.of(prev.getOrDefault("2202", 0L));
        Money crpjakCur = Money.of(cur.getOrDefault("2201", 0L)), crpjakPrev = Money.of(prev.getOrDefault("2201", 0L));
        Money swkCur = Money.of(cur.getOrDefault("3103", 0L)), swkPrev = Money.of(prev.getOrDefault("3103", 0L));
        Money skrCur = Money.of(cur.getOrDefault("2101", 0L)), skrPrev = Money.of(prev.getOrDefault("2101", 0L));
        Money cadCur = Money.of(cur.getOrDefault("3201", 0L)), cadPrev = Money.of(prev.getOrDefault("3201", 0L));
        Money shuCur = Money.of(cur.getOrDefault("3301", 0L) + curShu);
        Money shuPrev = Money.of(prev.getOrDefault("3301", 0L) + prevShu);
        Money jmlEkuitasCur = spCur.plus(swCur).plus(crppuCur).plus(crpjakCur).plus(swkCur).plus(skrCur).plus(cadCur).plus(shuCur);
        Money jmlEkuitasPrev = spPrev.plus(swPrev).plus(crppuPrev).plus(crpjakPrev).plus(swkPrev).plus(skrPrev).plus(cadPrev).plus(shuPrev);

        List<LpkRow> pasiva = new ArrayList<>();
        pasiva.add(LpkRow.header("IV", "Kewajiban Jangka Pendek"));
        pasiva.add(LpkRow.item("10", "2301", "Dana Pengurus", dPengCur, dPengPrev));
        pasiva.add(LpkRow.item("11", "2302", "Dana Karyawan", dKarCur, dKarPrev));
        pasiva.add(LpkRow.item("12", "2303", "Dana Pendidikan", dPendCur, dPendPrev));
        pasiva.add(LpkRow.item("13", "2304", "Dana Sosial", dSosCur, dSosPrev));
        pasiva.add(LpkRow.item("14", "2305", "Dana Pembangunan Daerah Kerja", dPdkCur, dPdkPrev));
        pasiva.add(LpkRow.item("15", "2306", "Sisa Insentif Pengurus dan Pengawas", sisaInsCur, sisaInsPrev));
        pasiva.add(LpkRow.item("16", "2103", "PPh Final", pphCur, pphPrev));
        pasiva.add(LpkRow.item("17", "2307", "Penyisihan Insentif Pengurus dan Pengawas", penyInsCur, penyInsPrev));
        pasiva.add(LpkRow.subtotal("Jumlah Kewajiban Jangka Pendek", jmlKwjPendekCur, jmlKwjPendekPrev));
        pasiva.add(LpkRow.header("V", "Kewajiban Jangka Panjang"));
        pasiva.add(LpkRow.item("18", "2102", "Sisa Piutang Dari Pihak III, Dengan Bunga 1%", pihak3Cur, pihak3Prev));
        pasiva.add(LpkRow.subtotal("Jumlah Kewajiban Jangka Panjang", pihak3Cur, pihak3Prev));
        pasiva.add(LpkRow.header("VI", "Kekayaan Bersih (Ekuitas)"));
        pasiva.add(LpkRow.item("19", "3101", "Simpanan Pokok", spCur, spPrev));
        pasiva.add(LpkRow.item("20", "3102", "Simpanan Wajib", swCur, swPrev));
        pasiva.add(LpkRow.item("21", "2202", "Cadangan Resiko Perlindungan Pinjaman Uang", crppuCur, crppuPrev));
        pasiva.add(LpkRow.item("22", "2201", "Cadangan Resiko Perlindungan Jiwa Anggota Kop", crpjakCur, crpjakPrev));
        pasiva.add(LpkRow.item("23", "3103", "Simpanan Wajib Khusus (SWK)", swkCur, swkPrev));
        pasiva.add(LpkRow.item("24", "2101", "Simpanan Sukarela", skrCur, skrPrev));
        pasiva.add(LpkRow.item("25", "3201", "Dana Cadangan Koperasi", cadCur, cadPrev));
        pasiva.add(LpkRow.item("26", "3301", "SHU Bersih Januari s/d 31 Desember " + fiscalYear, shuCur, shuPrev));
        pasiva.add(LpkRow.subtotal("Jumlah Kekayaan Bersih", jmlEkuitasCur, jmlEkuitasPrev));

        Money totalPasivaCur = jmlKwjPendekCur.plus(pihak3Cur).plus(jmlEkuitasCur);
        Money totalPasivaPrev = jmlKwjPendekPrev.plus(pihak3Prev).plus(jmlEkuitasPrev);
        boolean balanced = jmlHartaLancarCur.equals(totalPasivaCur);

        return new LaporanPosisiKeuanganSnapshot(
                fiscalYear, prevYear, "31-Dec-" + fiscalYear, priorLabel,
                aktiva, pasiva,
                jmlHartaLancarCur, jmlHartaLancarPrev,
                totalPasivaCur, totalPasivaPrev,
                Money.of(200_000L), balanced
        );
    }

    private Map<String, Long> loadSignedBalancesForFy(int fiscalYear) {
        Map<String, Long> map = new HashMap<>();
        jdbc.sql("""
                SELECT a.code, a.normal_side,
                       COALESCE(SUM(CASE WHEN j.id IS NOT NULL THEN jl.debit ELSE 0 END), 0) AS dr,
                       COALESCE(SUM(CASE WHEN j.id IS NOT NULL THEN jl.credit ELSE 0 END), 0) AS cr
                FROM accounts a
                LEFT JOIN journal_lines jl ON jl.account_code = a.code
                LEFT JOIN journals j ON j.id = jl.journal_id AND j.fiscal_year = :fy AND j.status = 'POSTED' AND j.journal_type <> 'REVERSAL'
                GROUP BY a.code, a.normal_side
                """)
                .param("fy", fiscalYear)
                .query((rs, rowNum) -> {
                    String side = rs.getString("normal_side");
                    long dr = rs.getLong("dr");
                    long cr = rs.getLong("cr");
                    map.put(rs.getString("code"), "DEBIT".equals(side) ? (dr - cr) : (cr - dr));
                    return null;
                })
                .list();
        return map;
    }

    private Map<String, Long> loadOpeningBalancesForFy(int fiscalYear) {
        Map<String, Long> map = new HashMap<>();
        jdbc.sql("""
                SELECT a.code, a.normal_side,
                       COALESCE(SUM(CASE WHEN j.id IS NOT NULL THEN jl.debit ELSE 0 END), 0) AS dr,
                       COALESCE(SUM(CASE WHEN j.id IS NOT NULL THEN jl.credit ELSE 0 END), 0) AS cr
                FROM accounts a
                LEFT JOIN journal_lines jl ON jl.account_code = a.code
                LEFT JOIN journals j ON j.id = jl.journal_id
                    AND j.fiscal_year = :fy AND j.status = 'POSTED' AND j.journal_type = 'OPENING_BALANCE'
                GROUP BY a.code, a.normal_side
                """)
                .param("fy", fiscalYear)
                .query((rs, rowNum) -> {
                    String side = rs.getString("normal_side");
                    long dr = rs.getLong("dr");
                    long cr = rs.getLong("cr");
                    map.put(rs.getString("code"), "DEBIT".equals(side) ? (dr - cr) : (cr - dr));
                    return null;
                })
                .list();
        return map;
    }

    private long computeShuFromBalances(Map<String, Long> balances) {
        long rev = 0L, exp = 0L;
        for (Map.Entry<String, Long> e : balances.entrySet()) {
            if (e.getKey().startsWith("4")) rev += e.getValue();
            else if (e.getKey().startsWith("5")) exp += e.getValue();
        }
        return rev - exp;
    }

    public NeracaLajurReport getNeracaLajur(int fiscalYear) {
        List<Map<String, Object>> data = jdbc.sql("""
                SELECT a.code, a.name, a.type, a.normal_side,
                       COALESCE(SUM(CASE WHEN j.id IS NOT NULL AND j.journal_type = 'OPENING_BALANCE' THEN jl.debit ELSE 0 END), 0) AS op_d,
                       COALESCE(SUM(CASE WHEN j.id IS NOT NULL AND j.journal_type = 'OPENING_BALANCE' THEN jl.credit ELSE 0 END), 0) AS op_k,
                       COALESCE(SUM(CASE WHEN j.id IS NOT NULL AND j.journal_type NOT IN ('OPENING_BALANCE','ADJUSTMENT','YEAR_END_PROVISION','SHU_CAPITALIZATION','SHU_PRIOR_CAPITALIZATION') THEN jl.debit ELSE 0 END), 0) AS mut_d,
                       COALESCE(SUM(CASE WHEN j.id IS NOT NULL AND j.journal_type NOT IN ('OPENING_BALANCE','ADJUSTMENT','YEAR_END_PROVISION','SHU_CAPITALIZATION','SHU_PRIOR_CAPITALIZATION') THEN jl.credit ELSE 0 END), 0) AS mut_k,
                       COALESCE(SUM(CASE WHEN j.id IS NOT NULL AND j.journal_type IN ('ADJUSTMENT','YEAR_END_PROVISION','SHU_CAPITALIZATION','SHU_PRIOR_CAPITALIZATION') THEN jl.debit ELSE 0 END), 0) AS adj_d,
                       COALESCE(SUM(CASE WHEN j.id IS NOT NULL AND j.journal_type IN ('ADJUSTMENT','YEAR_END_PROVISION','SHU_CAPITALIZATION','SHU_PRIOR_CAPITALIZATION') THEN jl.credit ELSE 0 END), 0) AS adj_k
                FROM accounts a
                LEFT JOIN journal_lines jl ON jl.account_code = a.code
                LEFT JOIN journals j ON j.id = jl.journal_id AND j.fiscal_year = :fy AND j.status = 'POSTED' AND j.journal_type <> 'REVERSAL'
                GROUP BY a.code, a.name, a.type, a.normal_side, a.sort_order
                ORDER BY a.sort_order ASC, a.code ASC
                """)
                .param("fy", fiscalYear)
                .query().listOfRows();

        List<NeracaLajurRow> rows = new ArrayList<>(data.size());
        long[] s = new long[16];
        int seq = 1;
        for (Map<String, Object> r : data) {
            String code = String.valueOf(r.get("code"));
            String name = String.valueOf(r.get("name"));
            String type = String.valueOf(r.get("type"));
            String side = String.valueOf(r.get("normal_side"));

            long opD = ((Number) r.get("op_d")).longValue();
            long opK = ((Number) r.get("op_k")).longValue();
            long mutD = ((Number) r.get("mut_d")).longValue();
            long mutK = ((Number) r.get("mut_k")).longValue();
            long adjD = ((Number) r.get("adj_d")).longValue();
            long adjK = ((Number) r.get("adj_k")).longValue();

            long percD = opD + mutD;
            long percK = opK + mutK;
            long netSisa = percD - percK;
            long sisaD = netSisa > 0 ? netSisa : 0L;
            long sisaK = netSisa < 0 ? -netSisa : 0L;
            long netAdj = (sisaD - sisaK) + (adjD - adjK);
            long disD = netAdj > 0 ? netAdj : 0L;
            long disK = netAdj < 0 ? -netAdj : 0L;

            boolean isRl = "REVENUE".equals(type) || "EXPENSE".equals(type);
            long rlD = isRl ? disD : 0L;
            long rlK = isRl ? disK : 0L;
            long akD = !isRl ? disD : 0L;
            long akK = !isRl ? disK : 0L;

            long[] vals = {opD, opK, mutD, mutK, percD, percK, sisaD, sisaK, adjD, adjK, disD, disK, rlD, rlK, akD, akK};
            for (int i = 0; i < 16; i++) s[i] += vals[i];

            rows.add(new NeracaLajurRow(
                    seq++, code, name, type, side,
                    Money.of(opD), Money.of(opK),
                    Money.of(mutD), Money.of(mutK),
                    Money.of(percD), Money.of(percK),
                    Money.of(sisaD), Money.of(sisaK),
                    Money.of(adjD), Money.of(adjK),
                    Money.of(disD), Money.of(disK),
                    Money.of(rlD), Money.of(rlK),
                    Money.of(akD), Money.of(akK)
            ));
        }

        NeracaLajurReport.Totals sub = new NeracaLajurReport.Totals(
                Money.of(s[0]), Money.of(s[1]), Money.of(s[2]), Money.of(s[3]),
                Money.of(s[4]), Money.of(s[5]), Money.of(s[6]), Money.of(s[7]),
                Money.of(s[8]), Money.of(s[9]), Money.of(s[10]), Money.of(s[11]),
                Money.of(s[12]), Money.of(s[13]), Money.of(s[14]), Money.of(s[15])
        );
        long shu = s[13] - s[12]; // RL Kredit - RL Debit
        long rlDGrand = s[12] + (shu >= 0 ? shu : 0L);
        long rlKGrand = s[13] + (shu < 0 ? -shu : 0L);
        long akDGrand = s[14] + (shu < 0 ? -shu : 0L);
        long akKGrand = s[15] + (shu >= 0 ? shu : 0L);

        NeracaLajurReport.Totals grand = new NeracaLajurReport.Totals(
                Money.of(s[0]), Money.of(s[1]), Money.of(s[2]), Money.of(s[3]),
                Money.of(s[4]), Money.of(s[5]), Money.of(s[6]), Money.of(s[7]),
                Money.of(s[8]), Money.of(s[9]), Money.of(s[10]), Money.of(s[11]),
                Money.of(rlDGrand), Money.of(rlKGrand), Money.of(akDGrand), Money.of(akKGrand)
        );
        return new NeracaLajurReport(fiscalYear, rows, sub, Money.of(shu), grand);
    }

    public List<NominatifKomparadorRow> getNominatifKomparador(int fiscalYear) {
        LocalDate fyEnd = LocalDate.of(fiscalYear, 12, 31);
        String fyStartStr = LocalDate.of(fiscalYear, 1, 1).toString();
        String fyEndStr = fyEnd.toString();

        Map<Long, long[]> paidInFy = new HashMap<>(); // [0]=pokok, [1]=bunga
        jdbc.sql("""
                SELECT tranche_id,
                       COALESCE(SUM(bayar_pokok), 0) AS sum_pokok,
                       COALESCE(SUM(bayar_bunga), 0) AS sum_bunga
                FROM komparador_payments
                WHERE status = 'POSTED' AND tgl_bayar >= :startDt AND tgl_bayar <= :endDt
                GROUP BY tranche_id
                """)
                .param("startDt", fyStartStr)
                .param("endDt", fyEndStr)
                .query((rs, rowNum) -> {
                    paidInFy.put(rs.getLong("tranche_id"), new long[]{rs.getLong("sum_pokok"), rs.getLong("sum_bunga")});
                    return null;
                })
                .list();

        Map<Long, Long> paidAfterFy = new HashMap<>();
        jdbc.sql("""
                SELECT tranche_id, COALESCE(SUM(bayar_pokok), 0) AS sum_pokok
                FROM komparador_payments
                WHERE status = 'POSTED' AND tgl_bayar > :endDt
                GROUP BY tranche_id
                """)
                .param("endDt", fyEndStr)
                .query((rs, rowNum) -> {
                    paidAfterFy.put(rs.getLong("tranche_id"), rs.getLong("sum_pokok"));
                    return null;
                })
                .list();

        List<NominatifKomparadorRow> raw = jdbc.sql("""
                SELECT t.id, t.kode_tranche, l.nama AS lender_nama, l.jenis,
                       t.tgl_mulai, t.tenor_bulan, t.pokok_awal, t.angsuran_ke, t.sisa_pokok, t.status
                FROM komparador_tranches t
                JOIN komparador_lenders l ON l.id = t.lender_id
                WHERE t.tgl_mulai IS NULL OR t.tgl_mulai <= :endDt
                ORDER BY t.tgl_mulai ASC, t.id ASC
                """)
                .param("endDt", fyEndStr)
                .query((rs, rowNum) -> {
                    long tid = rs.getLong("id");
                    String tglStr = rs.getString("tgl_mulai");
                    LocalDate tglMulai = parseDateSafe(tglStr);
                    boolean carryover = tglMulai == null || tglMulai.getYear() < fiscalYear;
                    long[] inFy = paidInFy.getOrDefault(tid, new long[]{0L, 0L});
                    long afterP = paidAfterFy.getOrDefault(tid, 0L);
                    long sisaAkhir = Math.max(0L, rs.getLong("sisa_pokok") + afterP);
                    long sisaAwal = carryover ? (sisaAkhir + inFy[0]) : 0L;
                    if (carryover && sisaAwal == 0L && inFy[0] == 0L && inFy[1] == 0L) {
                        return null;
                    }
                    String statusAsOf = sisaAkhir == 0L ? "LUNAS" : "AKTIF";
                    return new NominatifKomparadorRow(
                            0,
                            rs.getString("kode_tranche"),
                            rs.getString("lender_nama"),
                            rs.getString("jenis"),
                            tglMulai,
                            rs.getInt("tenor_bulan"),
                            carryover,
                            Money.of(rs.getLong("pokok_awal")),
                            Money.of(sisaAwal),
                            Money.of(inFy[0]),
                            Money.of(inFy[1]),
                            rs.getInt("angsuran_ke"),
                            Money.of(sisaAkhir),
                            statusAsOf
                    );
                })
                .list();

        List<NominatifKomparadorRow> result = new ArrayList<>(raw.size());
        int seqCo = 1;
        for (NominatifKomparadorRow r : raw) {
            if (r == null || !r.carryover()) continue;
            result.add(new NominatifKomparadorRow(
                    seqCo++, r.kodeTranche(), r.namaPemodal(), r.jenis(), r.tglMulai(), r.tenorBulan(),
                    true, r.pokokAwal(), r.sisaAwalTahun(), r.bayarPokokFy(), r.bayarBungaFy(),
                    r.angsuranKe(), r.sisaPokokAkhir(), r.status()
            ));
        }
        int seqNew = 1;
        for (NominatifKomparadorRow r : raw) {
            if (r == null || r.carryover()) continue;
            result.add(new NominatifKomparadorRow(
                    seqNew++, r.kodeTranche(), r.namaPemodal(), r.jenis(), r.tglMulai(), r.tenorBulan(),
                    false, r.pokokAwal(), r.sisaAwalTahun(), r.bayarPokokFy(), r.bayarBungaFy(),
                    r.angsuranKe(), r.sisaPokokAkhir(), r.status()
            ));
        }
        return result;
    }

    public List<NominatifUtangRow> getNominatifUtang(int fiscalYear) {
        LocalDate fyEnd = LocalDate.of(fiscalYear, 12, 31);
        String fyEndStr = fyEnd.toString();

        Map<Long, long[][]> monthlyByLoan = new HashMap<>(); // [0]=pokok[12], [1]=bunga[12], [2]=atb[12]
        jdbc.sql("""
                SELECT loan_id, period_month,
                       COALESCE(SUM(bayar_pokok), 0) AS sum_pokok,
                       COALESCE(SUM(bayar_bunga), 0) AS sum_bunga,
                       COALESCE(SUM(atb_tercatat), 0) AS sum_atb
                FROM loan_payments
                WHERE fiscal_year = :fy AND status = 'POSTED'
                GROUP BY loan_id, period_month
                """)
                .param("fy", fiscalYear)
                .query((rs, rowNum) -> {
                    long lid = rs.getLong("loan_id");
                    int pm = rs.getInt("period_month");
                    long[][] m = monthlyByLoan.computeIfAbsent(lid, k -> new long[3][12]);
                    if (pm >= 1 && pm <= 12) {
                        m[0][pm - 1] += rs.getLong("sum_pokok");
                        m[1][pm - 1] += rs.getLong("sum_bunga");
                        m[2][pm - 1] += rs.getLong("sum_atb");
                    }
                    return null;
                })
                .list();

        // Point-in-time: add back any principal paid AFTER 31 Dec <fy>
        Map<Long, Long> paidAfterFy = new HashMap<>();
        jdbc.sql("""
                SELECT loan_id, COALESCE(SUM(bayar_pokok), 0) AS sum_pokok
                FROM loan_payments
                WHERE status = 'POSTED' AND tgl_bayar > :fyEnd
                GROUP BY loan_id
                """)
                .param("fyEnd", fyEndStr)
                .query((rs, rowNum) -> {
                    paidAfterFy.put(rs.getLong("loan_id"), rs.getLong("sum_pokok"));
                    return null;
                })
                .list();

        List<NominatifUtangRow> raw = jdbc.sql("""
                SELECT l.id, l.no_pk, m.no_anggota, m.nama, l.origin_category, l.tgl_realisasi,
                       l.tenor_bulan, l.pokok_awal, l.sisa_pokok_awal_tahun, l.sisa_pokok, l.status
                FROM loans l
                JOIN members m ON m.id = l.member_id
                WHERE l.status IN ('BERJALAN','LUNAS')
                  AND (l.tgl_realisasi IS NULL OR l.tgl_realisasi <= :fyEnd)
                ORDER BY m.no_anggota ASC, l.id ASC
                """)
                .param("fyEnd", fyEndStr)
                .query((rs, rowNum) -> {
                    long lid = rs.getLong("id");
                    long[][] m = monthlyByLoan.getOrDefault(lid, new long[3][12]);
                    long sumPokok = 0L, sumBunga = 0L, sumAtb = 0L;
                    for (int i = 0; i < 12; i++) {
                        sumPokok += m[0][i];
                        sumBunga += m[1][i];
                        sumAtb += m[2][i];
                    }
                    String tgl = rs.getString("tgl_realisasi");
                    LocalDate tglRealisasi = (tgl == null || tgl.isBlank()) ? null : LocalDate.parse(tgl);
                    String origin = rs.getString("origin_category");
                    boolean carryover = (origin != null && origin.toUpperCase(Locale.ROOT).contains("CARRYOVER"))
                            || (tglRealisasi != null && tglRealisasi.getYear() < fiscalYear);
                    long sisaAsOfFyEnd = Math.max(0L, rs.getLong("sisa_pokok") + paidAfterFy.getOrDefault(lid, 0L));
                    String statusAsOf = sisaAsOfFyEnd == 0L ? "LUNAS" : "BERJALAN";
                    String pkMarker = sisaAsOfFyEnd == 0L ? "L" : "";
                    return new NominatifUtangRow(
                            0,
                            rs.getInt("no_anggota"),
                            rs.getString("nama"),
                            rs.getString("no_pk"),
                            pkMarker,
                            origin,
                            carryover,
                            tglRealisasi,
                            rs.getInt("tenor_bulan"),
                            Money.of(rs.getLong("pokok_awal")),
                            Money.of(rs.getLong("sisa_pokok_awal_tahun")),
                            Money.of(sumPokok),
                            Money.of(sumBunga),
                            Money.of(sumAtb),
                            Money.of(sisaAsOfFyEnd),
                            statusAsOf,
                            m[0],
                            m[1],
                            m[2]
                    );
                })
                .list();

        List<NominatifUtangRow> carryoverRows = new ArrayList<>();
        List<NominatifUtangRow> newYearRows = new ArrayList<>();
        for (NominatifUtangRow r : raw) {
            if (r.carryover()) carryoverRows.add(r);
            else newYearRows.add(r);
        }
        newYearRows.sort((a, b) -> {
            LocalDate da = a.tglRealisasi() == null ? LocalDate.MIN : a.tglRealisasi();
            LocalDate db = b.tglRealisasi() == null ? LocalDate.MIN : b.tglRealisasi();
            int cmp = da.compareTo(db);
            return cmp != 0 ? cmp : Integer.compare(a.noAnggota(), b.noAnggota());
        });

        List<NominatifUtangRow> result = new ArrayList<>(raw.size());
        int seq = 1;
        for (NominatifUtangRow r : carryoverRows) {
            result.add(new NominatifUtangRow(
                    seq++, r.noAnggota(), r.nama(), r.noPk(), r.pkMarker(), r.originCategory(), true,
                    r.tglRealisasi(), r.tenorBulan(), r.pokokAwal(), r.sisaPokokAwalTahun(),
                    r.bayarPokokTahunIni(), r.bayarBungaTahunIni(), r.bayarAtbTahunIni(),
                    r.sisaPokok(), r.status(), r.monthlyPokok(), r.monthlyBunga(), r.monthlyAtb()
            ));
        }
        seq = 1;
        for (NominatifUtangRow r : newYearRows) {
            result.add(new NominatifUtangRow(
                    seq++, r.noAnggota(), r.nama(), r.noPk(), r.pkMarker(), r.originCategory(), false,
                    r.tglRealisasi(), r.tenorBulan(), r.pokokAwal(), r.sisaPokokAwalTahun(),
                    r.bayarPokokTahunIni(), r.bayarBungaTahunIni(), r.bayarAtbTahunIni(),
                    r.sisaPokok(), r.status(), r.monthlyPokok(), r.monthlyBunga(), r.monthlyAtb()
            ));
        }
        return result;
    }

    public List<KontrolIuranRow> getKontrolIuranMatrix(int fiscalYear) {
        LocalDate fyStart = LocalDate.of(fiscalYear, 1, 1);
        LocalDate fyEnd = LocalDate.of(fiscalYear, 12, 31);
        String fyEndStr = fyEnd.toString();

        // Point-in-time: subtract non-opening movements AFTER 31 Dec <fy> from member_savings
        Map<Long, long[]> afterFy = new HashMap<>(); // [0]=wajib(3102), [1]=dauk(2201)
        jdbc.sql("""
                SELECT jl.member_id, jl.account_code,
                       COALESCE(SUM(jl.credit - jl.debit), 0) AS net_amt
                FROM journal_lines jl
                JOIN journals j ON j.id = jl.journal_id
                WHERE j.entry_date > :fyEnd
                  AND j.journal_type <> 'OPENING_BALANCE'
                  AND jl.member_id IS NOT NULL
                  AND jl.account_code IN ('3102', '2201')
                GROUP BY jl.member_id, jl.account_code
                """)
                .param("fyEnd", fyEndStr)
                .query((rs, rowNum) -> {
                    long mid = rs.getLong("member_id");
                    String acc = rs.getString("account_code");
                    long net = rs.getLong("net_amt");
                    long[] arr = afterFy.computeIfAbsent(mid, k -> new long[2]);
                    if ("3102".equals(acc)) arr[0] += net;
                    else if ("2201".equals(acc)) arr[1] += net;
                    return null;
                })
                .list();

        Map<Long, long[][]> byMember = new HashMap<>(); // [0]=wajib[12], [1]=dauk[12]
        jdbc.sql("""
                SELECT member_id, period_month, paid_date, wajib_amount, dauk_amount
                FROM dues_payments
                WHERE fiscal_year = :fy AND status = 'POSTED'
                """)
                .param("fy", fiscalYear)
                .query((rs, rowNum) -> {
                    long mid = rs.getLong("member_id");
                    int cashMonth = resolveCashMonth(rs.getString("paid_date"), fiscalYear, rs.getInt("period_month"));
                    if (cashMonth >= 1 && cashMonth <= 12) {
                        long[][] arr = byMember.computeIfAbsent(mid, k -> new long[2][12]);
                        arr[0][cashMonth - 1] += rs.getLong("wajib_amount");
                        arr[1][cashMonth - 1] += rs.getLong("dauk_amount");
                    }
                    return null;
                })
                .list();

        List<KontrolIuranRow> rows = new ArrayList<>();
        jdbc.sql("""
                SELECT m.id, COALESCE(m.no_urut, m.no_anggota) AS urut, m.no_anggota, m.nama,
                       m.status, m.tgl_gabung, m.tgl_keluar,
                       COALESCE(s.simpanan_wajib, 0) AS wajib_bal,
                       COALESCE(s.crpjak_dauk, 0) AS dauk_bal
                FROM members m
                LEFT JOIN member_savings s ON s.member_id = m.id
                ORDER BY COALESCE(m.no_urut, m.no_anggota) ASC, m.no_anggota ASC
                """)
                .query((rs, rowNum) -> {
                    if (!isMemberActiveInPeriod(rs.getString("status"), rs.getString("tgl_gabung"), rs.getString("tgl_keluar"), fyStart, fyEnd)) {
                        return null;
                    }
                    long mid = rs.getLong("id");
                    long[] after = afterFy.getOrDefault(mid, new long[2]);
                    long[][] arr = byMember.getOrDefault(mid, new long[2][12]);
                    long[] wajibMonths = arr[0];
                    long[] daukMonths = arr[1];
                    long[] totals = new long[12];
                    long wajibFy = 0L;
                    long daukFy = 0L;
                    long total = 0L;
                    int cnt = 0;
                    for (int m = 0; m < 12; m++) {
                        wajibFy += wajibMonths[m];
                        daukFy += daukMonths[m];
                        totals[m] = wajibMonths[m] + daukMonths[m];
                        total += totals[m];
                        if (totals[m] > 0) cnt++;
                    }
                    long wajibAsOf = Math.max(0L, rs.getLong("wajib_bal") - after[0]);
                    long daukAsOf = Math.max(0L, rs.getLong("dauk_bal") - after[1]);
                    long wajibTotal = Math.max(wajibAsOf, wajibFy);
                    long daukTotal = Math.max(daukAsOf, daukFy);
                    rows.add(new KontrolIuranRow(
                            rs.getInt("urut"),
                            rs.getInt("no_anggota"),
                            rs.getString("nama"),
                            Money.of(wajibTotal - wajibFy),
                            Money.of(wajibFy),
                            Money.of(wajibTotal),
                            Money.of(daukTotal - daukFy),
                            Money.of(daukFy),
                            Money.of(daukTotal),
                            wajibMonths,
                            daukMonths,
                            totals,
                            Money.of(total),
                            cnt
                    ));
                    return null;
                })
                .list();
        return rows;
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
                  AND j.journal_type NOT IN ('OPENING_BALANCE', 'REVERSAL')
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

        // 4. Members effective during the selected month (includes members who resigned in a later month)
        record MemberRow(long id, int urut, int noAnggota, String nama) {}
        List<MemberRow> members = new ArrayList<>();
        jdbc.sql("""
                SELECT id, COALESCE(no_urut, no_anggota) AS urut, no_anggota, nama,
                       status, tgl_gabung, tgl_keluar
                FROM members
                ORDER BY COALESCE(no_urut, no_anggota) ASC, no_anggota ASC
                """)
                .query((rs, rowNum) -> {
                    if (isMemberActiveInPeriod(rs.getString("status"), rs.getString("tgl_gabung"), rs.getString("tgl_keluar"), monthStart, monthEnd)) {
                        members.add(new MemberRow(
                                rs.getLong("id"),
                                rs.getInt("urut"),
                                rs.getInt("no_anggota"),
                                rs.getString("nama")
                        ));
                    }
                    return null;
                })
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
        Map<Long, String[]> paidDateByMember = new HashMap<>();
        jdbc.sql("""
                SELECT member_id, period_month,
                       COALESCE(SUM(wajib_amount), 0) AS w_amt,
                       COALESCE(SUM(dauk_amount), 0) AS d_amt,
                       MAX(paid_date) AS paid_dt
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
                        String pd = rs.getString("paid_dt");
                        if (pd != null && !pd.isBlank()) {
                            paidDateByMember.computeIfAbsent(mid, k -> new String[12])[pm - 1] = pd;
                        }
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
                            Money.of(unpaidCount * safeRate),
                            paidDateByMember.getOrDefault(mid, new String[12])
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

        Map<Long, Long> allTimeDbPokokByLoan = new HashMap<>();
        jdbc.sql("""
                SELECT loan_id, COALESCE(SUM(bayar_pokok), 0) AS p_amt
                FROM loan_payments
                WHERE status = 'POSTED'
                GROUP BY loan_id
                """)
                .query((rs, rowNum) -> {
                    allTimeDbPokokByLoan.put(rs.getLong("loan_id"), rs.getLong("p_amt"));
                    return null;
                })
                .list();

        Map<Long, Integer> priorDbPaidMonthsByLoan = new HashMap<>();
        Map<Long, Long> priorDbPokokByLoan = new HashMap<>();
        jdbc.sql("""
                SELECT loan_id,
                       COUNT(DISTINCT (fiscal_year * 100 + period_month)) AS paid_months,
                       COALESCE(SUM(bayar_pokok), 0) AS p_amt
                FROM loan_payments
                WHERE fiscal_year < :fy AND status = 'POSTED'
                  AND (bayar_pokok > 0 OR bayar_bunga > 0)
                GROUP BY loan_id
                """)
                .param("fy", fiscalYear)
                .query((rs, rowNum) -> {
                    long lid = rs.getLong("loan_id");
                    priorDbPaidMonthsByLoan.put(lid, rs.getInt("paid_months"));
                    priorDbPokokByLoan.put(lid, rs.getLong("p_amt"));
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
            String loanType = String.valueOf(row.get("loan_type"));
            String loanStatus = String.valueOf(row.get("status"));
            boolean isLunas = "LUNAS".equals(loanStatus);
            boolean isJangkaPendek = "JANGKA_PENDEK".equals(loanType);
            int tenor = ((Number) row.get("tenor_bulan")).intValue();
            long pokokAwal = ((Number) row.get("pokok_awal")).longValue();
            long sisaPokok = ((Number) row.get("sisa_pokok")).longValue();
            long atb = ((Number) row.get("atb_bulanan")).longValue();

            long[] pokok = pokokByLoan.getOrDefault(lid, new long[12]);
            long[] bunga = bungaByLoan.getOrDefault(lid, new long[12]);
            long[] total = new long[12];
            long totalSetahun = 0L;
            for (int m = 1; m <= 12; m++) {
                total[m - 1] = pokok[m - 1] + bunga[m - 1];
                totalSetahun += total[m - 1];
            }

            int priorUnpaidCount = 0;
            if (!isLunas && tglRealisasi != null) {
                YearMonth priorYearEnd = YearMonth.of(fiscalYear - 1, 12);
                YearMonth firstDueYM = (isJangkaPendek && tenor > 0)
                        ? YearMonth.from(tglRealisasi.plusMonths(tenor))
                        : YearMonth.from(tglRealisasi).plusMonths(1);
                if (!firstDueYM.isAfter(priorYearEnd)) {
                    int priorDueMonths = (int) ChronoUnit.MONTHS.between(firstDueYM, priorYearEnd) + 1;
                    long allTimeDbPokok = allTimeDbPokokByLoan.getOrDefault(lid, 0L);
                    long preSystemPaidPokok = Math.max(0L, (pokokAwal - sisaPokok) - allTimeDbPokok);
                    long priorDbPokok = priorDbPokokByLoan.getOrDefault(lid, 0L);
                    int priorDbPaidMonths = priorDbPaidMonthsByLoan.getOrDefault(lid, 0);
                    long effectiveAtb = atb > 0 ? atb : (tenor > 0 ? Math.round((double) pokokAwal / tenor) : 0L);
                    long epsilon = effectiveAtb > 0 ? Math.min(1_000L, effectiveAtb / 100L) : 0L;
                    int priorPaidByPokok = effectiveAtb > 0
                            ? (int) ((preSystemPaidPokok + priorDbPokok + epsilon) / effectiveAtb)
                            : 0;
                    int priorPaidMonths = Math.max(priorDbPaidMonths, priorPaidByPokok);
                    priorUnpaidCount = Math.max(0, priorDueMonths - priorPaidMonths);
                }
            }

            int startMonth = 1;
            if (isJangkaPendek && tglRealisasi != null && tenor > 0) {
                LocalDate maturityDate = tglRealisasi.plusMonths(tenor);
                if (maturityDate.getYear() > fiscalYear) {
                    startMonth = 13;
                } else if (maturityDate.getYear() == fiscalYear) {
                    startMonth = maturityDate.getMonthValue();
                } else {
                    startMonth = 1;
                }
            } else if (tglRealisasi != null && tglRealisasi.getYear() == fiscalYear) {
                startMonth = tglRealisasi.getMonthValue() + 1;
            }

            MonthPayStatus[] statuses = new MonthPayStatus[12];
            int paidCount = 0;
            int unpaidCount = 0;
            if (isLunas) {
                for (int m = 1; m <= 12; m++) {
                    if (total[m - 1] > 0) {
                        statuses[m - 1] = MonthPayStatus.PAID;
                        paidCount++;
                    } else if (m >= startMonth) {
                        statuses[m - 1] = MonthPayStatus.SETTLED;
                    } else {
                        statuses[m - 1] = MonthPayStatus.NOT_DUE;
                    }
                }
            } else {
                for (int m = 1; m <= 12; m++) {
                    if (total[m - 1] > 0) {
                        statuses[m - 1] = MonthPayStatus.PAID;
                        paidCount++;
                    } else if (m >= startMonth && m <= safeRef) {
                        statuses[m - 1] = MonthPayStatus.UNPAID;
                        unpaidCount++;
                    } else {
                        statuses[m - 1] = MonthPayStatus.NOT_DUE;
                    }
                }

                // Rapel principal coverage for active REGULER loans
                if (!isJangkaPendek && atb > 0 && (unpaidCount > 0 || priorUnpaidCount > 0)) {
                    long cumPokokUpToRef = 0L;
                    for (int m = 1; m <= safeRef; m++) {
                        cumPokokUpToRef += pokok[m - 1];
                    }
                    long epsilon = Math.min(1_000L, atb / 100L);
                    int pokokCovered = (int) ((cumPokokUpToRef + epsilon) / atb);
                    int paidInDueWindow = 0;
                    for (int m = Math.max(1, startMonth); m <= safeRef; m++) {
                        if (statuses[m - 1] == MonthPayStatus.PAID) {
                            paidInDueWindow++;
                        }
                    }
                    int extraCovered = Math.max(0, pokokCovered - paidInDueWindow);
                    for (int m = Math.max(1, startMonth); m <= safeRef && extraCovered > 0; m++) {
                        if (statuses[m - 1] == MonthPayStatus.UNPAID) {
                            statuses[m - 1] = MonthPayStatus.PAID;
                            paidCount++;
                            unpaidCount--;
                            extraCovered--;
                        }
                    }
                    if (extraCovered > 0 && priorUnpaidCount > 0) {
                        priorUnpaidCount -= Math.min(priorUnpaidCount, extraCovered);
                    }
                }
            }

            int totalUnpaidCount = isLunas ? 0 : (priorUnpaidCount + unpaidCount);
            boolean unpaidInRef = !isLunas && statuses[safeRef - 1] == MonthPayStatus.UNPAID;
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
                    loanType,
                    tglRealisasi,
                    tenor,
                    Money.of(pokokAwal),
                    Money.of(atb),
                    Money.of(sisaPokok),
                    loanStatus,
                    pokok,
                    bunga,
                    total,
                    statuses,
                    paidCount,
                    priorUnpaidCount,
                    totalUnpaidCount,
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

    public List<MonthlyAttachmentItem> findAttachmentsForMonth(int fiscalYear, int month) {
        LocalDate start = LocalDate.of(fiscalYear, month, 1);
        LocalDate end = start.withDayOfMonth(start.lengthOfMonth());
        return jdbc.sql("""
                SELECT a.id AS att_id, a.journal_id, j.voucher_no, j.entry_date, j.journal_type, j.description,
                       COALESCE((SELECT SUM(jl.debit) FROM journal_lines jl WHERE jl.journal_id = j.id), 0) AS nominal,
                       a.file_name, a.content_type, a.file_size_bytes, a.uploaded_by, a.uploaded_at
                FROM transaction_attachments a
                JOIN journals j ON j.id = a.journal_id
                WHERE j.fiscal_year = :fy
                  AND j.status = 'POSTED'
                  AND a.deleted_at IS NULL
                  AND j.entry_date >= :startDate
                  AND j.entry_date <= :endDate
                ORDER BY j.entry_date ASC, j.id ASC, a.id ASC
                """)
                .param("fy", fiscalYear)
                .param("startDate", start.toString())
                .param("endDate", end.toString())
                .query((rs, rowNum) -> new MonthlyAttachmentItem(
                        rs.getLong("att_id"),
                        rs.getLong("journal_id"),
                        rs.getString("voucher_no"),
                        parseDateSafe(rs.getString("entry_date")),
                        rs.getString("journal_type"),
                        rs.getString("description"),
                        Money.of(rs.getLong("nominal")),
                        rs.getString("file_name"),
                        rs.getString("content_type"),
                        rs.getLong("file_size_bytes"),
                        rs.getString("uploaded_by"),
                        rs.getString("uploaded_at")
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

    private static int resolveCashMonth(String paidDateStr, int fiscalYear, int fallbackPeriodMonth) {
        if (paidDateStr != null && !paidDateStr.isBlank()) {
            LocalDate d = parseDateSafe(paidDateStr);
            if (d != null && d.getYear() == fiscalYear) {
                return d.getMonthValue();
            }
        }
        return fallbackPeriodMonth;
    }

    private static final String[] ID_MONTHS_FULL = {
            "", "Januari", "Februari", "Maret", "April", "Mei", "Juni",
            "Juli", "Agustus", "September", "Oktober", "November", "Desember"
    };
    private static final DateTimeFormatter ID_SHORT_DATE =
            DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.forLanguageTag("id-ID"));

    public List<KasPeriodeSummary> getKasPeriodeYearlySummaries(int fiscalYear) {
        List<KasPeriodeSummary> out = new ArrayList<>(12);
        for (int m = 1; m <= 12; m++) {
            out.add(getKasPeriodeSummary(fiscalYear, m, null, null));
        }
        return out;
    }

    public KasPeriodeSummary getKasPeriodeSummary(int fiscalYear, Integer month, LocalDate fromDate, LocalDate toDate) {
        List<TabelarisRow> masukItems = new ArrayList<>();
        List<TabelarisRow> keluarItems = new ArrayList<>();
        String label;
        Money bkmTotal = null;
        int peminjamCount = 0;
        Money peminjamTotal = Money.ZERO;

        if (fromDate != null && toDate != null) {
            LocalDate start = fromDate.isAfter(toDate) ? toDate : fromDate;
            LocalDate end = fromDate.isAfter(toDate) ? fromDate : toDate;
            label = start.format(ID_SHORT_DATE) + " – " + end.format(ID_SHORT_DATE);

            RangeAggregate masukAgg = queryCashRangeAggregate(start, end, true);
            RangeAggregate keluarAgg = queryCashRangeAggregate(start, end, false);
            return new KasPeriodeSummary(
                    fiscalYear,
                    null,
                    start,
                    end,
                    label,
                    Money.of(masukAgg.cashTotal),
                    Money.of(keluarAgg.cashTotal),
                    masukAgg.txCount,
                    keluarAgg.txCount,
                    buildCategoryLinesFromTotals(masukAgg.colTotals, PoiExcelReportWriter.MASUK_COLS, PoiExcelReportWriter.MASUK_HEADERS),
                    buildCategoryLinesFromTotals(keluarAgg.colTotals, PoiExcelReportWriter.KELUAR_COLS, PoiExcelReportWriter.KELUAR_HEADERS),
                    null,
                    0,
                    Money.ZERO
            );
        } else {
            for (TabelarisRow r : getTabelarisKasMasuk(fiscalYear, month)) {
                if (r.isMonetary()) {
                    masukItems.add(r);
                }
            }
            for (TabelarisRow r : getTabelarisKasKeluar(fiscalYear, month)) {
                if (r.isMonetary()) {
                    keluarItems.add(r);
                }
            }
            if (month != null && month >= 1 && month <= 12) {
                label = ID_MONTHS_FULL[month] + " " + fiscalYear;
                long bkmSum = getBuktiPenerimaanKasBulanan(fiscalYear, month).stream()
                        .mapToLong(r -> r.jumlahPembayaran().rupiah())
                        .sum();
                bkmTotal = Money.of(bkmSum);
                List<DaftarPeminjamRow> peminjamRows = getDaftarPeminjamBulanan(fiscalYear, month);
                peminjamCount = peminjamRows.size();
                peminjamTotal = Money.of(peminjamRows.stream()
                        .mapToLong(r -> r.pokokPinjaman() == null ? 0L : r.pokokPinjaman().rupiah())
                        .sum());
            } else {
                label = "Setahun Penuh TA " + fiscalYear;
            }
        }

        long totalMasuk = masukItems.stream().mapToLong(r -> r.cashAmount().rupiah()).sum();
        long totalKeluar = keluarItems.stream().mapToLong(r -> r.cashAmount().rupiah()).sum();

        List<CategoryLine> masukLines = aggregateByColumns(
                masukItems, PoiExcelReportWriter.MASUK_COLS, PoiExcelReportWriter.MASUK_HEADERS
        );
        List<CategoryLine> keluarLines = aggregateByColumns(
                keluarItems, PoiExcelReportWriter.KELUAR_COLS, PoiExcelReportWriter.KELUAR_HEADERS
        );

        return new KasPeriodeSummary(
                fiscalYear,
                (fromDate != null && toDate != null) ? null : month,
                fromDate,
                toDate,
                label,
                Money.of(totalMasuk),
                Money.of(totalKeluar),
                masukItems.size(),
                keluarItems.size(),
                masukLines,
                keluarLines,
                bkmTotal,
                peminjamCount,
                peminjamTotal
        );
    }

    private record RangeAggregate(long cashTotal, int txCount, Map<String, Long> colTotals) {}

    private RangeAggregate queryCashRangeAggregate(LocalDate start, LocalDate end, boolean isMasuk) {
        String lineSideCol = isMasuk ? "jl.credit" : "jl.debit";
        String cashOp = isMasuk ? "cl.debit > 0" : "cl.credit > 0";

        String sql = """
                SELECT jl.account_code, COALESCE(SUM(%s), 0) AS amt, COUNT(DISTINCT j.id) AS tx_cnt
                FROM journals j
                JOIN journal_lines jl ON jl.journal_id = j.id
                WHERE j.status = 'POSTED'
                  AND j.journal_type NOT IN ('OPENING_BALANCE', 'REVERSAL')
                  AND j.entry_date >= :startDate
                  AND j.entry_date <= :endDate
                  AND %s > 0
                  AND jl.account_code <> '1101'
                  AND (
                        (j.journal_type <> 'BANK_TRANSFER' AND EXISTS (
                            SELECT 1 FROM journal_lines cl
                            WHERE cl.journal_id = j.id AND cl.account_code IN ('1101','1102') AND %s
                        ))
                        OR (j.journal_type = 'BANK_TRANSFER' AND EXISTS (
                            SELECT 1 FROM journal_lines cl
                            WHERE cl.journal_id = j.id AND cl.account_code = '1101' AND %s
                        ))
                  )
                GROUP BY jl.account_code
                """.formatted(lineSideCol, lineSideCol, cashOp, cashOp);

        Map<String, Long> colTotals = new LinkedHashMap<>();
        long[] cashSum = {0L};
        jdbc.sql(sql)
                .param("startDate", start.toString())
                .param("endDate", end.toString())
                .query((rs, rowNum) -> {
                    String code = rs.getString("account_code");
                    long amt = rs.getLong("amt");
                    if (amt > 0L) {
                        colTotals.put(code, amt);
                        cashSum[0] += amt;
                    }
                    return null;
                })
                .list();

        String countSql = """
                SELECT COUNT(DISTINCT j.id)
                FROM journals j
                JOIN journal_lines jl ON jl.journal_id = j.id
                WHERE j.status = 'POSTED'
                  AND j.journal_type NOT IN ('OPENING_BALANCE', 'REVERSAL')
                  AND j.entry_date >= :startDate
                  AND j.entry_date <= :endDate
                  AND %s > 0
                  AND jl.account_code <> '1101'
                  AND (
                        (j.journal_type <> 'BANK_TRANSFER' AND EXISTS (
                            SELECT 1 FROM journal_lines cl
                            WHERE cl.journal_id = j.id AND cl.account_code IN ('1101','1102') AND %s
                        ))
                        OR (j.journal_type = 'BANK_TRANSFER' AND EXISTS (
                            SELECT 1 FROM journal_lines cl
                            WHERE cl.journal_id = j.id AND cl.account_code = '1101' AND %s
                        ))
                  )
                """.formatted(lineSideCol, cashOp, cashOp);
        Long txCount = jdbc.sql(countSql)
                .param("startDate", start.toString())
                .param("endDate", end.toString())
                .query(Long.class)
                .single();

        return new RangeAggregate(cashSum[0], txCount == null ? 0 : txCount.intValue(), colTotals);
    }

    private static List<CategoryLine> buildCategoryLinesFromTotals(Map<String, Long> rawTotals, String[] cols, String[] headers) {
        Map<String, Long> totals = new LinkedHashMap<>();
        Set<String> known = new HashSet<>(Arrays.asList(cols));
        for (String c : cols) {
            totals.put(c, 0L);
        }
        long otherSum = 0L;
        for (Map.Entry<String, Long> e : rawTotals.entrySet()) {
            long amt = e.getValue() == null ? 0L : e.getValue();
            if (amt == 0L) continue;
            if (known.contains(e.getKey())) {
                totals.put(e.getKey(), totals.getOrDefault(e.getKey(), 0L) + amt);
            } else {
                otherSum += amt;
            }
        }
        List<CategoryLine> lines = new ArrayList<>(cols.length + 1);
        for (int i = 0; i < cols.length; i++) {
            lines.add(new CategoryLine(cols[i], headers[i], Money.of(totals.getOrDefault(cols[i], 0L))));
        }
        if (otherSum != 0L) {
            lines.add(new CategoryLine("LAIN", "Lainnya", Money.of(otherSum)));
        }
        return lines;
    }

    private static List<CategoryLine> aggregateByColumns(List<TabelarisRow> items, String[] cols, String[] headers) {
        Map<String, Long> totals = new LinkedHashMap<>();
        Set<String> known = new HashSet<>(Arrays.asList(cols));
        for (String c : cols) {
            totals.put(c, 0L);
        }
        long otherSum = 0L;
        for (TabelarisRow r : items) {
            if (r.columnsByAccount() == null) continue;
            for (Map.Entry<String, Money> e : r.columnsByAccount().entrySet()) {
                long amt = e.getValue() == null ? 0L : e.getValue().rupiah();
                if (amt == 0L) continue;
                if (known.contains(e.getKey())) {
                    totals.put(e.getKey(), totals.getOrDefault(e.getKey(), 0L) + amt);
                } else {
                    otherSum += amt;
                }
            }
        }
        List<CategoryLine> lines = new ArrayList<>(cols.length + 1);
        for (int i = 0; i < cols.length; i++) {
            lines.add(new CategoryLine(cols[i], headers[i], Money.of(totals.getOrDefault(cols[i], 0L))));
        }
        if (otherSum != 0L) {
            lines.add(new CategoryLine("LAIN", "Lainnya", Money.of(otherSum)));
        }
        return lines;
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
