package id.kopds.kopkokobow;

import id.kopds.kopkokobow.accounting.application.AccountingService;
import id.kopds.kopkokobow.accounting.domain.AccountCode;
import id.kopds.kopkokobow.accounting.domain.JournalEntry;
import id.kopds.kopkokobow.accounting.domain.JournalLine;
import id.kopds.kopkokobow.membership.domain.LoketReceiptSummary;
import id.kopds.kopkokobow.membership.domain.LoketRepository;
import id.kopds.kopkokobow.reporting.application.ExcelMigrationService;
import id.kopds.kopkokobow.reporting.application.ExcelMigrationService.DuesRepairSummary;
import id.kopds.kopkokobow.reporting.application.ReportingQueryService;
import id.kopds.kopkokobow.reporting.domain.DuesCoverageAllocator;
import id.kopds.kopkokobow.reporting.domain.DuesCoverageAllocator.AllocatedDuesSlot;
import id.kopds.kopkokobow.reporting.domain.DuesCoverageAllocator.CashDuesPayment;
import id.kopds.kopkokobow.reporting.domain.KontrolHutangRow;
import id.kopds.kopkokobow.reporting.domain.KontrolIuranRow;
import id.kopds.kopkokobow.reporting.domain.KontrolWajibRow;
import id.kopds.kopkokobow.reporting.domain.MonthPayStatus;
import id.kopds.kopkokobow.shared.domain.Money;
import id.kopds.kopkokobow.shared.domain.MonthRangeFormatter;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class DuesCoverageAndKontrolTest {

    @Autowired
    private ExcelMigrationService migrationService;

    @Autowired
    private ReportingQueryService reportingService;

    @Autowired
    private AccountingService accountingService;

    @Autowired
    private LoketRepository loketRepository;

    @Autowired
    private JdbcClient jdbc;

    @Test
    void allocatorHandlesAllReal2026DuesPatterns() {
        // #002 Komang Karmanta: single 12-month lump sum in July
        List<AllocatedDuesSlot> karmanta = DuesCoverageAllocator.allocateForMember(
                List.of(new CashDuesPayment(7, 180_000, 180_000, "2026-07-31", 675L)),
                15_000, 15_000
        );
        assertEquals(12, karmanta.size());
        assertEquals(1, karmanta.getFirst().periodMonth());
        assertEquals(12, karmanta.getLast().periodMonth());
        assertTrue(karmanta.stream().allMatch(s -> s.wajibAmount() == 15_000 && s.daukAmount() == 15_000));
        assertTrue(karmanta.stream().allMatch(s -> "2026-07-31".equals(s.paidDate()) && Long.valueOf(675L).equals(s.journalId())));

        // #001 I Gede Suweca: 10-month lump sum in Feb
        List<AllocatedDuesSlot> suweca = DuesCoverageAllocator.allocateForMember(
                List.of(new CashDuesPayment(2, 150_000, 150_000, "2026-02-28", 10L)),
                15_000, 15_000
        );
        assertEquals(10, suweca.size());
        assertEquals(1, suweca.getFirst().periodMonth());
        assertEquals(10, suweca.getLast().periodMonth());
        assertTrue(suweca.stream().allMatch(s -> "2026-02-28".equals(s.paidDate())));

        // #003 Ketut Irawan: 150k in Feb + 30k in Mar -> 1..10 (Feb) + 11..12 (Mar)
        List<AllocatedDuesSlot> irawan = DuesCoverageAllocator.allocateForMember(
                List.of(
                        new CashDuesPayment(3, 30_000, 30_000, "2026-03-31", 20L),
                        new CashDuesPayment(2, 150_000, 150_000, "2026-02-28", 11L)
                ),
                15_000, 15_000
        );
        assertEquals(12, irawan.size());
        for (int i = 0; i < 10; i++) {
            assertEquals(i + 1, irawan.get(i).periodMonth());
            assertEquals("2026-02-28", irawan.get(i).paidDate());
        }
        for (int i = 10; i < 12; i++) {
            assertEquals(i + 1, irawan.get(i).periodMonth());
            assertEquals("2026-03-31", irawan.get(i).paidDate());
        }

        // #052 Made Paid: Jan-Aug 15k + Sep 60k -> 1..12
        List<AllocatedDuesSlot> madePaid = DuesCoverageAllocator.allocateForMember(
                List.of(
                        new CashDuesPayment(1, 15_000, 15_000, "2026-01-31", 1L),
                        new CashDuesPayment(2, 15_000, 15_000, "2026-02-28", 2L),
                        new CashDuesPayment(3, 15_000, 15_000, "2026-03-31", 3L),
                        new CashDuesPayment(4, 15_000, 15_000, "2026-04-30", 4L),
                        new CashDuesPayment(5, 15_000, 15_000, "2026-05-31", 5L),
                        new CashDuesPayment(6, 15_000, 15_000, "2026-06-30", 6L),
                        new CashDuesPayment(7, 15_000, 15_000, "2026-07-31", 7L),
                        new CashDuesPayment(8, 15_000, 15_000, "2026-08-31", 8L),
                        new CashDuesPayment(9, 60_000, 60_000, "2026-09-30", 9L)
                ),
                15_000, 15_000
        );
        assertEquals(12, madePaid.size());
        assertEquals(12, madePaid.getLast().periodMonth());
        assertEquals("2026-09-30", madePaid.get(8).paidDate());
        assertEquals("2026-09-30", madePaid.get(11).paidDate());

        // #181 Dewa Nyoman Artika: Mar 15k + Apr 30k + Jul 120k -> 1 (Mar), 2..3 (Apr), 4..11 (Jul)
        List<AllocatedDuesSlot> artika = DuesCoverageAllocator.allocateForMember(
                List.of(
                        new CashDuesPayment(3, 15_000, 15_000, "2026-03-31", 30L),
                        new CashDuesPayment(4, 30_000, 30_000, "2026-04-30", 31L),
                        new CashDuesPayment(7, 120_000, 120_000, "2026-07-31", 32L)
                ),
                15_000, 15_000
        );
        assertEquals(11, artika.size());
        assertEquals("2026-03-31", artika.get(0).paidDate());
        assertEquals("2026-04-30", artika.get(1).paidDate());
        assertEquals("2026-04-30", artika.get(2).paidDate());
        assertEquals("2026-07-31", artika.get(3).paidDate());
        assertEquals("2026-07-31", artika.get(10).paidDate());

        // #254 Kadek Sudiartha: strictly 15k in Jan-Mar and Jun-Sep -> keeps Apr-May gap
        List<AllocatedDuesSlot> sudiartha = DuesCoverageAllocator.allocateForMember(
                List.of(
                        new CashDuesPayment(1, 15_000, 15_000, "2026-01-31", 1L),
                        new CashDuesPayment(2, 15_000, 15_000, "2026-02-28", 2L),
                        new CashDuesPayment(3, 15_000, 15_000, "2026-03-31", 3L),
                        new CashDuesPayment(6, 15_000, 15_000, "2026-06-30", 6L),
                        new CashDuesPayment(7, 15_000, 15_000, "2026-07-31", 7L),
                        new CashDuesPayment(8, 15_000, 15_000, "2026-08-31", 8L),
                        new CashDuesPayment(9, 15_000, 15_000, "2026-09-30", 9L)
                ),
                15_000, 15_000
        );
        assertEquals(List.of(1, 2, 3, 6, 7, 8, 9), sudiartha.stream().map(AllocatedDuesSlot::periodMonth).toList());

        // #267 Ketut Mutiara Rini: equalization payment 2,595,000 / 2,880,000 in March
        List<AllocatedDuesSlot> newMember = DuesCoverageAllocator.allocateForMember(
                List.of(new CashDuesPayment(3, 2_595_000, 2_880_000, "2026-03-31", 99L)),
                15_000, 15_000
        );
        assertEquals(12, newMember.size());
        assertEquals(2_595_000L, newMember.stream().mapToLong(AllocatedDuesSlot::wajibAmount).sum());
        assertEquals(2_880_000L, newMember.stream().mapToLong(AllocatedDuesSlot::daukAmount).sum());
        AllocatedDuesSlot marchSlot = newMember.stream().filter(s -> s.periodMonth() == 3).findFirst().orElseThrow();
        assertEquals(2_595_000L - 11 * 15_000L, marchSlot.wajibAmount());
        assertEquals(2_880_000L - 11 * 15_000L, marchSlot.daukAmount());
        assertTrue(newMember.stream().filter(s -> s.periodMonth() != 3)
                .allMatch(s -> s.wajibAmount() == 15_000 && s.daukAmount() == 15_000));
    }

    @Test
    void formattedMonthsCompactsContiguousRanges() {
        assertEquals("-", summaryWithMonths(List.of()).formattedMonths());
        assertEquals("Jan, Feb", summaryWithMonths(List.of(2, 1)).formattedMonths());
        assertEquals("Jan-Des (12 bln)", summaryWithMonths(List.of(1,2,3,4,5,6,7,8,9,10,11,12)).formattedMonths());
        assertEquals("Jan-Okt (10 bln)", summaryWithMonths(List.of(1,2,3,4,5,6,7,8,9,10)).formattedMonths());
        assertEquals("Jan-Mar, Jun, Jul", summaryWithMonths(List.of(7, 1, 2, 3, 6)).formattedMonths());
    }

    @Test
    void repairIsIdempotentAndSeparatesCashMonthFromCoverageMonth() {
        // Ensure deterministic Rp 15.000 monthly rates inside this @Transactional test (PolicySettingsTest mutates shared H2)
        jdbc.sql("UPDATE app_settings SET setting_value = '15000' WHERE setting_key IN ('iuran.wajib_bulanan', 'iuran.dauk_bulanan')").update();

        long mKarmanta = insertMember(9002, "KOMANG KARMANTA TEST", "2025-12-31");
        long mNew = insertMember(9267, "KETUT MUTIARA TEST", "2026-03-01");
        long mRegular = insertMember(9254, "KADEK SUDIARTHA TEST", "2025-12-31");

        long jKarmanta = postDuesJournal("BKM-T-KARMANTA", LocalDate.of(2026, 7, 31), mKarmanta, 180_000, 180_000);
        long jNew = postDuesJournal("BKM-T-NEW", LocalDate.of(2026, 3, 31), mNew, 2_595_000, 2_880_000);

        jdbc.sql("""
                INSERT INTO dues_payments (member_id, fiscal_year, period_month, wajib_amount, dauk_amount, paid_date, journal_id, status)
                VALUES (:mid, 2026, 7, 180000, 180000, '2026-07-31', :jid, 'POSTED')
                """).param("mid", mKarmanta).param("jid", jKarmanta).update();
        jdbc.sql("""
                INSERT INTO dues_payments (member_id, fiscal_year, period_month, wajib_amount, dauk_amount, paid_date, journal_id, status)
                VALUES (:mid, 2026, 3, 2595000, 2880000, '2026-03-31', :jid, 'POSTED')
                """).param("mid", mNew).param("jid", jNew).update();
        for (int pm : new int[]{1, 2, 3, 6, 7, 8, 9}) {
            long jReg = postDuesJournal("BKM-T-REG-" + pm, LocalDate.of(2026, pm, 28), mRegular, 15_000, 15_000);
            jdbc.sql("""
                    INSERT INTO dues_payments (member_id, fiscal_year, period_month, wajib_amount, dauk_amount, paid_date, journal_id, status)
                    VALUES (:mid, 2026, :pm, 15000, 15000, :pd, :jid, 'POSTED')
                    """)
                    .param("mid", mRegular)
                    .param("pm", pm)
                    .param("pd", String.format("2026-%02d-28", pm))
                    .param("jid", jReg)
                    .update();
        }

        DuesRepairSummary first = migrationService.repairLumpSumDuesCoverage(2026);
        assertTrue(first.membersRepaired() >= 2,
                "Expected at least our 2 lump-sum test members to be repaired, got " + first.membersRepaired());
        assertEquals(first.totalWajibBefore(), first.totalWajibAfter());
        assertEquals(first.totalDaukBefore(), first.totalDaukAfter());

        // Second run must be completely idempotent (even for #9267 whose March slot exceeds 15,000)
        DuesRepairSummary second = migrationService.repairLumpSumDuesCoverage(2026);
        assertEquals(0, second.membersRepaired());
        assertEquals(first.rowsAfter(), second.rowsAfter());

        // Kontrol Wajib sees coverage months: Karmanta & New Member are 12/12 PAID; Sudiartha keeps Apr-May gap
        List<KontrolWajibRow> wajibRows = reportingService.getKontrolWajib(2026, 12, 15_000L);
        KontrolWajibRow kwKarmanta = wajibRows.stream().filter(r -> r.noAnggota() == 9002).findFirst().orElseThrow();
        assertEquals(12, kwKarmanta.paidMonthsCount());
        assertEquals(0, kwKarmanta.unpaidMonthsCount());
        assertFalse(kwKarmanta.unpaidInRefMonth());
        assertNotNull(kwKarmanta.paidDatesPerMonth());
        assertEquals(12, kwKarmanta.paidDatesPerMonth().length);
        for (int i = 0; i < 12; i++) {
            assertEquals("2026-07-31", kwKarmanta.paidDatesPerMonth()[i]);
        }

        KontrolWajibRow kwNew = wajibRows.stream().filter(r -> r.noAnggota() == 9267).findFirst().orElseThrow();
        assertEquals(12, kwNew.paidMonthsCount());
        assertEquals(0, kwNew.unpaidMonthsCount());

        KontrolWajibRow kwReg = wajibRows.stream().filter(r -> r.noAnggota() == 9254).findFirst().orElseThrow();
        assertEquals(7, kwReg.paidMonthsCount());
        assertEquals(MonthPayStatus.UNPAID, kwReg.monthStatuses()[3]);
        assertEquals(MonthPayStatus.UNPAID, kwReg.monthStatuses()[4]);

        // Kontrol Iuran groups by paid_date (cash receipt month): Karmanta shows 180k in July only!
        List<KontrolIuranRow> iuranRows = reportingService.getKontrolIuranMatrix(2026);
        KontrolIuranRow kiKarmanta = iuranRows.stream().filter(r -> r.noAnggota() == 9002).findFirst().orElseThrow();
        assertEquals(180_000L, kiKarmanta.wajibPerMonth()[6]);
        assertEquals(180_000L, kiKarmanta.daukPerMonth()[6]);
        assertEquals(0L, kiKarmanta.wajibPerMonth()[0]);
    }

    @Test
    void kontrolHutangHandlesLunasRegulerRapelAndJangkaPendek() {
        long mId = insertMember(9501, "PEMINJAM TEST", "2024-01-01");

        // 1. LUNAS loan with gap before payoff
        long lLunas = insertLoan(mId, "PK-T-LUNAS", "REGULER", 25_000_000, "2024-05-01", 25, 1_000_000, 0, "LUNAS");
        insertLoanPay(lLunas, 2026, 2, "2026-02-28", 1_000_000, 375_000, 6_000_000, false);
        insertLoanPay(lLunas, 2026, 3, "2026-03-31", 6_000_000, 375_000, 0, true);

        // 2. REGULER rapel (#162 style): Apr 5x ATB + May-Sep 1x ATB -> 0 unpaid in Sep
        long lRapelFull = insertLoan(mId, "PK-T-RAPEL-OK", "REGULER", 25_000_000, "2024-07-01", 40, 625_000, 8_750_000, "BERJALAN");
        insertLoanPay(lRapelFull, 2026, 4, "2026-04-30", 3_125_000, 750_000, 11_875_000, false);
        for (int m = 5; m <= 9; m++) {
            insertLoanPay(lRapelFull, 2026, m, String.format("2026-%02d-28", m), 625_000, 375_000, 11_875_000 - (m - 4) * 625_000L, false);
        }

        // 3. REGULER partial rapel (#036 style): Jan, Feb, May 3x ATB -> covers Jan-May, leaves Jun-Sep (4 unpaid)
        long lRapelPart = insertLoan(mId, "PK-T-RAPEL-PART", "REGULER", 20_000_000, "2025-06-01", 32, 625_000, 14_375_000, "BERJALAN");
        insertLoanPay(lRapelPart, 2026, 1, "2026-01-31", 625_000, 300_000, 16_875_000, false);
        insertLoanPay(lRapelPart, 2026, 2, "2026-02-28", 625_000, 300_000, 16_250_000, false);
        insertLoanPay(lRapelPart, 2026, 5, "2026-05-31", 1_875_000, 900_000, 14_375_000, false);

        // 4. JANGKA_PENDEK realized Sep 1X (matures Oct) -> NOT_DUE in Sep (0 unpaid)
        insertLoan(mId, "PK-T-JP", "JANGKA_PENDEK", 50_000_000, "2026-09-01", 1, 50_000_000, 50_000_000, "BERJALAN");

        List<KontrolHutangRow> rows = reportingService.getKontrolHutang(2026, 9, true);

        KontrolHutangRow rLunas = rows.stream().filter(r -> "PK-T-LUNAS".equals(r.noPk())).findFirst().orElseThrow();
        assertEquals(0, rLunas.unpaidMonthsCount());
        assertFalse(rLunas.unpaidInRefMonth());

        KontrolHutangRow rRapelFull = rows.stream().filter(r -> "PK-T-RAPEL-OK".equals(r.noPk())).findFirst().orElseThrow();
        assertEquals(0, rRapelFull.priorUnpaidMonthsCount());
        assertEquals(0, rRapelFull.unpaidMonthsCount());
        assertFalse(rRapelFull.unpaidInRefMonth());
        assertEquals(MonthPayStatus.PAID, rRapelFull.monthStatuses()[0]);
        assertEquals(0L, rRapelFull.totalPerMonth()[0]);

        KontrolHutangRow rRapelPart = rows.stream().filter(r -> "PK-T-RAPEL-PART".equals(r.noPk())).findFirst().orElseThrow();
        assertEquals(2, rRapelPart.priorUnpaidMonthsCount());
        assertEquals(4, rRapelPart.currentYearUnpaidMonthsCount());
        assertEquals(6, rRapelPart.unpaidMonthsCount());
        assertEquals(MonthPayStatus.PAID, rRapelPart.monthStatuses()[2]); // March covered by May rapel
        assertEquals(MonthPayStatus.PAID, rRapelPart.monthStatuses()[3]); // April covered by May rapel
        assertEquals(MonthPayStatus.UNPAID, rRapelPart.monthStatuses()[5]); // June still unpaid

        KontrolHutangRow rJp = rows.stream().filter(r -> "PK-T-JP".equals(r.noPk())).findFirst().orElseThrow();
        assertEquals(0, rJp.unpaidMonthsCount());
        assertEquals(MonthPayStatus.NOT_DUE, rJp.monthStatuses()[8]);
    }

    @Test
    void kontrolHutangAccumulatesUnpaidMonthsFromRealizationDate() {
        long mId = insertMember(9502, "PEMINJAM MULTI TAHUN", "2024-01-01");

        // 1. Carryover loan past maturity (uncapped): realized Jan 2025, 10X, ATB 1M, sisa 7M (3 paid in 2025, 0 in 2026)
        // Due Feb-Dec 2025 (11) - 3 paid = 8 prior unpaid + Jan-Oct 2026 (10) = 18 total unpaid
        insertLoan(mId, "PK-T-OVERDUE", "REGULER", 10_000_000, "2025-01-10", 10, 1_000_000, 7_000_000, "BERJALAN");

        // 2. December prior-year realization: firstDueYM = 2026-01 -> 0 prior unpaid
        insertLoan(mId, "PK-T-DEC25", "REGULER", 10_000_000, "2025-12-15", 10, 1_000_000, 10_000_000, "BERJALAN");

        // 3. Multi-year DB loan_payments: realized Jun 2025 (6 due months Jul-Dec 2025).
        // Explicit 2025 DB rows: Jul (pokok+bunga) and Aug (bunga-only) -> 2 paid months in 2025 -> 4 prior unpaid
        // No double-counting of pre-system principal (pokok_awal - sisa_pokok == allTimeDbPokok == 1M)
        long lMulti = insertLoan(mId, "PK-T-MULTIY", "REGULER", 10_000_000, "2025-06-01", 10, 1_000_000, 9_000_000, "BERJALAN");
        insertLoanPay(lMulti, 2025, 7, "2025-07-28", 1_000_000, 150_000, 9_000_000, false);
        insertLoanPay(lMulti, 2025, 8, "2025-08-28", 0, 150_000, 9_000_000, false);

        // 4. Carryover loan up-to-date in prior year (6 due Jul-Dec 2025, 6 paid = 6M), missed only 2026 months
        insertLoan(mId, "PK-T-CURRENT25", "REGULER", 12_000_000, "2025-06-01", 12, 1_000_000, 6_000_000, "BERJALAN");

        List<KontrolHutangRow> rows = reportingService.getKontrolHutang(2026, 10, false);

        KontrolHutangRow rOver = rows.stream().filter(r -> "PK-T-OVERDUE".equals(r.noPk())).findFirst().orElseThrow();
        assertEquals(8, rOver.priorUnpaidMonthsCount());
        assertEquals(10, rOver.currentYearUnpaidMonthsCount());
        assertEquals(18, rOver.unpaidMonthsCount());
        assertTrue(rOver.pastMaturity());

        KontrolHutangRow rDec = rows.stream().filter(r -> "PK-T-DEC25".equals(r.noPk())).findFirst().orElseThrow();
        assertEquals(0, rDec.priorUnpaidMonthsCount());
        assertEquals(10, rDec.unpaidMonthsCount());

        KontrolHutangRow rMulti = rows.stream().filter(r -> "PK-T-MULTIY".equals(r.noPk())).findFirst().orElseThrow();
        assertEquals(4, rMulti.priorUnpaidMonthsCount());
        assertEquals(10, rMulti.currentYearUnpaidMonthsCount());
        assertEquals(14, rMulti.unpaidMonthsCount());

        KontrolHutangRow rCur25 = rows.stream().filter(r -> "PK-T-CURRENT25".equals(r.noPk())).findFirst().orElseThrow();
        assertEquals(0, rCur25.priorUnpaidMonthsCount());
        assertEquals(10, rCur25.unpaidMonthsCount());
    }

    @Test
    void monthRangeFormatterHandlesCommonRangesAndDates() {
        assertEquals("-", MonthRangeFormatter.formatMonths(List.of(), true));
        assertEquals("Jan", MonthRangeFormatter.formatMonths(List.of(1), true));
        assertEquals("Jan, Feb", MonthRangeFormatter.formatMonths(List.of(2, 1), true));
        assertEquals("Jan-Des (12 bln)", MonthRangeFormatter.formatMonths(List.of(1,2,3,4,5,6,7,8,9,10,11,12), true));
        assertEquals("Jan-Des", MonthRangeFormatter.formatMonths(List.of(1,2,3,4,5,6,7,8,9,10,11,12), false));
        assertEquals("Jan-Mar, Jun-Sep", MonthRangeFormatter.formatMonths(List.of(1,2,3,6,7,8,9), true));

        boolean[] mask = new boolean[12];
        mask[0] = mask[1] = mask[2] = mask[5] = mask[6] = mask[7] = mask[8] = true;
        assertEquals("Jan-Mar, Jun-Sep", MonthRangeFormatter.formatMonthFlags(mask, true));

        assertEquals("31-07-2026", MonthRangeFormatter.formatShortDate("2026-07-31"));
        assertEquals("", MonthRangeFormatter.formatShortDate(null));
    }

    @Test
    void loketRecentReceiptsIncludesMigratedLoanPayments() {
        long mId = insertMember(9044, "DEWA GEDE ANOM TEST", "2025-12-31");
        postDuesJournal("BKM-IUR-T-044", LocalDate.of(2026, 3, 31), mId, 180_000, 180_000);

        accountingService.postJournal(JournalEntry.create(
                "BKM-ANG-T-044", LocalDate.of(2026, 4, 30), 2026, "LOAN_PAYMENT",
                "Angsuran PK-26-044-011", "LOAN_TEST", "PK-26-044-011", "test",
                List.of(
                        JournalLine.debit(AccountCode.KAS_TUNAI.code(), Money.of(1_950_000), mId, "Kas"),
                        JournalLine.credit(AccountCode.PIUTANG_SP.code(), Money.of(1_500_000), mId, "Pokok"),
                        JournalLine.credit(AccountCode.PENDAPATAN_BUNGA_SP.code(), Money.of(450_000), mId, "Bunga")
                )
        ));

        List<LoketReceiptSummary> recent = loketRepository.findRecentReceipts(mId, 2026, 30);
        assertEquals(2, recent.size());
        LoketReceiptSummary loanPay = recent.stream()
                .filter(r -> "BKM-ANG-T-044".equals(r.voucherNo()))
                .findFirst()
                .orElseThrow();
        assertEquals(Money.of(1_500_000), loanPay.totalPokokPinjaman());
        assertEquals(Money.of(450_000), loanPay.totalBungaPinjaman());
        assertEquals(Money.of(1_950_000), loanPay.grandTotal());
    }

    private long insertMember(int noAnggota, String nama, String tglGabung) {
        KeyHolder kh = new GeneratedKeyHolder();
        jdbc.sql("""
                INSERT INTO members (no_urut, no_anggota, nama, status, tgl_gabung)
                VALUES (:no, :no, :nama, 'AKTIF', :tgl)
                """)
                .param("no", noAnggota)
                .param("nama", nama)
                .param("tgl", tglGabung)
                .update(kh, "id");
        long id = kh.getKey().longValue();
        jdbc.sql("""
                INSERT INTO member_savings (member_id, simpanan_pokok, simpanan_wajib, swk, simpanan_sukarela, crpjak_dauk, updated_at)
                VALUES (:mid, 100000, 0, 0, 0, 0, '2026-01-01T00:00:00Z')
                """).param("mid", id).update();
        return id;
    }

    private long insertLoan(long memberId, String noPk, String type, long pokok, String tglRealisasi,
                            int tenor, long atb, long sisa, String status) {
        KeyHolder kh = new GeneratedKeyHolder();
        jdbc.sql("""
                INSERT INTO loans (member_id, no_pk, loan_type, pokok_awal, tgl_realisasi, tenor_bulan,
                                   suku_bunga_persen, atb_bulanan, sisa_pokok, status)
                VALUES (:mid, :pk, :type, :pokok, :tgl, :tenor, 1.5, :atb, :sisa, :status)
                """)
                .param("mid", memberId)
                .param("pk", noPk)
                .param("type", type)
                .param("pokok", pokok)
                .param("tgl", tglRealisasi)
                .param("tenor", tenor)
                .param("atb", atb)
                .param("sisa", sisa)
                .param("status", status)
                .update(kh, "id");
        return kh.getKey().longValue();
    }

    private void insertLoanPay(long loanId, int fy, int pm, String tgl, long pokok, long bunga, long sisa, boolean lunas) {
        jdbc.sql("""
                INSERT INTO loan_payments (loan_id, tgl_bayar, fiscal_year, period_month, bayar_pokok, bayar_bunga, atb_tercatat, sisa_setelah, is_pelunasan, status)
                VALUES (:lid, :tgl, :fy, :pm, :pokok, :bunga, :pokok, :sisa, :lunas, 'POSTED')
                """)
                .param("lid", loanId)
                .param("tgl", tgl)
                .param("fy", fy)
                .param("pm", pm)
                .param("pokok", pokok)
                .param("bunga", bunga)
                .param("sisa", sisa)
                .param("lunas", lunas ? 1 : 0)
                .update();
    }

    private long postDuesJournal(String voucherNo, LocalDate date, long memberId, long wajib, long dauk) {
        JournalEntry saved = accountingService.postJournal(JournalEntry.create(
                voucherNo, date, date.getYear(), "LOKET_COLLECTION",
                "Test iuran " + voucherNo, "DUES_TEST", voucherNo, "test",
                List.of(
                        JournalLine.debit(AccountCode.KAS_TUNAI.code(), Money.of(wajib + dauk), memberId, "Kas"),
                        JournalLine.credit(AccountCode.SIMPANAN_WAJIB.code(), Money.of(wajib), memberId, "Wajib"),
                        JournalLine.credit(AccountCode.CADANGAN_CRPJAK_DAUK.code(), Money.of(dauk), memberId, "DAUK")
                )
        ));
        return saved.id();
    }

    private static LoketReceiptSummary summaryWithMonths(List<Integer> months) {
        return new LoketReceiptSummary(
                1L, "BKM-1", LocalDate.of(2026, 7, 31), 2, "TEST", "1101",
                months, Money.ZERO, Money.ZERO, Money.ZERO, Money.ZERO, Money.ZERO, Money.ZERO, "POSTED"
        );
    }
}
