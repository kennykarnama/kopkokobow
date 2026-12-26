package id.kopds.kopkokobow;

import id.kopds.kopkokobow.accounting.application.AccountingService;
import id.kopds.kopkokobow.accounting.domain.AccountCode;
import id.kopds.kopkokobow.lending.application.LendingService;
import id.kopds.kopkokobow.lending.application.LendingService.ApproveRealizeCmd;
import id.kopds.kopkokobow.lending.application.LendingService.SubmitLoanCmd;
import id.kopds.kopkokobow.lending.application.LendingService.UpdateAsuransiCmd;
import id.kopds.kopkokobow.lending.domain.LoanApplication;
import id.kopds.kopkokobow.lending.domain.LoanDeductionBreakdown;
import id.kopds.kopkokobow.lending.domain.LoanStatus;
import id.kopds.kopkokobow.lending.domain.LoanType;
import id.kopds.kopkokobow.membership.application.MembershipService;
import id.kopds.kopkokobow.membership.application.MembershipService.MemberActionResult;
import id.kopds.kopkokobow.membership.application.MembershipService.RegisterMemberCmd;
import id.kopds.kopkokobow.membership.domain.Member;
import id.kopds.kopkokobow.settings.application.PolicySettingsService;
import id.kopds.kopkokobow.settings.domain.KoperasiPolicy;
import id.kopds.kopkokobow.shared.domain.Money;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.time.LocalDate;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
class LoanOriginationFlowTest {

    @Autowired
    private LendingService lendingService;

    @Autowired
    private MembershipService membershipService;

    @Autowired
    private AccountingService accountingService;

    @Autowired
    private PolicySettingsService policyService;

    @Test
    void loanAdmPinjamanTenorRuleAsuransiTopUpAndRejectionFlow() {
        int fy = 2026;
        LocalDate today = LocalDate.of(2026, 6, 15);

        // 1. Verify default loan policy rates: ADM 1%, SWK 1%, Asuransi P.U.K = tenor / 10 clamped [1%, 6%]
        KoperasiPolicy policy = policyService.loadPolicy();
        assertEquals(1.0, policy.admPinjamanPersen());
        assertEquals(1.0, policy.swkPinjamanPersen());
        assertEquals(1.0, policy.calculateCrppuPercent(10));
        assertEquals(2.0, policy.calculateCrppuPercent(20));
        assertEquals(3.0, policy.calculateCrppuPercent(30));
        assertEquals(4.0, policy.calculateCrppuPercent(40));
        assertEquals(6.0, policy.calculateCrppuPercent(60));
        assertEquals(6.0, policy.calculateCrppuPercent(80));

        // 2. Register a fresh test member
        var nextNos = membershipService.getNextNumbers();
        MemberActionResult reg = membershipService.registerMember(new RegisterMemberCmd(
                nextNos.nextNoAnggota(),
                nextNos.nextNoUrut(),
                "TEST PINJAMAN ADM",
                "081200000101",
                "Denpasar",
                today,
                Money.of(100_000),
                Money.ZERO,
                Money.ZERO,
                Money.ZERO,
                AccountCode.KAS_TUNAI.code(),
                "Unit test"
        ), "bendahara");
        Long memberId = reg.member().id();

        Map<String, Money> beforeBal = accountingService.getAccountBalances(fy);
        long piutangBefore = beforeBal.getOrDefault(AccountCode.PIUTANG_SP.code(), Money.ZERO).rupiah();
        long swkBefore = beforeBal.getOrDefault(AccountCode.SIMPANAN_SWK.code(), Money.ZERO).rupiah();
        long crppuBefore = beforeBal.getOrDefault(AccountCode.CADANGAN_CRPPU.code(), Money.ZERO).rupiah();
        long admRevBefore = beforeBal.getOrDefault(AccountCode.PENDAPATAN_ADM_SP.code(), Money.ZERO).rupiah();
        long skrBefore = beforeBal.getOrDefault(AccountCode.SIMPANAN_SUKARELA.code(), Money.ZERO).rupiah();
        long bungaRevBefore = beforeBal.getOrDefault(AccountCode.PENDAPATAN_BUNGA_SP.code(), Money.ZERO).rupiah();
        long kasBefore = beforeBal.getOrDefault(AccountCode.KAS_TUNAI.code(), Money.ZERO).rupiah();

        // 3. Submit Loan 1: Rp 20,000,000, 20X REGULER -> default ADM 1%, SWK 1%, Asuransi P.U.K 2%, Sukarela 0%
        LoanDeductionBreakdown def20 = lendingService.defaultDeductions(Money.of(20_000_000), 20, LoanType.REGULER);
        assertEquals(1.0, def20.admPersen());
        assertEquals(Money.of(200_000), def20.potonganAdm());
        assertEquals(1.0, def20.swkPersen());
        assertEquals(Money.of(200_000), def20.potonganSwk());
        assertEquals(2.0, def20.asuransiPersen());
        assertEquals(Money.of(400_000), def20.potonganAsuransi());
        assertEquals(0.0, def20.sukarelaPersen());
        assertEquals(Money.ZERO, def20.potonganSukarela());
        assertEquals(Money.of(800_000), def20.totalPotongan());

        // Verify 50M / 40X REGULER matches Daftar Peminjam photo (ADM 1% + SWK 1% + Asuransi 4% = 6% = 3,000,000)
        LoanDeductionBreakdown def40 = lendingService.defaultDeductions(Money.of(50_000_000), 40, LoanType.REGULER);
        assertEquals(Money.of(500_000), def40.potonganAdm());
        assertEquals(Money.of(500_000), def40.potonganSwk());
        assertEquals(4.0, def40.asuransiPersen());
        assertEquals(Money.of(2_000_000), def40.potonganAsuransi());
        assertEquals(Money.of(3_000_000), def40.totalPotongan());

        // Verify JANGKA_PENDEK (Sementara) defaults to 0% / 0% / 0%
        LoanDeductionBreakdown defShort = lendingService.defaultDeductions(Money.of(15_000_000), 3, LoanType.JANGKA_PENDEK);
        assertEquals(Money.ZERO, defShort.totalPotongan());

        LoanApplication loan1 = lendingService.submitAndRealizeImmediately(new SubmitLoanCmd(
                memberId,
                LoanType.REGULER,
                Money.of(20_000_000),
                today,
                20,
                1.5,
                def20.swkPersen(),
                def20.asuransiPersen(),
                def20.sukarelaPersen(),
                def20.admPersen(),
                null,
                Money.ZERO,
                AccountCode.KAS_TUNAI.code(),
                "Pinjaman pertama"
        ), "bendahara");

        assertEquals(LoanStatus.BERJALAN, loan1.status());
        assertEquals(Money.of(20_000_000), loan1.sisaPokok());
        assertEquals(Money.of(19_200_000), loan1.netCashHanded());
        assertNotNull(loan1.disbursementJournalId());
        assertNotNull(loan1.deductionJournalId());

        // Check member savings: SWK increased by 200k, Sukarela remains 0
        Member mAfter1 = membershipService.getMemberDetail(memberId);
        assertEquals(Money.of(200_000), mAfter1.savings().swk());
        assertEquals(Money.ZERO, mAfter1.savings().simpananSukarela());

        // Check GL after Loan 1
        Map<String, Money> midBal = accountingService.getAccountBalances(fy);
        assertEquals(piutangBefore + 20_000_000L, midBal.get(AccountCode.PIUTANG_SP.code()).rupiah());
        assertEquals(swkBefore + 200_000L, midBal.get(AccountCode.SIMPANAN_SWK.code()).rupiah());
        assertEquals(crppuBefore + 400_000L, midBal.get(AccountCode.CADANGAN_CRPPU.code()).rupiah());
        assertEquals(admRevBefore + 200_000L, midBal.get(AccountCode.PENDAPATAN_ADM_SP.code()).rupiah());
        assertEquals(skrBefore, midBal.getOrDefault(AccountCode.SIMPANAN_SUKARELA.code(), Money.ZERO).rupiah());
        assertEquals(kasBefore - 19_200_000L, midBal.get(AccountCode.KAS_TUNAI.code()).rupiah());
        assertTrue(accountingService.getNeracaSnapshot(fy).isBalanced());

        // 4. Submit Pending Loan 2 (Top-Up closing Loan 1): Rp 30,000,000, 30X -> Bendahara sets ADM 1%, SWK 1%, Asuransi 3%
        LoanApplication pending2 = lendingService.submitApplication(new SubmitLoanCmd(
                memberId,
                LoanType.REGULER,
                Money.of(30_000_000),
                today.plusDays(1),
                30,
                1.5,
                1.0, 1.0, 0.0, 1.0, // initially Asuransi 1%, Bendahara updates to 3%
                loan1.id(),
                Money.of(300_000),
                AccountCode.KAS_TUNAI.code(),
                "Top-up pinjaman"
        ), "kasir");
        assertEquals(LoanStatus.MENUNGGU_ACC, pending2.status());
        assertEquals(Money.of(20_000_000), pending2.topupPayoffPokok());

        // Bendahara updates Loan 2 -> Asuransi P.U.K 3% = 900k
        LoanApplication updated2 = lendingService.updateAsuransiPinjaman(pending2.id(), new UpdateAsuransiCmd(
                1.0, 3.0, 0.0, 1.0, Money.of(300_000), AccountCode.KAS_TUNAI.code(), "Updated by Bendahara"
        ), "bendahara");
        assertEquals(3.0, updated2.deductions().asuransiPersen());
        assertEquals(Money.of(900_000), updated2.deductions().potonganAsuransi());
        assertEquals(Money.of(1_500_000), updated2.deductions().totalPotongan()); // 300k + 900k + 300k
        // Net = 30,000,000 - 1,500,000 - 20,000,000 - 300,000 = 8,200,000
        assertEquals(Money.of(8_200_000), updated2.netCashHanded());

        // Approve & realize Loan 2
        LoanApplication realized2 = lendingService.approveAndRealize(new ApproveRealizeCmd(
                pending2.id(), today.plusDays(1), AccountCode.KAS_TUNAI.code(),
                null, null, null, null, null, "ACC Ketua"
        ), "ketua");
        assertEquals(LoanStatus.BERJALAN, realized2.status());

        // Verify Loan 1 closed atomically
        LoanApplication loan1Reloaded = lendingService.findById(loan1.id()).orElseThrow();
        assertEquals(LoanStatus.LUNAS, loan1Reloaded.status());
        assertEquals(Money.ZERO, loan1Reloaded.sisaPokok());

        // Verify GL & member savings after Top-Up
        Member mAfter2 = membershipService.getMemberDetail(memberId);
        assertEquals(Money.of(500_000), mAfter2.savings().swk()); // 200k + 300k
        assertEquals(Money.ZERO, mAfter2.savings().simpananSukarela());

        Map<String, Money> afterTopup = accountingService.getAccountBalances(fy);
        assertEquals(piutangBefore + 30_000_000L, afterTopup.get(AccountCode.PIUTANG_SP.code()).rupiah());
        assertEquals(swkBefore + 500_000L, afterTopup.get(AccountCode.SIMPANAN_SWK.code()).rupiah());
        assertEquals(crppuBefore + 1_300_000L, afterTopup.get(AccountCode.CADANGAN_CRPPU.code()).rupiah());
        assertEquals(admRevBefore + 500_000L, afterTopup.get(AccountCode.PENDAPATAN_ADM_SP.code()).rupiah());
        assertEquals(skrBefore, afterTopup.getOrDefault(AccountCode.SIMPANAN_SUKARELA.code(), Money.ZERO).rupiah());
        assertEquals(bungaRevBefore + 300_000L, afterTopup.get(AccountCode.PENDAPATAN_BUNGA_SP.code()).rupiah());
        assertEquals(kasBefore - 19_200_000L - 8_200_000L, afterTopup.get(AccountCode.KAS_TUNAI.code()).rupiah());

        var neracaAfter = accountingService.getNeracaSnapshot(fy);
        assertTrue(neracaAfter.isBalanced(), "Neraca must stay balanced, selisih=" + neracaAfter.selisih());

        // 5. Submit & Reject Loan 3 — GL must remain untouched
        LoanApplication pending3 = lendingService.submitApplication(new SubmitLoanCmd(
                memberId, LoanType.JANGKA_PENDEK, Money.of(5_000_000), today.plusDays(2),
                6, 1.5, 1.0, 1.0, 0.0, 1.0, null, Money.ZERO, AccountCode.KAS_TUNAI.code(), "Ditolak test"
        ), "kasir");
        lendingService.rejectApplication(pending3.id(), "Rasio utang melebihi batas", "ketua");
        LoanApplication rejected3 = lendingService.findById(pending3.id()).orElseThrow();
        assertEquals(LoanStatus.DITOLAK, rejected3.status());
        assertEquals(afterTopup.get(AccountCode.PIUTANG_SP.code()).rupiah(),
                accountingService.getAccountBalances(fy).get(AccountCode.PIUTANG_SP.code()).rupiah());
    }
}
