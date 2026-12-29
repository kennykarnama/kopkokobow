package id.kopds.kopkokobow;

import id.kopds.kopkokobow.accounting.application.AccountingService;
import id.kopds.kopkokobow.accounting.domain.AccountCode;
import id.kopds.kopkokobow.membership.application.LoketCollectionService;
import id.kopds.kopkokobow.membership.application.LoketCollectionService.CollectPaymentCmd;
import id.kopds.kopkokobow.membership.application.LoketCollectionService.LoanPaymentInput;
import id.kopds.kopkokobow.membership.application.MembershipService;
import id.kopds.kopkokobow.membership.application.MembershipService.RegisterMemberCmd;
import id.kopds.kopkokobow.membership.domain.DuesMonthStatus;
import id.kopds.kopkokobow.membership.domain.LoketReceiptSummary;
import id.kopds.kopkokobow.shared.domain.DomainException;
import id.kopds.kopkokobow.shared.domain.Money;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.test.context.ActiveProfiles;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
class LoketRapelFlowTest {

    @Autowired
    private MembershipService membershipService;

    @Autowired
    private LoketCollectionService loketService;

    @Autowired
    private AccountingService accountingService;

    @Autowired
    private JdbcClient jdbc;

    @Test
    void rapelMultiMonthInstallmentVoidAndFullPayoffMaintainExactZeroBalance() {
        // 1. Register test member #951 with zero initial monthly dues
        var reg = membershipService.registerMember(new RegisterMemberCmd(
                951, 951, "Wayan Rapel Uji", "081200000951", "Gianyar", LocalDate.of(2026, 1, 2),
                Money.of(100_000), Money.ZERO, Money.ZERO, Money.ZERO,
                AccountCode.KAS_TUNAI.code(), "Test Rapel"
        ), "bendahara");
        Long memberId = reg.member().id();

        // Create active loan: 10.000.000, 20X, ATB 500.000, 1.5% flat = 150.000/mo
        KeyHolder kh = new GeneratedKeyHolder();
        jdbc.sql("""
                INSERT INTO loans (no_pk, member_id, loan_type, origin_category, pokok_awal, tgl_realisasi,
                                   tenor_bulan, suku_bunga_persen, atb_bulanan, sisa_pokok_awal_tahun, sisa_pokok, status)
                VALUES ('PK-LKT-951', :mid, 'REGULER', 'OPERATIONAL', 10000000, '2026-01-05',
                        20, 1.5, 500000, 0, 10000000, 'BERJALAN')
                """)
                .param("mid", memberId)
                .update(kh, "id");
        Long loanId = kh.getKey().longValue();

        // 2. Collect 3-month Rapel (Jan, Feb, Mar) + Normal Loan (500k + 150k) + Sukarela 100k = 840k
        LoketReceiptSummary receipt1 = loketService.collectPayment(new CollectPaymentCmd(
                memberId, 2026, LocalDate.of(2026, 3, 15), AccountCode.KAS_TUNAI.code(),
                List.of(1, 2, 3),
                Money.of(15_000), Money.of(15_000), Money.of(100_000),
                List.of(new LoanPaymentInput(loanId, Money.of(500_000), Money.of(150_000)))
        ), "kasir");

        assertEquals(Money.of(840_000), receipt1.grandTotal());
        assertEquals(List.of(1, 2, 3), receipt1.paidMonths());

        var ctxAfter = loketService.loadMemberContext(memberId, 2026);
        assertTrue(ctxAfter.duesMatrix().get(0).paid());
        assertTrue(ctxAfter.duesMatrix().get(1).paid());
        assertTrue(ctxAfter.duesMatrix().get(2).paid());
        assertFalse(ctxAfter.duesMatrix().get(3).paid());
        assertEquals(Money.of(45_000), ctxAfter.member().savings().simpananWajib());
        assertEquals(Money.of(45_000), ctxAfter.member().savings().crpjakDauk());
        assertEquals(Money.of(100_000), ctxAfter.member().savings().simpananSukarela());
        assertEquals(Money.of(9_500_000), ctxAfter.activeLoans().getFirst().sisaPokok());
        assertBalanced();

        // 3. Re-paying month 2 must be rejected
        assertThrows(DomainException.class, () -> loketService.collectPayment(new CollectPaymentCmd(
                memberId, 2026, LocalDate.of(2026, 3, 20), AccountCode.KAS_TUNAI.code(),
                List.of(2),
                Money.of(15_000), Money.of(15_000), Money.ZERO,
                List.of()
        ), "kasir"));

        // 4. Void / Jurnal Balik receipt1 -> months 1..3 unpaid, savings & loan principal reverted!
        loketService.voidReceipt(receipt1.journalId(), "Salah pilih bulan", "bendahara");

        var ctxAfterVoid = loketService.loadMemberContext(memberId, 2026);
        for (DuesMonthStatus d : ctxAfterVoid.duesMatrix()) {
            assertFalse(d.paid(), "Bulan " + d.month() + " harus kembali belum lunas setelah Jurnal Balik");
        }
        assertEquals(Money.ZERO, ctxAfterVoid.member().savings().simpananWajib());
        assertEquals(Money.ZERO, ctxAfterVoid.member().savings().crpjakDauk());
        assertEquals(Money.ZERO, ctxAfterVoid.member().savings().simpananSukarela());
        assertEquals(Money.of(10_000_000), ctxAfterVoid.activeLoans().getFirst().sisaPokok());
        assertBalanced();

        // 5. Re-pay month 1 + Full Loan Payoff (10.000.000 + 150.000) -> loan becomes LUNAS
        LoketReceiptSummary payoff = loketService.collectPayment(new CollectPaymentCmd(
                memberId, 2026, LocalDate.of(2026, 4, 1), AccountCode.BANK_BRI.code(),
                List.of(1),
                Money.of(15_000), Money.of(15_000), Money.ZERO,
                List.of(new LoanPaymentInput(loanId, Money.of(10_000_000), Money.of(150_000)))
        ), "bendahara");
        assertEquals(Money.of(10_180_000), payoff.grandTotal());

        var ctxPaidOff = loketService.loadMemberContext(memberId, 2026);
        assertTrue(ctxPaidOff.duesMatrix().get(0).paid());
        assertTrue(ctxPaidOff.activeLoans().isEmpty(), "Pinjaman harus sudah berstatus LUNAS setelah pelunasan penuh");
        var payoffLoans = loketService.findLoansByJournalId(payoff.journalId());
        assertEquals(1, payoffLoans.size(), "findLoansByJournalId harus tetap mengembalikan pinjaman yang baru lunas");
        assertEquals("PK-LKT-951", payoffLoans.getFirst().noPk());
        assertEquals("LUNAS", payoffLoans.getFirst().status());
        long payoffAtb = jdbc.sql("SELECT atb_tercatat FROM loan_payments WHERE journal_id = :jid AND loan_id = :lid")
                .param("jid", payoff.journalId()).param("lid", loanId).query(Long.class).single();
        assertEquals(500_000L, payoffAtb, "Early full payoff with 1x interest must default ATB to 1x atb_bulanan");
        assertBalanced();
    }

    @Test
    void atbAutoCalculationAndManualOverride() {
        var reg = membershipService.registerMember(new RegisterMemberCmd(
                952, 952, "Made ATB Uji", "081200000952", "Denpasar", LocalDate.of(2026, 1, 2),
                Money.of(100_000), Money.ZERO, Money.ZERO, Money.ZERO,
                AccountCode.KAS_TUNAI.code(), "Test ATB"
        ), "bendahara");
        Long memberId = reg.member().id();

        // Loan: 10.000.000, 20X, atb_bulanan = 500.000, 1.5% flat = 150.000/mo
        KeyHolder kh = new GeneratedKeyHolder();
        jdbc.sql("""
                INSERT INTO loans (no_pk, member_id, loan_type, origin_category, pokok_awal, tgl_realisasi,
                                   tenor_bulan, suku_bunga_persen, atb_bulanan, sisa_pokok_awal_tahun, sisa_pokok, status)
                VALUES ('PK-ATB-952', :mid, 'REGULER', 'OPERATIONAL', 10000000, '2026-01-05',
                        20, 1.5, 500000, 0, 10000000, 'BERJALAN')
                """)
                .param("mid", memberId)
                .update(kh, "id");
        Long loanId = kh.getKey().longValue();

        // 1. Principal with Rp 0 interest -> default ATB == 0
        var rNoBunga = loketService.collectPayment(new CollectPaymentCmd(
                memberId, 2026, LocalDate.of(2026, 2, 10), AccountCode.KAS_TUNAI.code(),
                List.of(), Money.ZERO, Money.ZERO, Money.ZERO,
                List.of(new LoanPaymentInput(loanId, Money.of(500_000), Money.ZERO))
        ), "bendahara");
        assertEquals(0L, queryAtb(rNoBunga.journalId(), loanId));

        // 2. Multi-month rapel (2x pokok + 2x bunga) -> default ATB == 2 * 500_000 = 1_000_000
        var rRapel = loketService.collectPayment(new CollectPaymentCmd(
                memberId, 2026, LocalDate.of(2026, 3, 10), AccountCode.KAS_TUNAI.code(),
                List.of(), Money.ZERO, Money.ZERO, Money.ZERO,
                List.of(new LoanPaymentInput(loanId, Money.of(1_000_000), Money.of(300_000)))
        ), "bendahara");
        assertEquals(1_000_000L, queryAtb(rRapel.journalId(), loanId));

        // 3. Explicit manual override ATB persisted verbatim
        var rManual = loketService.collectPayment(new CollectPaymentCmd(
                memberId, 2026, LocalDate.of(2026, 4, 10), AccountCode.KAS_TUNAI.code(),
                List.of(), Money.ZERO, Money.ZERO, Money.ZERO,
                List.of(new LoanPaymentInput(loanId, Money.of(1_500_000), Money.of(150_000), Money.of(750_000)))
        ), "bendahara");
        assertEquals(750_000L, queryAtb(rManual.journalId(), loanId));

        // 4. Negative manual ATB rejected
        assertThrows(DomainException.class, () -> loketService.collectPayment(new CollectPaymentCmd(
                memberId, 2026, LocalDate.of(2026, 5, 10), AccountCode.KAS_TUNAI.code(),
                List.of(), Money.ZERO, Money.ZERO, Money.ZERO,
                List.of(new LoanPaymentInput(loanId, Money.of(500_000), Money.of(150_000), Money.of(-1)))
        ), "bendahara"));

        // 5. Early full payoff with 1x interest -> default ATB == 1 * 500_000
        var rPayoff = loketService.collectPayment(new CollectPaymentCmd(
                memberId, 2026, LocalDate.of(2026, 6, 10), AccountCode.KAS_TUNAI.code(),
                List.of(), Money.ZERO, Money.ZERO, Money.ZERO,
                List.of(new LoanPaymentInput(loanId, Money.of(7_000_000), Money.of(150_000)))
        ), "bendahara");
        assertEquals(500_000L, queryAtb(rPayoff.journalId(), loanId));

        assertBalanced();
    }

    private long queryAtb(Long journalId, Long loanId) {
        return jdbc.sql("SELECT atb_tercatat FROM loan_payments WHERE journal_id = :jid AND loan_id = :lid")
                .param("jid", journalId).param("lid", loanId).query(Long.class).single();
    }

    private void assertBalanced() {
        var neraca = accountingService.getNeracaSnapshot(2026);
        assertTrue(neraca.isBalanced(), "Neraca tidak seimbang! Selisih = " + neraca.selisih().formatRupiah());
        assertEquals(Money.ZERO, neraca.selisih());
    }
}
