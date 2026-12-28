package id.kopds.kopkokobow;

import id.kopds.kopkokobow.accounting.application.AccountingService;
import id.kopds.kopkokobow.accounting.application.TransactionAttachmentService;
import id.kopds.kopkokobow.accounting.application.TransactionAttachmentService.AttachmentUpload;
import id.kopds.kopkokobow.accounting.domain.AccountCode;
import id.kopds.kopkokobow.accounting.domain.TransactionAttachment;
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

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
class TreasuryFlowTest {

    @Autowired
    private TreasuryService treasuryService;

    @Autowired
    private AccountingService accountingService;

    @Autowired
    private TransactionAttachmentService attachmentService;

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

    @Test
    void proofAttachmentsCompressAndLinkAcrossExpenseApprovalAndTransfers() throws Exception {
        LocalDate today = LocalDate.of(2026, 8, 20);

        // 1. Create a synthetic 2400x1800 PNG (simulating a smartphone receipt photo)
        BufferedImage bigImg = new BufferedImage(2400, 1800, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = bigImg.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, 2400, 1800);
        g.setColor(new Color(30, 58, 138));
        for (int i = 0; i < 1800; i += 40) {
            g.drawLine(0, i, 2400, (i * 3) % 1800);
        }
        g.dispose();
        ByteArrayOutputStream pngOut = new ByteArrayOutputStream();
        ImageIO.write(bigImg, "png", pngOut);
        byte[] rawPng = pngOut.toByteArray();

        // 2. Attach to a queued MENUNGGU_ACC expense request -> auto-resized/compressed to JPEG
        ExpenseRequest queued = treasuryService.submitExpenseOrFund(new SubmitExpenseCmd(
                today, AccountCode.BEBAN_BO_BU.code(), AccountCode.KAS_TUNAI.code(),
                Money.of(7_500_000), "Sewa tenda rapat tahunan"
        ), "kasir", UserRole.KASIR);
        assertEquals(ExpenseRequestStatus.MENUNGGU_ACC, queued.status());
        assertNull(queued.journalId());

        TransactionAttachment savedImg = attachmentService.attach(
                queued.journalId(), queued.id(),
                new AttachmentUpload("nota-tenda.png", "image/png", rawPng),
                "kasir"
        );
        assertEquals("image/jpeg", savedImg.contentType());
        assertTrue(savedImg.fileName().endsWith(".jpg"));
        byte[] storedImgBytes = attachmentService.loadContent(savedImg.id()).orElseThrow();
        BufferedImage decoded = ImageIO.read(new ByteArrayInputStream(storedImgBytes));
        assertNotNull(decoded);
        assertTrue(Math.max(decoded.getWidth(), decoded.getHeight()) <= TransactionAttachmentService.MAX_IMAGE_DIM);
        assertTrue(storedImgBytes.length < rawPng.length || Math.max(decoded.getWidth(), decoded.getHeight()) == TransactionAttachmentService.MAX_IMAGE_DIM);

        // 3. Approve expense -> attachment automatically linked to the approved journal
        ExpenseRequest approved = treasuryService.approveExpenseRequest(queued.id(), "bendahara", UserRole.BENDAHARA);
        assertNotNull(approved.journalId());
        var journalAtts = attachmentService.listForJournal(approved.journalId());
        assertEquals(1, journalAtts.size());
        assertEquals(savedImg.id(), journalAtts.getFirst().id());
        assertEquals(1, attachmentService.countByJournalIds(List.of(approved.journalId())).get(approved.journalId()));

        // 4. Attach a PDF proof to a Mutasi Kas/Bank transfer -> stored verbatim
        BankTransferItem transfer = treasuryService.transferKasBank(
                new TransferCmd(TransferDirection.SETOR_KE_BANK, Money.of(2_000_000), today, "Setor BRI bukti slip"),
                "bendahara"
        );
        byte[] pdfBytes = "%PDF-1.4 dummy slip setoran BRI".getBytes(StandardCharsets.UTF_8);
        TransactionAttachment savedPdf = attachmentService.attach(
                transfer.journalId(), null,
                new AttachmentUpload("slip-bri.pdf", "application/pdf", pdfBytes),
                "bendahara"
        );
        assertTrue(savedPdf.isPdf());
        assertArrayEquals(pdfBytes, attachmentService.loadContent(savedPdf.id()).orElseThrow());
        assertEquals(1, attachmentService.countByJournalIds(List.of(transfer.journalId())).get(transfer.journalId()));

        // 5. Reject unsupported file format & test delete
        assertThrows(DomainException.class, () -> attachmentService.attach(
                transfer.journalId(), null,
                new AttachmentUpload("malware.exe", "application/octet-stream", new byte[]{1, 2, 3}),
                "bendahara"
        ));
        attachmentService.deleteAttachment(savedPdf.id());
        assertTrue(attachmentService.listForJournal(transfer.journalId()).isEmpty());
    }
}
