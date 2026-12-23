package id.kopds.kopkokobow;

import id.kopds.kopkokobow.accounting.application.AccountingService;
import id.kopds.kopkokobow.accounting.domain.AccountCode;
import id.kopds.kopkokobow.settings.domain.UserRole;
import id.kopds.kopkokobow.shared.domain.DomainException;
import id.kopds.kopkokobow.shared.domain.Money;
import id.kopds.kopkokobow.treasury.application.TreasuryService;
import id.kopds.kopkokobow.treasury.application.TreasuryService.SubmitExpenseCmd;
import id.kopds.kopkokobow.treasury.application.TreasuryService.TransferCmd;
import id.kopds.kopkokobow.treasury.domain.BankTransferItem;
import id.kopds.kopkokobow.treasury.domain.ExpenseRequest;
import id.kopds.kopkokobow.treasury.domain.ExpenseRequestStatus;
import id.kopds.kopkokobow.treasury.domain.TransferDirection;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.time.LocalDate;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
class TreasuryFlowTest {

    @Autowired
    private TreasuryService treasuryService;

    @Autowired
    private AccountingService accountingService;

    @Test
    void bankTransfersContraExpensesFundsAndApprovalFlow() {
        int fy = 2026;
        LocalDate today = LocalDate.of(2026, 8, 15);

        Map<String, Money> before = accountingService.getAccountBalances(fy);
        long kasBefore = before.getOrDefault(AccountCode.KAS_TUNAI.code(), Money.ZERO).rupiah();
        long briBefore = before.getOrDefault(AccountCode.BANK_BRI.code(), Money.ZERO).rupiah();
        long boBuBefore = before.getOrDefault(AccountCode.BEBAN_BO_BU.code(), Money.ZERO).rupiah();
        long taxBefore = before.getOrDefault(AccountCode.BEBAN_PAJAK_PPH.code(), Money.ZERO).rupiah();
        long sosialBefore = before.getOrDefault(AccountCode.DANA_SOSIAL.code(), Money.ZERO).rupiah();
        long shuBefore = accountingService.getPhuSnapshot(fy).shuBersih().rupiah();

        // 1. Setor ke Bank BRI (10jt) & Tarik dari Bank BRI (3jt) -> net BRI +7jt, Kas -7jt, zero P&L impact
        BankTransferItem setor = treasuryService.transferKasBank(
                new TransferCmd(TransferDirection.SETOR_KE_BANK, Money.of(10_000_000), today, "Setor tunai"), "bendahara");
        BankTransferItem tarik = treasuryService.transferKasBank(
                new TransferCmd(TransferDirection.TARIK_DARI_BANK, Money.of(3_000_000), today, "Tarik operasional"), "bendahara");

        Map<String, Money> afterTransfer = accountingService.getAccountBalances(fy);
        assertEquals(kasBefore - 7_000_000L, afterTransfer.get(AccountCode.KAS_TUNAI.code()).rupiah());
        assertEquals(briBefore + 7_000_000L, afterTransfer.get(AccountCode.BANK_BRI.code()).rupiah());
        assertEquals(kasBefore + briBefore,
                afterTransfer.get(AccountCode.KAS_TUNAI.code()).rupiah() + afterTransfer.get(AccountCode.BANK_BRI.code()).rupiah());
        assertEquals(shuBefore, accountingService.getPhuSnapshot(fy).shuBersih().rupiah());
        assertTrue(accountingService.getNeracaSnapshot(fy).isBalanced());

        // Void Tarik -> BRI +10jt, Kas -10jt
        treasuryService.voidBankTransfer(tarik.journalId(), "Batal tarik", "bendahara");
        Map<String, Money> afterVoidTarik = accountingService.getAccountBalances(fy);
        assertEquals(kasBefore - 10_000_000L, afterVoidTarik.get(AccountCode.KAS_TUNAI.code()).rupiah());
        assertEquals(briBefore + 10_000_000L, afterVoidTarik.get(AccountCode.BANK_BRI.code()).rupiah());
        assertNotNull(setor.journalId());

        // 2. Under-threshold BO & BU (5102), PPh Final (5103), and Dana Sosial (2304) post immediately
        ExpenseRequest bobu = treasuryService.submitExpenseOrFund(new SubmitExpenseCmd(
                today, AccountCode.BEBAN_BO_BU.code(), AccountCode.KAS_TUNAI.code(),
                Money.of(250_000), "ATK & fotokopi"
        ), "kasir", UserRole.KASIR);
        assertEquals(ExpenseRequestStatus.DISETUJUI, bobu.status());

        ExpenseRequest pph = treasuryService.submitExpenseOrFund(new SubmitExpenseCmd(
                today, AccountCode.BEBAN_PAJAK_PPH.code(), AccountCode.BANK_BRI.code(),
                Money.of(1_000_000), "Bayar PPh Final"
        ), "kasir", UserRole.KASIR);
        assertEquals(ExpenseRequestStatus.DISETUJUI, pph.status());

        ExpenseRequest sosial = treasuryService.submitExpenseOrFund(new SubmitExpenseCmd(
                today, AccountCode.DANA_SOSIAL.code(), AccountCode.KAS_TUNAI.code(),
                Money.of(2_000_000), "Santunan sosial anggota"
        ), "kasir", UserRole.KASIR);
        assertEquals(ExpenseRequestStatus.DISETUJUI, sosial.status());

        Map<String, Money> afterSmall = accountingService.getAccountBalances(fy);
        assertEquals(boBuBefore + 250_000L, afterSmall.get(AccountCode.BEBAN_BO_BU.code()).rupiah());
        assertEquals(taxBefore + 1_000_000L, afterSmall.get(AccountCode.BEBAN_PAJAK_PPH.code()).rupiah());
        // Reserve fund (CREDIT normal) decreases when disbursed (DEBIT)
        assertEquals(sosialBefore - 2_000_000L, afterSmall.get(AccountCode.DANA_SOSIAL.code()).rupiah());
        assertTrue(accountingService.getNeracaSnapshot(fy).isBalanced());

        // 3. Above-threshold expense (10jt > 5jt) by KASIR queues as MENUNGGU_ACC (GL untouched)
        ExpenseRequest bigReq = treasuryService.submitExpenseOrFund(new SubmitExpenseCmd(
                today, AccountCode.DANA_SOSIAL.code(), AccountCode.BANK_BRI.code(),
                Money.of(10_000_000), "Bantuan bencana alam"
        ), "kasir", UserRole.KASIR);
        assertEquals(ExpenseRequestStatus.MENUNGGU_ACC, bigReq.status());
        assertNull(bigReq.journalId());
        assertEquals(sosialBefore - 2_000_000L,
                accountingService.getAccountBalances(fy).get(AccountCode.DANA_SOSIAL.code()).rupiah());

        // KASIR cannot approve
        assertThrows(DomainException.class, () ->
                treasuryService.approveExpenseRequest(bigReq.id(), "kasir", UserRole.KASIR));

        // BENDAHARA CAN approve!
        ExpenseRequest approvedByBendahara = treasuryService.approveExpenseRequest(
                bigReq.id(), "bendahara", UserRole.BENDAHARA);
        assertEquals(ExpenseRequestStatus.DISETUJUI, approvedByBendahara.status());
        assertEquals("bendahara", approvedByBendahara.approvedBy());
        assertNotNull(approvedByBendahara.journalId());
        assertEquals(sosialBefore - 12_000_000L,
                accountingService.getAccountBalances(fy).get(AccountCode.DANA_SOSIAL.code()).rupiah());
        assertTrue(accountingService.getNeracaSnapshot(fy).isBalanced());

        // 4. Void the approved expense -> reverts Dana Sosial back to -2jt
        treasuryService.voidExpense(approvedByBendahara.id(), "Test void", "bendahara");
        assertEquals(sosialBefore - 2_000_000L,
                accountingService.getAccountBalances(fy).get(AccountCode.DANA_SOSIAL.code()).rupiah());
        assertTrue(accountingService.getNeracaSnapshot(fy).isBalanced());

        // 5. Reject another big request by KETUA -> GL untouched
        ExpenseRequest bigReq2 = treasuryService.submitExpenseOrFund(new SubmitExpenseCmd(
                today, AccountCode.DANA_PENDIDIKAN.code(), AccountCode.KAS_TUNAI.code(),
                Money.of(8_000_000), "Pelatihan luar kota"
        ), "kasir", UserRole.KASIR);
        ExpenseRequest rejected = treasuryService.rejectExpenseRequest(
                bigReq2.id(), "Anggaran ditunda", "ketua", UserRole.KETUA);
        assertEquals(ExpenseRequestStatus.DITOLAK, rejected.status());
        assertNull(rejected.journalId());
        assertTrue(accountingService.getNeracaSnapshot(fy).isBalanced());
    }
}
