package id.kopds.kopkokobow.reporting.application;

import id.kopds.kopkokobow.accounting.application.AccountingService;
import id.kopds.kopkokobow.accounting.application.AccountingService.AccountLine;
import id.kopds.kopkokobow.accounting.application.AccountingService.NeracaSnapshot;
import id.kopds.kopkokobow.accounting.domain.AccountCode;
import id.kopds.kopkokobow.accounting.domain.JournalEntry;
import id.kopds.kopkokobow.accounting.domain.JournalLine;
import id.kopds.kopkokobow.reporting.domain.MemberShuShare;
import id.kopds.kopkokobow.reporting.domain.ShuAllocationPlan;
import id.kopds.kopkokobow.settings.application.PolicySettingsService;
import id.kopds.kopkokobow.settings.domain.KoperasiPolicy;
import id.kopds.kopkokobow.shared.domain.DomainException;
import id.kopds.kopkokobow.shared.domain.Money;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
public class ShuRatService {

    private final JdbcClient jdbc;
    private final AccountingService accountingService;
    private final PolicySettingsService policyService;

    public ShuRatService(
            JdbcClient jdbc,
            AccountingService accountingService,
            PolicySettingsService policyService
    ) {
        this.jdbc = jdbc;
        this.accountingService = accountingService;
        this.policyService = policyService;
    }

    public YearEndProvisionPreview previewYearEndProvisions(int fiscalYear) {
        KoperasiPolicy p = policyService.loadPolicy();
        boolean alreadyPosted = isProvisionAlreadyPosted(fiscalYear);
        boolean closed = isFiscalYearClosed(fiscalYear);
        Money shuBefore = accountingService.getPhuSnapshot(fiscalYear).shuBersih();

        Long rawRevBase = jdbc.sql("""
                SELECT COALESCE(SUM(jl.credit - jl.debit), 0)
                FROM journal_lines jl
                JOIN journals j ON j.id = jl.journal_id
                WHERE j.fiscal_year = :fy
                  AND j.status = 'POSTED'
                  AND j.journal_type NOT IN ('OPENING_BALANCE', 'REVERSAL')
                  AND jl.account_code IN ('4101', '4102', '4103', '4104')
                """)
                .param("fy", fiscalYear).query(Long.class).single();
        Long rawKasMasukBase = jdbc.sql("""
                SELECT COALESCE(SUM(jl.debit), 0)
                FROM journal_lines jl
                JOIN journals j ON j.id = jl.journal_id
                WHERE j.fiscal_year = :fy
                  AND j.status = 'POSTED'
                  AND j.journal_type NOT IN ('OPENING_BALANCE', 'REVERSAL')
                  AND jl.account_code = '1101'
                """)
                .param("fy", fiscalYear).query(Long.class).single();

        Money defaultPphBase = Money.of(Math.max(0L, rawRevBase == null ? 0L : rawRevBase));
        Money defaultInsentifBase = Money.of(Math.max(0L, rawKasMasukBase == null ? 0L : rawKasMasukBase));
        Money pphAmount = Money.of(pct(defaultPphBase.rupiah(), p.shuPphFinalPersen()));
        Money insentifAmount = Money.of(pct(defaultInsentifBase.rupiah(), p.shuInsentifPpPersen()));
        Money shuAfter = alreadyPosted ? shuBefore : shuBefore.minus(pphAmount).minus(insentifAmount);

        return new YearEndProvisionPreview(
                fiscalYear, alreadyPosted, closed,
                p.shuPphFinalPersen(), defaultPphBase, pphAmount,
                p.shuInsentifPpPersen(), defaultInsentifBase, insentifAmount,
                shuBefore, shuAfter
        );
    }

    @Transactional
    public YearEndProvisionResult postYearEndProvisions(
            int fiscalYear, LocalDate postDate, Money pphBaseOverride, Money insentifBaseOverride, String actor
    ) {
        if (isFiscalYearClosed(fiscalYear)) {
            throw new DomainException("Tahun buku " + fiscalYear + " sudah ditutup.");
        }
        if (isProvisionAlreadyPosted(fiscalYear)) {
            throw new DomainException("Provisi akhir tahun untuk TA " + fiscalYear + " sudah pernah diposting.");
        }
        YearEndProvisionPreview preview = previewYearEndProvisions(fiscalYear);
        Money pphBase = (pphBaseOverride != null) ? pphBaseOverride : preview.defaultPphBase();
        Money insentifBase = (insentifBaseOverride != null) ? insentifBaseOverride : preview.defaultInsentifBase();
        if (pphBase.isNegative() || insentifBase.isNegative()) {
            throw new DomainException("Dasar pengenaan provisi tidak boleh negatif.");
        }
        Money pphAmt = Money.of(pct(pphBase.rupiah(), preview.pphFinalPersen()));
        Money insentifAmt = Money.of(pct(insentifBase.rupiah(), preview.insentifPpPersen()));
        if (!pphAmt.isPositive() && !insentifAmt.isPositive()) {
            throw new DomainException("Nilai PPh Final dan Penyisihan Insentif PP keduanya Rp 0.");
        }

        List<JournalLine> lines = new ArrayList<>();
        if (pphAmt.isPositive()) {
            lines.add(JournalLine.debit(AccountCode.BEBAN_PAJAK_PPH.code(), pphAmt, null,
                    String.format("PPh Final %.2f%% x %s", preview.pphFinalPersen(), pphBase.formatRupiah())));
            lines.add(JournalLine.credit(AccountCode.HUTANG_PAJAK_PPH.code(), pphAmt, null,
                    "Hutang PPh Final TA " + fiscalYear));
        }
        if (insentifAmt.isPositive()) {
            lines.add(JournalLine.debit(AccountCode.BEBAN_INSENTIF_PP.code(), insentifAmt, null,
                    String.format("Penyisihan Insentif PP %.2f%% x %s", preview.insentifPpPersen(), insentifBase.formatRupiah())));
            lines.add(JournalLine.credit(AccountCode.PENYISIHAN_INSENTIF_BERJALAN.code(), insentifAmt, null,
                    "Penyisihan Insentif P & BP TA " + fiscalYear));
        }

        LocalDate date = postDate == null ? LocalDate.of(fiscalYear, 12, 31) : postDate;
        String voucherNo = "PROVISI-AKHIR-" + fiscalYear;
        accountingService.postJournal(JournalEntry.create(
                voucherNo, date, fiscalYear, "YEAR_END_PROVISION",
                "Provisi Akhir Tahun Pra-SHU TA " + fiscalYear + " (PPh Final & Insentif P & BP)",
                "YEAR_END_PROVISION", String.valueOf(fiscalYear), actor, lines
        ));

        Money shuAfter = accountingService.getPhuSnapshot(fiscalYear).shuBersih();
        return new YearEndProvisionResult(voucherNo, pphAmt, insentifAmt, shuAfter);
    }

    public ShuAllocationPlan simulateShu(int fiscalYear) {
        KoperasiPolicy p = policyService.loadPolicy();
        Money shuBersih = accountingService.getPhuSnapshot(fiscalYear).shuBersih();
        boolean alreadyPosted = isShuAlreadyPosted(fiscalYear);
        boolean closed = isFiscalYearClosed(fiscalYear);

        if (!shuBersih.isPositive()) {
            return new ShuAllocationPlan(
                    fiscalYear, alreadyPosted, closed, shuBersih,
                    Money.ZERO, Money.ZERO, Money.ZERO, Money.ZERO,
                    Money.ZERO, Money.ZERO, Money.ZERO, Money.ZERO, Money.ZERO,
                    List.of()
            );
        }

        long total = shuBersih.rupiah();
        long jasaModalAmt = pct(total, p.shuJasaModal());
        long jasaAnggotaAmt = pct(total, p.shuJasaAnggota());
        long danaPengurusAmt = pct(total, p.shuDanaPengurus());
        long danaKaryawanAmt = pct(total, p.shuDanaKaryawan());
        long danaPendidikanAmt = pct(total, p.shuDanaPendidikan());
        long danaSosialAmt = pct(total, p.shuDanaSosial());
        long danaDaerahAmt = pct(total, p.shuDanaPembDaerah());
        long insentifAmt = pct(total, p.shuPenyisihanInsentif());
        // Absorb any +/- Rp 1 rounding delta into Dana Cadangan so total == shuBersih exactly
        long sumOthers = jasaModalAmt + jasaAnggotaAmt + danaPengurusAmt + danaKaryawanAmt
                + danaPendidikanAmt + danaSosialAmt + danaDaerahAmt + insentifAmt;
        long danaCadanganAmt = total - sumOthers;

        // Per-member Jasa Modal & Jasa Anggota basis
        record BasisRow(Long memberId, int noAnggota, String nama, long modalBasis) {}
        List<BasisRow> activeMembers = jdbc.sql("""
                SELECT m.id, m.no_anggota, m.nama,
                       COALESCE(s.simpanan_pokok, 0) + COALESCE(s.simpanan_wajib, 0) + COALESCE(s.swk, 0) AS modal_basis
                FROM members m
                LEFT JOIN member_savings s ON s.member_id = m.id
                WHERE m.status = 'AKTIF'
                ORDER BY m.no_anggota ASC
                """)
                .query((rs, rowNum) -> new BasisRow(
                        rs.getLong("id"), rs.getInt("no_anggota"), rs.getString("nama"),
                        Math.max(0L, rs.getLong("modal_basis"))
                ))
                .list();

        Map<Long, Long> interestPaidByMember = new HashMap<>();
        jdbc.sql("""
                SELECT l.member_id, COALESCE(SUM(lp.bayar_bunga), 0) AS sum_bunga
                FROM loan_payments lp
                JOIN loans l ON l.id = lp.loan_id
                JOIN members m ON m.id = l.member_id
                WHERE lp.fiscal_year = :fy AND lp.status = 'POSTED' AND m.status = 'AKTIF'
                GROUP BY l.member_id
                """)
                .param("fy", fiscalYear)
                .query((rs, rowNum) -> {
                    interestPaidByMember.put(rs.getLong("member_id"), Math.max(0L, rs.getLong("sum_bunga")));
                    return null;
                })
                .list();

        long totalInterestBasis = interestPaidByMember.values().stream().mapToLong(Long::longValue).sum();
        Map<Long, Long> jasaBasisByMember = interestPaidByMember;
        if (totalInterestBasis == 0L) {
            // Fallback to remaining loan principal if no YTD interest payments recorded yet
            Map<Long, Long> loanBasis = new HashMap<>();
            jdbc.sql("""
                    SELECT l.member_id, COALESCE(SUM(l.sisa_pokok), 0) AS sum_sisa
                    FROM loans l
                    JOIN members m ON m.id = l.member_id
                    WHERE l.status = 'BERJALAN' AND m.status = 'AKTIF'
                    GROUP BY l.member_id
                    """)
                    .query((rs, rowNum) -> {
                        loanBasis.put(rs.getLong("member_id"), Math.max(0L, rs.getLong("sum_sisa")));
                        return null;
                    })
                    .list();
            jasaBasisByMember = loanBasis;
            totalInterestBasis = loanBasis.values().stream().mapToLong(Long::longValue).sum();
        }

        long totalModalBasis = activeMembers.stream().mapToLong(BasisRow::modalBasis).sum();

        long[] jmShares = allocateProportional(jasaModalAmt, activeMembers.stream().mapToLong(BasisRow::modalBasis).toArray(), totalModalBasis);
        long[] jaRawBasis = new long[activeMembers.size()];
        long activeJasaBasisSum = 0L;
        for (int i = 0; i < activeMembers.size(); i++) {
            jaRawBasis[i] = jasaBasisByMember.getOrDefault(activeMembers.get(i).memberId(), 0L);
            activeJasaBasisSum += jaRawBasis[i];
        }
        totalInterestBasis = activeJasaBasisSum;
        long[] jaShares = allocateProportional(jasaAnggotaAmt, jaRawBasis, totalInterestBasis);

        // If no eligible Jasa Anggota basis at all, roll Jasa Anggota pool into Dana Cadangan
        long effectiveJasaModal = (totalModalBasis > 0) ? jasaModalAmt : 0L;
        long effectiveJasaAnggota = (totalInterestBasis > 0) ? jasaAnggotaAmt : 0L;
        if (totalModalBasis == 0) danaCadanganAmt += jasaModalAmt;
        if (totalInterestBasis == 0) danaCadanganAmt += jasaAnggotaAmt;

        List<MemberShuShare> shares = new ArrayList<>(activeMembers.size());
        for (int i = 0; i < activeMembers.size(); i++) {
            BasisRow bm = activeMembers.get(i);
            Money jm = Money.of(jmShares[i]);
            Money ja = Money.of(jaShares[i]);
            shares.add(new MemberShuShare(
                    bm.memberId(), bm.noAnggota(), bm.nama(),
                    Money.of(bm.modalBasis()), Money.of(jaRawBasis[i]),
                    jm, ja, jm.plus(ja)
            ));
        }

        return new ShuAllocationPlan(
                fiscalYear, alreadyPosted, closed, shuBersih,
                Money.of(effectiveJasaModal),
                Money.of(effectiveJasaAnggota),
                Money.of(danaCadanganAmt),
                Money.of(danaPengurusAmt),
                Money.of(danaKaryawanAmt),
                Money.of(danaPendidikanAmt),
                Money.of(danaSosialAmt),
                Money.of(danaDaerahAmt),
                Money.of(insentifAmt),
                shares
        );
    }

    @Transactional
    public ShuCloseResult postShuCapitalizationAndClose(
            int fiscalYear, LocalDate closingDate, boolean closeAndRollForward, String actor
    ) {
        if (isFiscalYearClosed(fiscalYear)) {
            throw new DomainException("Tahun buku " + fiscalYear + " sudah ditutup.");
        }
        if (isShuAlreadyPosted(fiscalYear)) {
            throw new DomainException("Kapitalisasi SHU RAT untuk tahun buku " + fiscalYear + " sudah pernah diposting.");
        }
        ShuAllocationPlan plan = simulateShu(fiscalYear);
        if (!plan.shuBersih().isPositive()) {
            throw new DomainException("SHU Bersih tahun buku " + fiscalYear + " tidak positif (" + plan.shuBersih().formatRupiah() + ").");
        }
        LocalDate postDate = closingDate == null ? LocalDate.of(fiscalYear, 12, 31) : closingDate;
        String voucherNo = String.format("RAT-SHU-%d-%d", fiscalYear, System.nanoTime() % 1_000_000L);

        // Build strictly non-cash SHU capitalization journal (ZERO cash/bank lines!)
        List<JournalLine> lines = new ArrayList<>();
        lines.add(JournalLine.debit(AccountCode.SHU_TAHUN_BERJALAN.code(), plan.shuBersih(), null,
                "Pembagian SHU RAT Tahun Buku " + fiscalYear));

        int capitalizedCount = 0;
        for (MemberShuShare s : plan.memberShares()) {
            if (s.totalShare().isPositive()) {
                lines.add(JournalLine.credit(AccountCode.SIMPANAN_SUKARELA.code(), s.totalShare(), s.memberId(),
                        "Kapitalisasi SHU RAT #" + String.format("%03d", s.noAnggota())));
                jdbc.sql("""
                        UPDATE member_savings
                        SET simpanan_sukarela = simpanan_sukarela + :delta, updated_at = :now
                        WHERE member_id = :mid
                        """)
                        .param("delta", s.totalShare().rupiah())
                        .param("now", Instant.now().toString())
                        .param("mid", s.memberId())
                        .update();
                capitalizedCount++;
            }
        }

        addCreditIfPositive(lines, AccountCode.DANA_CADANGAN.code(), plan.danaCadangan(), "Alokasi SHU — Dana Cadangan");
        addCreditIfPositive(lines, AccountCode.DANA_PENGURUS.code(), plan.danaPengurus(), "Alokasi SHU — Dana Pengurus");
        addCreditIfPositive(lines, AccountCode.DANA_KARYAWAN.code(), plan.danaKaryawan(), "Alokasi SHU — Dana Karyawan");
        addCreditIfPositive(lines, AccountCode.DANA_PENDIDIKAN.code(), plan.danaPendidikan(), "Alokasi SHU — Dana Pendidikan");
        addCreditIfPositive(lines, AccountCode.DANA_SOSIAL.code(), plan.danaSosial(), "Alokasi SHU — Dana Sosial");
        addCreditIfPositive(lines, AccountCode.DANA_PEMB_DAERAH.code(), plan.danaPembDaerah(), "Alokasi SHU — Dana Pemb. Daerah Kerja");
        addCreditIfPositive(lines, AccountCode.PENYISIHAN_INSENTIF.code(), plan.penyisihanInsentif(), "Alokasi SHU — Penyisihan Insentif P & BP");

        accountingService.postJournal(JournalEntry.create(
                voucherNo, postDate, fiscalYear, "SHU_CAPITALIZATION",
                "Kapitalisasi SHU RAT TA " + fiscalYear + " (Non-Tunai ke Simpanan Sukarela & 7 Pos Dana)",
                "SHU_RAT", String.valueOf(fiscalYear), actor, lines
        ));

        String openingVoucherNext = null;
        if (closeAndRollForward) {
            int nextYear = fiscalYear + 1;
            NeracaSnapshot closing = accountingService.getNeracaSnapshot(fiscalYear);
            if (!closing.isBalanced()) {
                throw new DomainException("Neraca penutupan tidak seimbang (Selisih " + closing.selisih().formatRupiah() + ").");
            }

            jdbc.sql("UPDATE fiscal_years SET status = 'CLOSED', closed_at = :now WHERE fiscal_year = :fy")
                    .param("now", Instant.now().toString())
                    .param("fy", fiscalYear)
                    .update();

            Long existsNext = jdbc.sql("SELECT COUNT(*) FROM fiscal_years WHERE fiscal_year = :ny")
                    .param("ny", nextYear).query(Long.class).single();
            if (existsNext == null || existsNext == 0L) {
                jdbc.sql("INSERT INTO fiscal_years (fiscal_year, status) VALUES (:ny, 'OPEN')")
                        .param("ny", nextYear).update();
            }

            List<JournalLine> openLines = new ArrayList<>();
            for (AccountLine a : closing.assets()) {
                addSignedOpeningLine(openLines, a, true, nextYear);
            }
            // Roll 2307 (current-year Penyisihan Insentif) into 2306 (Sisa Insentif) for next year
            Money combinedInsentif = Money.ZERO;
            for (AccountLine l : closing.liabilitiesAndReserves()) {
                if (AccountCode.PENYISIHAN_INSENTIF.code().equals(l.code())
                        || AccountCode.PENYISIHAN_INSENTIF_BERJALAN.code().equals(l.code())) {
                    combinedInsentif = combinedInsentif.plus(l.balance());
                } else {
                    addSignedOpeningLine(openLines, l, false, nextYear);
                }
            }
            if (!combinedInsentif.isZero()) {
                addSignedOpeningLine(openLines,
                        new AccountLine(AccountCode.PENYISIHAN_INSENTIF.code(),
                                "Sisa Insentif Pengurus dan Pengawas", combinedInsentif),
                        false, nextYear);
            }
            for (AccountLine e : closing.equities()) {
                addSignedOpeningLine(openLines, e, false, nextYear);
            }
            if (!openLines.isEmpty()) {
                openingVoucherNext = "SA-" + nextYear + "-OPEN";
                accountingService.postJournal(JournalEntry.create(
                        openingVoucherNext,
                        LocalDate.of(nextYear, 1, 1),
                        nextYear,
                        "OPENING_BALANCE",
                        "Saldo Awal Tahun Buku " + nextYear + " (Roll-Forward dari TA " + fiscalYear + ")",
                        "FISCAL_CLOSE",
                        String.valueOf(fiscalYear),
                        actor,
                        openLines
                ));
            }
        }

        return new ShuCloseResult(voucherNo, capitalizedCount, plan.shuBersih(), closeAndRollForward, openingVoucherNext);
    }

    private void addSignedOpeningLine(List<JournalLine> lines, AccountLine line, boolean normalDebit, int nextYear) {
        long amt = line.balance().rupiah();
        if (amt == 0L) return;
        String memo = "Saldo Awal " + nextYear + " — " + line.name();
        if (normalDebit) {
            if (amt > 0) lines.add(JournalLine.debit(line.code(), Money.of(amt), null, memo));
            else lines.add(JournalLine.credit(line.code(), Money.of(-amt), null, memo));
        } else {
            if (amt > 0) lines.add(JournalLine.credit(line.code(), Money.of(amt), null, memo));
            else lines.add(JournalLine.debit(line.code(), Money.of(-amt), null, memo));
        }
    }

    private void addCreditIfPositive(List<JournalLine> lines, String code, Money amount, String memo) {
        if (amount != null && amount.isPositive()) {
            lines.add(JournalLine.credit(code, amount, null, memo));
        }
    }

    private boolean isProvisionAlreadyPosted(int fiscalYear) {
        Long cnt = jdbc.sql("""
                SELECT COUNT(*) FROM journals
                WHERE fiscal_year = :fy AND journal_type = 'YEAR_END_PROVISION' AND status = 'POSTED'
                """)
                .param("fy", fiscalYear).query(Long.class).single();
        return cnt != null && cnt > 0;
    }

    private boolean isShuAlreadyPosted(int fiscalYear) {
        Long cnt = jdbc.sql("""
                SELECT COUNT(*) FROM journals
                WHERE fiscal_year = :fy AND journal_type = 'SHU_CAPITALIZATION' AND status = 'POSTED'
                """)
                .param("fy", fiscalYear).query(Long.class).single();
        return cnt != null && cnt > 0;
    }

    private boolean isFiscalYearClosed(int fiscalYear) {
        var opt = jdbc.sql("SELECT status FROM fiscal_years WHERE fiscal_year = :fy")
                .param("fy", fiscalYear).query(String.class).optional();
        return opt.map("CLOSED"::equalsIgnoreCase).orElse(false);
    }

    private long pct(long total, double percent) {
        return Math.round(total * (percent / 100.0));
    }

    private long[] allocateProportional(long pool, long[] bases, long totalBasis) {
        long[] out = new long[bases.length];
        if (pool <= 0 || totalBasis <= 0) return out;
        long sum = 0L;
        int lastPositiveIdx = -1;
        for (int i = 0; i < bases.length; i++) {
            if (bases[i] > 0) {
                out[i] = Math.round((double) pool * bases[i] / totalBasis);
                sum += out[i];
                lastPositiveIdx = i;
            }
        }
        long diff = pool - sum;
        if (diff != 0 && lastPositiveIdx >= 0) {
            out[lastPositiveIdx] = Math.max(0L, out[lastPositiveIdx] + diff);
        }
        return out;
    }

    public record YearEndProvisionPreview(
            int fiscalYear,
            boolean alreadyPosted,
            boolean fiscalYearClosed,
            double pphFinalPersen,
            Money defaultPphBase,
            Money pphFinalAmount,
            double insentifPpPersen,
            Money defaultInsentifBase,
            Money insentifPpAmount,
            Money shuSebelumProvisi,
            Money shuSetelahProvisi
    ) {}

    public record YearEndProvisionResult(
            String voucherNo,
            Money pphFinal,
            Money insentifPp,
            Money shuBersihAfter
    ) {}

    public record ShuCloseResult(
            String shuVoucherNo,
            int capitalizedMembers,
            Money totalShu,
            boolean yearClosed,
            String openingVoucherNextYear
    ) {}
}
