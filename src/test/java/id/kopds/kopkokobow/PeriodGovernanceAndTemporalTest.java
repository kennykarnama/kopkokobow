package id.kopds.kopkokobow;

import com.lowagie.text.pdf.PdfReader;
import com.lowagie.text.pdf.parser.PdfTextExtractor;
import id.kopds.kopkokobow.accounting.application.AccountingService;
import id.kopds.kopkokobow.accounting.application.AuditLogService;
import id.kopds.kopkokobow.accounting.application.PeriodLockGuard.LockState;
import id.kopds.kopkokobow.accounting.application.TransactionAttachmentService;
import id.kopds.kopkokobow.accounting.application.TransactionAttachmentService.AttachmentUpload;
import id.kopds.kopkokobow.accounting.domain.AccountCode;
import id.kopds.kopkokobow.accounting.domain.JournalEntry;
import id.kopds.kopkokobow.accounting.domain.JournalLine;
import id.kopds.kopkokobow.lending.application.LendingService;
import id.kopds.kopkokobow.lending.application.LendingService.SubmitLoanCmd;
import id.kopds.kopkokobow.lending.domain.LoanType;
import id.kopds.kopkokobow.membership.application.LoketCollectionService;
import id.kopds.kopkokobow.membership.application.LoketCollectionService.CollectPaymentCmd;
import id.kopds.kopkokobow.membership.application.LoketCollectionService.LoanPaymentInput;
import id.kopds.kopkokobow.membership.application.MembershipService;
import id.kopds.kopkokobow.membership.application.MembershipService.RegisterMemberCmd;
import id.kopds.kopkokobow.reporting.application.MonthlyHandoverBundleService;
import id.kopds.kopkokobow.reporting.application.PeriodGovernanceService;
import id.kopds.kopkokobow.reporting.application.ReportingQueryService;
import id.kopds.kopkokobow.reporting.domain.MonthlyBundleOptions;
import id.kopds.kopkokobow.reporting.infrastructure.PdfReportWriter;
import id.kopds.kopkokobow.shared.domain.DomainException;
import id.kopds.kopkokobow.shared.domain.Money;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "kopkokobow.jdbc-url=jdbc:h2:mem:kopkokobow_gov_test;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH;DB_CLOSE_DELAY=-1"
})
class PeriodGovernanceAndTemporalTest {

    @Autowired private AccountingService accountingService;
    @Autowired private AuditLogService auditLogService;
    @Autowired private TransactionAttachmentService attachmentService;
    @Autowired private MembershipService membershipService;
    @Autowired private LoketCollectionService loketService;
    @Autowired private LendingService lendingService;
    @Autowired private ReportingQueryService reportingService;
    @Autowired private PeriodGovernanceService governanceService;
    @Autowired private MonthlyHandoverBundleService bundleService;
    @Autowired private PdfReportWriter pdfWriter;
    @Autowired private JdbcClient jdbc;

    @Test
    void periodLockRevisionDriftAuditSoftDeleteAndPointInTimeIsolationWorkEndToEnd() throws Exception {
        // Ensure fiscal year 2027 exists (2026 is seeded by V4)
        Integer cnt2027 = jdbc.sql("SELECT COUNT(*) FROM fiscal_years WHERE fiscal_year = 2027").query(Integer.class).single();
        if (cnt2027 == null || cnt2027 == 0) {
            jdbc.sql("INSERT INTO fiscal_years (fiscal_year, status) VALUES (2027, 'OPEN')").update();
        }

        // Register member & create loan in early 2026
        var member = membershipService.registerMember(new RegisterMemberCmd(
                101, 1, "Budi Temporal", "0812000101", "Sumbawa", LocalDate.of(2026, 1, 5),
                Money.of(100_000), Money.ZERO, Money.ZERO, Money.ZERO, AccountCode.KAS_TUNAI.code(), "Test"
        ), "bendahara").member();

        var loan = lendingService.submitAndRealizeImmediately(new SubmitLoanCmd(
                member.id(), LoanType.REGULER, Money.of(10_000_000), LocalDate.of(2026, 2, 10),
                10, 1.5, 1.0, 1.0, 0.0, 1.0, null, Money.ZERO,
                AccountCode.KAS_TUNAI.code(), "Uji Temporal"
        ), "bendahara");

        // Post May 2026 payment + attach proof
        var mayPay = loketService.collectPayment(new CollectPaymentCmd(
                member.id(), 2026, LocalDate.of(2026, 5, 10), AccountCode.KAS_TUNAI.code(),
                List.of(5), Money.of(15_000), Money.of(15_000), Money.of(100_000),
                List.of(new LoanPaymentInput(loan.id(), Money.of(1_000_000), Money.of(150_000), Money.of(1_000_000)))
        ), "bendahara");
        var att = attachmentService.attach(mayPay.journalId(), null,
                new AttachmentUpload("nota-mei.pdf", "application/pdf", "%PDF-1.4 test".getBytes()), "bendahara");

        // 1. Lock May 2026 as v1
        var v1 = governanceService.lockAndSnapshot(2026, 5, "Serah terima Mei", "bendahara");
        assertEquals(1, v1.version());
        assertEquals(LockState.LOCKED, governanceService.getLockStatus(2026, 5).status());

        // Locked May blocks: new journal, void, No. Kas edit, attachment delete
        assertThrows(DomainException.class, () -> accountingService.postJournal(JournalEntry.create(
                "BKM-LOCKED-1", LocalDate.of(2026, 5, 20), 2026, "LOKET_COLLECTION", "Blocked",
                "TEST", "1", "bendahara",
                List.of(
                        JournalLine.debit(AccountCode.KAS_TUNAI.code(), Money.of(50_000), member.id(), "dr"),
                        JournalLine.credit(AccountCode.SIMPANAN_SUKARELA.code(), Money.of(50_000), member.id(), "cr")
                )
        )));
        assertThrows(DomainException.class, () -> accountingService.voidJournal(mayPay.journalId(), LocalDate.of(2026, 5, 20), "Salah", "bendahara"));
        assertThrows(DomainException.class, () -> reportingService.saveNoKasOverride(2026, 5, true, "99"));
        assertThrows(DomainException.class, () -> attachmentService.deleteAttachment(att.id(), "bendahara", "Hapus"));

        // June 2026 (open) still works normally!
        loketService.collectPayment(new CollectPaymentCmd(
                member.id(), 2026, LocalDate.of(2026, 6, 10), AccountCode.KAS_TUNAI.code(),
                List.of(6), Money.of(15_000), Money.of(15_000), Money.ZERO, List.of()
        ), "bendahara");

        // 2. Unlock May for revision (blank reason rejected; valid reason succeeds)
        assertThrows(DomainException.class, () -> governanceService.unlockForRevision(2026, 5, "ok", "bendahara"));
        var revState = governanceService.unlockForRevision(2026, 5, "Koreksi setoran sukarela tertinggal", "bendahara");
        assertEquals(LockState.REVISING, revState.status());

        // Post late +Rp 200.000 receipt during revision
        accountingService.postJournal(JournalEntry.create(
                "BKM-REV-MEI-1", LocalDate.of(2026, 5, 28), 2026, "SAVINGS_DEPOSIT", "Setoran susulan Mei",
                "MEMBER", String.valueOf(member.id()), "bendahara",
                List.of(
                        JournalLine.debit(AccountCode.KAS_TUNAI.code(), Money.of(200_000), member.id(), "Kas"),
                        JournalLine.credit(AccountCode.SIMPANAN_SUKARELA.code(), Money.of(200_000), member.id(), "Sukarela")
                )
        ));

        // Live drift detected accurately against v1
        var drift = governanceService.inspectPeriodStatus(2026, 5);
        assertTrue(drift.hasDrift());
        assertEquals(Money.of(200_000), drift.driftPenerimaan());
        assertEquals(Money.ZERO, drift.driftPengeluaran());

        // Soft-delete attachment during revision
        attachmentService.deleteAttachment(att.id(), "bendahara", "Foto buram diganti");
        assertTrue(attachmentService.listForJournal(mayPay.journalId()).isEmpty());
        String deletedAt = jdbc.sql("SELECT deleted_at FROM transaction_attachments WHERE id = :id")
                .param("id", att.id()).query(String.class).single();
        assertNotNull(deletedAt, "Attachment must be soft-deleted, not hard-deleted");

        // Save Revision v2 & lock again; v1 stays preserved!
        var v2 = governanceService.lockAndSnapshot(2026, 5, "Koreksi setoran sukarela +Rp 200rb", "ketua");
        assertEquals(2, v2.version());
        assertEquals(Money.of(200_000), v2.deltaPenerimaan());
        assertEquals(v1.totalPenerimaan().plus(Money.of(200_000)), v2.totalPenerimaan());
        assertEquals(2, governanceService.listVersionsForPeriod(2026, 5).size());

        // Cover PDF for v2 stamps "REVISI 2"
        byte[] coverV2 = bundleService.generateCoverOnlyPdf(new MonthlyBundleOptions(
                2026, 5, "UNTUK SEKRETARIS KSP DHS", "9 / Bend / V / 2026",
                LocalDate.of(2026, 5, 2), LocalDate.of(2026, 5, 3),
                "I Gede Suweca", "I Dewa Putu Ariyoga", "Sumbawa Besar",
                true, true, true, true, true, true, true, true
        ), 2);
        try (PdfReader reader = new PdfReader(coverV2)) {
            String text = new PdfTextExtractor(reader).getTextFromPage(1);
            assertTrue(text.contains("REVISI 2"), "Cover PDF for v2 must stamp 'REVISI 2', got: " + text);
        }

        // Verify immutable audit log captured the full sequence
        var actions = auditLogService.listRecent(50).stream().map(a -> a.action()).toList();
        assertTrue(actions.contains("PERIOD_LOCKED"));
        assertTrue(actions.contains("PERIOD_UNLOCKED_FOR_REVISION"));
        assertTrue(actions.contains("JOURNAL_POSTED_IN_REVISION"));
        assertTrue(actions.contains("ATTACHMENT_DELETED"));
        assertTrue(actions.contains("PERIOD_REVISED"));

        // Verify Audit Trail page helpers & PDF export
        var locks2026 = governanceService.listLocksForYear(2026);
        assertEquals(12, locks2026.size());
        assertEquals(LockState.LOCKED, locks2026.get(4).status());
        assertEquals(2, locks2026.get(4).currentVersion());
        var filteredLogs = auditLogService.searchLogs(2026, 5, "PERIOD_REVISED", null, null, 50);
        assertFalse(filteredLogs.isEmpty());
        assertFalse(auditLogService.listDeletedAttachments(2026).isEmpty());
        assertFalse(auditLogService.listDistinctActors().isEmpty());
        byte[] auditPdf = pdfWriter.exportAuditTrail(
                2026, "Bulan: Mei", governanceService.listAllSnapshots(2026), filteredLogs
        );
        assertEquals("%PDF-", new String(auditPdf, 0, 5, StandardCharsets.US_ASCII));

        // 3. Snapshot 2026 annual reports BEFORE posting 2027 transactions
        var simp2026Before = reportingService.getNominatifSimpanan(2026).stream()
                .filter(r -> r.noAnggota() == 101).findFirst().orElseThrow();
        var utang2026Before = reportingService.getNominatifUtang(2026).stream()
                .filter(r -> r.noAnggota() == 101).findFirst().orElseThrow();
        var kontrol2026Before = reportingService.getKontrolIuranMatrix(2026).stream()
                .filter(r -> r.noAnggota() == 101).findFirst().orElseThrow();

        // Post 2027 dues + loan payment + sukarela deposit
        loketService.collectPayment(new CollectPaymentCmd(
                member.id(), 2027, LocalDate.of(2027, 1, 10), AccountCode.KAS_TUNAI.code(),
                List.of(1), Money.of(15_000), Money.of(15_000), Money.of(500_000),
                List.of(new LoanPaymentInput(loan.id(), Money.of(9_000_000), Money.of(150_000), Money.of(9_000_000)))
        ), "bendahara");

        // Re-query 2026 reports — MUST remain identical despite 2027 payoff!
        var simp2026After = reportingService.getNominatifSimpanan(2026).stream()
                .filter(r -> r.noAnggota() == 101).findFirst().orElseThrow();
        var utang2026After = reportingService.getNominatifUtang(2026).stream()
                .filter(r -> r.noAnggota() == 101).findFirst().orElseThrow();
        var kontrol2026After = reportingService.getKontrolIuranMatrix(2026).stream()
                .filter(r -> r.noAnggota() == 101).findFirst().orElseThrow();

        assertEquals(simp2026Before.total(), simp2026After.total(), "2027 payments must NOT alter 2026 Nominatif Simpanan");
        assertEquals(utang2026Before.sisaPokok(), utang2026After.sisaPokok(), "2027 payoff must NOT alter 2026 Nominatif Utang");
        assertEquals("BERJALAN", utang2026After.status());
        assertEquals("", utang2026After.pkMarker(), "Loan paid off in 2027 must NOT show 'L' in 2026");
        assertEquals(kontrol2026Before.wajibTotal(), kontrol2026After.wajibTotal(), "2027 dues must NOT alter 2026 Kontrol Iuran");

        // Resign member in Nov 2026 -> must STILL appear in May 2026 Bukti Penerimaan Kas!
        jdbc.sql("UPDATE members SET status = 'KELUAR', tgl_keluar = '2026-11-15' WHERE id = :id")
                .param("id", member.id()).update();
        assertTrue(reportingService.getBuktiPenerimaanKasBulanan(2026, 5).stream()
                        .anyMatch(r -> r.noAnggota() == 101),
                "Member who resigned in Nov 2026 must still appear on May 2026 BPK");

        // 4. Bulk getTabelarisPriorTotals parity with summing months 1..9
        var priorMasuk = reportingService.getTabelarisPriorTotals(2026, 10, true);
        long manualMasuk = 0L;
        for (int m = 1; m <= 9; m++) {
            manualMasuk += reportingService.getTabelarisKasMasuk(2026, m).stream()
                    .mapToLong(r -> r.cashAmount().rupiah()).sum();
        }
        assertEquals(manualMasuk, priorMasuk.cashTotal().rupiah(), "Bulk prior Kas Masuk must match manual sum 1..9");

        var priorKeluar = reportingService.getTabelarisPriorTotals(2026, 10, false);
        long manualKeluar = 0L;
        for (int m = 1; m <= 9; m++) {
            manualKeluar += reportingService.getTabelarisKasKeluar(2026, m).stream()
                    .mapToLong(r -> r.cashAmount().rupiah()).sum();
        }
        assertEquals(manualKeluar, priorKeluar.cashTotal().rupiah(), "Bulk prior Kas Keluar must match manual sum 1..9");
    }
}
