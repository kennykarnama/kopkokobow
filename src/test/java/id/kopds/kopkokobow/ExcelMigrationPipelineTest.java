package id.kopds.kopkokobow;

import id.kopds.kopkokobow.accounting.application.AccountingService;
import id.kopds.kopkokobow.accounting.domain.JournalRepository;
import id.kopds.kopkokobow.reporting.application.ExcelMigrationService;
import id.kopds.kopkokobow.reporting.application.PeriodGovernanceService;
import id.kopds.kopkokobow.reporting.domain.MigrationAnomaly;
import id.kopds.kopkokobow.reporting.domain.MigrationDryRunReport;
import id.kopds.kopkokobow.reporting.domain.MigrationExecutionResult;
import id.kopds.kopkokobow.reporting.domain.MigrationMode;
import id.kopds.kopkokobow.reporting.infrastructure.CutoverSupplementTemplateWriter;
import id.kopds.kopkokobow.shared.domain.DomainException;
import id.kopds.kopkokobow.shared.domain.Money;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
@TestPropertySource(properties = "kopkokobow.jdbc-url=jdbc:h2:mem:kopkokobow_mig_pipeline;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH;DB_CLOSE_DELAY=-1")
class ExcelMigrationPipelineTest {

    private static final Path REAL_EXCEL_DIR = Path.of("/Users/kennykarnama/Documents/koperasi DS dev");

    @Autowired
    private ExcelMigrationService migrationService;

    @Autowired
    private CutoverSupplementTemplateWriter templateWriter;

    @Autowired
    private AccountingService accountingService;

    @Autowired
    private JournalRepository journalRepository;

    @Autowired
    private PeriodGovernanceService periodGovernanceService;

    @Autowired
    private JdbcClient jdbc;

    @BeforeEach
    void resetIsolatedTestDb() {
        jdbc.sql("DELETE FROM period_snapshots").update();
        jdbc.sql("DELETE FROM period_locks").update();
        jdbc.sql("DELETE FROM transaction_attachments").update();
        jdbc.sql("DELETE FROM komparador_payments").update();
        jdbc.sql("DELETE FROM komparador_tranches").update();
        jdbc.sql("DELETE FROM komparador_lenders").update();
        jdbc.sql("DELETE FROM loan_payments").update();
        jdbc.sql("DELETE FROM loans").update();
        jdbc.sql("DELETE FROM dues_payments").update();
        jdbc.sql("DELETE FROM member_savings").update();
        jdbc.sql("DELETE FROM members").update();
        jdbc.sql("DELETE FROM expense_requests").update();
        jdbc.sql("DELETE FROM journal_lines").update();
        jdbc.sql("DELETE FROM journals").update();
        jdbc.sql("DELETE FROM audit_logs").update();
    }

    @Test
    void dryRunDetectsFormulaDriftAutoFixesAndBlocksUnbalancedNeraca(@TempDir Path tempDir) throws IOException {
        buildSyntheticFixture(tempDir, 9_499_999L, 8_000_000L);

        MigrationDryRunReport report = migrationService.dryRun(tempDir, MigrationMode.FULL_YTD_REPLAY, 2026, 2);
        assertFalse(report.hasBlockingErrors(), "Fixture seimbang tidak boleh punya BLOCKING_ERROR: " + report.anomalies());
        assertEquals(Money.ZERO, report.openingNeracaSelisih());
        assertTrue(report.formulaDriftCount() >= 2, "Harus mendeteksi broken subtotal di Simpanan & Utang");
        assertTrue(report.anomalies().stream().anyMatch(a -> a.code().equals("SIMPANAN_SUBTOTAL_DRIFT")));
        assertTrue(report.anomalies().stream().anyMatch(a -> a.code().equals("UTANG_SUBTOTAL_DRIFT")));
        assertTrue(report.anomalies().stream().anyMatch(a -> a.code().equals("FRACTIONAL_CRPJAK_ROUNDED")));
        assertTrue(report.anomalies().stream().anyMatch(a -> a.code().equals("FRACTIONAL_RUPIAH_ROUNDED")));
        assertTrue(report.anomalies().stream().anyMatch(a -> a.code().equals("MONTH_HEADER_TYPO_FIXED")));

        // Make Neraca unbalanced by Rp 50,000
        writeSupplement(tempDir, 9_449_999L, 8_000_000L);
        MigrationDryRunReport bad = migrationService.dryRun(tempDir, MigrationMode.FULL_YTD_REPLAY, 2026, 2);
        assertTrue(bad.hasBlockingErrors());
        assertTrue(bad.anomalies().stream().anyMatch(a ->
                a.severity() == MigrationAnomaly.Severity.BLOCKING_ERROR && a.code().equals("NERACA_UNBALANCED")));

        assertThrows(DomainException.class, () ->
                migrationService.executeMigration(tempDir, MigrationMode.FULL_YTD_REPLAY, 2026, 2, true, "bendahara"));
    }

    @Test
    void modeAFullYtdReplayPassesAllSevenChecksAndLocksPeriods(@TempDir Path tempDir) throws IOException {
        buildSyntheticFixture(tempDir, 9_499_999L, 8_000_000L);

        MigrationExecutionResult res = migrationService.executeMigration(
                tempDir, MigrationMode.FULL_YTD_REPLAY, 2026, 2, true, "bendahara");

        assertFalse(res.rolledBack(), "Tidak boleh rollback jika 7/7 PASS: " + res.verification().toCsvReport());
        assertTrue(res.verification().allPassed(), "Semua 7 pemeriksaan harus PASS: " + res.verification().toCsvReport());
        assertEquals(7, res.verification().passedCount());
        assertEquals(7, res.verification().applicableCount());
        assertEquals(2, res.lockedMonthsCount());
        assertTrue(periodGovernanceService.getLockStatus(2026, 1).isLocked());
        assertTrue(periodGovernanceService.getLockStatus(2026, 2).isLocked());
        assertEquals(1, periodGovernanceService.getLockStatus(2026, 1).currentVersion());
        assertEquals(1, periodGovernanceService.getLockStatus(2026, 2).currentVersion());

        assertTrue(res.verification().toHtmlReport().contains("PASS"));
        assertTrue(res.verification().toCsvReport().contains("CHECK,1,"));
        assertTrue(accountingService.getNeracaSnapshot(2026).isBalanced());

        // Strict overwrite guardrail: refuse re-run once operational journals exist
        assertFalse(migrationService.canRunMigration());
        assertThrows(DomainException.class, () ->
                migrationService.executeMigration(tempDir, MigrationMode.FULL_YTD_REPLAY, 2026, 2, true, "bendahara"));
    }

    @Test
    void modeBBalanceSnapshotPassesApplicableChecksWithZeroDrift(@TempDir Path tempDir) throws IOException {
        // In Mode B closing balance sheet as of end of Feb:
        // Assets: Kas 5,000,000 + Bank 15,000,000 + Piutang(4,000,000 + 10,000,000) = 34,000,000
        // Liab: Sukarela 1,000,000 + Komparador(8,000,000+5,000,000=13,000,000) + PPh 200,000 + CRPJAK 3,250,001 + CRPPU 500,000 + Dana 300,000 = 18,250,001
        // Equity: Pokok 300,000 + Wajib 3,250,000 + SWK 300,000 + Dana Cadangan X = 34,000,000 - 18,250,001 = 15,749,999 -> X = 11,899,999
        buildSyntheticFixture(tempDir, 11_899_999L, 8_000_000L);

        MigrationExecutionResult res = migrationService.executeMigration(
                tempDir, MigrationMode.BALANCE_SNAPSHOT, 2026, 2, false, "bendahara");

        assertFalse(res.rolledBack(), "Mode B tidak boleh rollback: " + res.verification().toCsvReport());
        assertTrue(res.verification().allPassed(), "Semua pemeriksaan Mode B harus PASS: " + res.verification().toCsvReport());
        assertEquals(5, res.verification().applicableCount());
        assertEquals(5, res.verification().passedCount());
        assertEquals(0, res.lockedMonthsCount());
        assertEquals(0L, journalRepository.countNonOpeningJournals());

        String hp = jdbc.sql("SELECT no_hp FROM members WHERE no_anggota = 1").query(String.class).single();
        String alamat = jdbc.sql("SELECT tempat_tinggal FROM members WHERE no_anggota = 1").query(String.class).single();
        assertEquals("081234567890", hp);
        assertEquals("Sumbawa Besar", alamat);
    }

    @Test
    void dryRunAgainstRealReferenceWorkbooksFlagsKnownAnomaliesCleanly() {
        if (!Files.isDirectory(REAL_EXCEL_DIR)) return;
        MigrationDryRunReport report = migrationService.dryRun(REAL_EXCEL_DIR, MigrationMode.FULL_YTD_REPLAY, 2026, 4);

        assertEquals(215, report.memberCount());
        assertEquals(100, report.carryoverLoanCount());
        assertTrue(report.hasBlockingErrors(), "Harus memblokir karena Cutover_Supplement_Template.xlsx belum ada");
        assertTrue(report.anomalies().stream().anyMatch(a -> a.code().equals("NEW_MEMBER_FROM_KONTROL_ADDED")));
        assertTrue(report.anomalies().stream().anyMatch(a -> a.code().equals("MISSING_CUTOVER_SUPPLEMENT")));
        assertTrue(report.anomalies().stream().anyMatch(a -> a.code().equals("SIMPANAN_SUBTOTAL_DRIFT")));
        assertTrue(report.anomalies().stream().anyMatch(a -> a.code().equals("UTANG_SUBTOTAL_DRIFT")));
        assertTrue(report.anomalies().stream().anyMatch(a -> a.code().equals("FRACTIONAL_CRPJAK_ROUNDED")));
        assertTrue(report.anomalies().stream().anyMatch(a -> a.code().equals("MONTH_HEADER_TYPO_FIXED")));
    }

    @Test
    void postMigrationOpeningBalanceAdjustmentPreservesSubledgersAndOctJournals(@TempDir Path tempDir) throws IOException {
        buildSyntheticFixture(tempDir, 9_499_999L, 8_000_000L);
        MigrationExecutionResult res = migrationService.executeMigration(
                tempDir, MigrationMode.FULL_YTD_REPLAY, 2026, 2, true, "bendahara");
        assertFalse(res.rolledBack());

        // Post an operational journal in March (simulating post-cutover live transactions)
        accountingService.postJournal(id.kopds.kopkokobow.accounting.domain.JournalEntry.create(
                "BKM-LIVE-001", LocalDate.of(2026, 3, 10), 2026, "SAVINGS_DEPOSIT",
                "Setoran sukarela live", "MANUAL", "LIVE-1", "kasir",
                java.util.List.of(
                        id.kopds.kopkokobow.accounting.domain.JournalLine.debit("1101", Money.of(250_000), null, "Kas"),
                        id.kopds.kopkokobow.accounting.domain.JournalLine.credit("2101", Money.of(250_000), null, "Sukarela")
                )
        ));
        long liveBefore = journalRepository.countNonOpeningJournals();

        // Reject tampering with locked subledger account
        assertThrows(DomainException.class, () ->
                migrationService.updateOpeningBalances(2026,
                        java.util.Map.of("1201", Money.of(1)), "Coba ubah piutang", "bendahara"));

        // Reject unbalanced adjustment
        assertThrows(DomainException.class, () ->
                migrationService.updateOpeningBalances(2026,
                        java.util.Map.of("1101", Money.of(6_000_000)), "Tidak seimbang", "bendahara"));

        // Valid balanced adjustment: increase 1101 Kas Tunai +1,000,000 and 3201 Dana Cadangan +1,000,000
        ExcelMigrationService.OpeningBalanceSnapshot before = migrationService.getOpeningBalanceSnapshot(2026);
        java.util.Map<String, Money> updates = new java.util.LinkedHashMap<>(before.editableAccounts());
        updates.put("1101", before.editableAccounts().get("1101").plus(Money.of(1_000_000)));
        updates.put("2304", Money.of(400_000));
        updates.put("3201", before.editableAccounts().get("3201").plus(Money.of(600_000)));

        ExcelMigrationService.OpeningBalanceSnapshot after = migrationService.updateOpeningBalances(
                2026, updates, "Input saldo akhir Neraca 31 Des 2025", "bendahara");

        assertEquals(Money.ZERO, after.selisih());
        assertEquals(before.lockedSubledgerAccounts(), after.lockedSubledgerAccounts());
        assertEquals(Money.of(6_000_000), after.editableAccounts().get("1101"));
        assertEquals(Money.of(400_000), after.editableAccounts().get("2304"));
        assertEquals(liveBefore, journalRepository.countNonOpeningJournals(), "Jurnal operasional tidak boleh terhapus");
        assertTrue(accountingService.getNeracaSnapshot(2026).isBalanced());
        assertTrue(journalRepository.findByVoucherNo("BKM-LIVE-001").isPresent());
        long audits = jdbc.sql("SELECT COUNT(*) FROM audit_logs WHERE action = 'OPENING_BALANCE_ADJUSTED'").query(Long.class).single();
        assertEquals(1L, audits);
    }

    // ==================== SYNTHETIC FIXTURE BUILDER ====================

    private void buildSyntheticFixture(Path dir, long danaCadangan, long smsASisaAwal) throws IOException {
        writeSupplement(dir, danaCadangan, smsASisaAwal);
        writeSimpanan(dir);
        writeKontrol(dir);
        writeUtang(dir);
        writeTabelarisMasuk(dir);
        writeTabelarisKeluar(dir);
    }

    private void writeSupplement(Path dir, long danaCadangan, long smsASisaAwal) throws IOException {
        byte[] template = templateWriter.generateTemplateBytes(2026);
        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(template))) {
            Sheet n = wb.getSheet("Neraca_Saldo_Awal");
            setNum(n, 4, 3, 5_000_000);     // 1101 Kas Tunai
            setNum(n, 5, 3, 15_000_000);    // 1102 Bank BRI
            setNum(n, 6, 3, 500_000);       // 2202 CRPPU
            setNum(n, 7, 3, 200_000);       // 2103 Hutang PPh
            setNum(n, 8, 3, 300_000);       // 2301 Dana Pengurus
            setNum(n, 14, 3, danaCadangan); // 3201 Dana Cadangan

            Sheet k = wb.getSheet("Komparador_Aktif");
            Row r1 = k.createRow(4);
            r1.createCell(0).setCellValue("Sayu Made Sudiasih");
            r1.createCell(1).setCellValue("INDIVIDU");
            r1.createCell(2).setCellValue("SMS_A");
            r1.createCell(3).setCellValue(10_000_000);
            r1.createCell(4).setCellValue(10);
            r1.createCell(5).setCellValue(1_000_000);
            r1.createCell(6).setCellValue(200_000);
            r1.createCell(7).setCellValue(2);
            r1.createCell(8).setCellValue(smsASisaAwal);
            r1.createCell(9).setCellValue("2025-11-01");
            r1.createCell(10).setCellValue("AKTIF");

            Row r2 = k.createRow(5);
            r2.createCell(0).setCellValue("Sayu Made Sudiasih");
            r2.createCell(1).setCellValue("INDIVIDU");
            r2.createCell(2).setCellValue("SMS_B");
            r2.createCell(3).setCellValue(5_000_000);
            r2.createCell(4).setCellValue(5);
            r2.createCell(5).setCellValue(1_000_000);
            r2.createCell(6).setCellValue(100_000);
            r2.createCell(7).setCellValue(0);
            r2.createCell(8).setCellValue(5_000_000);
            r2.createCell(9).setCellValue("2026-01-15");
            r2.createCell(10).setCellValue("AKTIF");

            Sheet c = wb.getSheet("Kontak_Anggota");
            Row cr = c.createRow(4);
            cr.createCell(0).setCellValue(1);
            cr.createCell(1).setCellValue("081234567890");
            cr.createCell(2).setCellValue("Sumbawa Besar");

            saveWorkbook(wb, dir.resolve("Cutover_Supplement_Template.xlsx"));
        }
    }

    private void writeSimpanan(Path dir) throws IOException {
        try (Workbook wb = new XSSFWorkbook()) {
            Sheet s = wb.createSheet("TA 2026");
            Object[][] rows = {
                    {1, 1, "I GEDE SUWECA", 1_000_000.4, 100_000, 1_100_000, 200_000, 0, 200_000, 500_000, 0, 500_000, 1_900_000},
                    {2, 2, "KOMANG KARMANTA", 1_000_000.3, 100_000, 1_050_000, 0, 100_000, 100_000, 500_000, 0, 500_000, 1_750_000},
                    {3, 3, "KETUT IRAWAN", 1_000_000.3, 100_000, 1_100_000, 0, 0, 0, 0, 0, 0, 1_200_000}
            };
            for (int i = 0; i < rows.length; i++) {
                Row r = s.createRow(6 + i);
                for (int c = 0; c < rows[i].length; c++) {
                    Object v = rows[i][c];
                    if (v instanceof Number n) r.createCell(c).setCellValue(n.doubleValue());
                    else r.createCell(c).setCellValue(String.valueOf(v));
                }
            }
            // Deliberately broken summary row (C8=200,000 instead of 300,000)
            Row sum = s.createRow(10);
            sum.createCell(0).setCellValue("Jumlah Seluruhnya");
            sum.createCell(4).setCellValue(300_000);
            sum.createCell(5).setCellValue(3_250_000);
            sum.createCell(8).setCellValue(200_000);
            sum.createCell(11).setCellValue(1_000_000);
            sum.createCell(12).setCellValue(4_750_000);
            saveWorkbook(wb, dir.resolve("Nominatif Simpanan Anggota.xlsx"));
        }
    }

    private void writeKontrol(Path dir) throws IOException {
        try (Workbook wb = new XSSFWorkbook()) {
            Sheet s = wb.createSheet("TA 2026");
            // Row 5 (idx 5): #1 pays Jan (50/50) & Feb (50/50)
            Row r1 = s.createRow(5);
            r1.createCell(0).setCellValue(1);
            r1.createCell(1).setCellValue(1);
            r1.createCell(2).setCellValue("I GEDE SUWECA");
            r1.createCell(3).setCellValue(1_000_000);
            r1.createCell(4).setCellValue(100_000);
            r1.createCell(5).setCellValue(1_100_000);
            r1.createCell(6).setCellValue(1_000_000.4);
            r1.createCell(7).setCellValue(100_000);
            r1.createCell(8).setCellValue(1_100_000.4);
            r1.createCell(9).setCellValue(50_000);
            r1.createCell(10).setCellValue(50_000);
            r1.createCell(11).setCellValue(50_000);
            r1.createCell(12).setCellValue(50_000);

            // #2 pays Jan (50/50)
            Row r2 = s.createRow(6);
            r2.createCell(0).setCellValue(2);
            r2.createCell(1).setCellValue(2);
            r2.createCell(2).setCellValue("KOMANG KARMANTA");
            r2.createCell(3).setCellValue(1_000_000);
            r2.createCell(4).setCellValue(50_000);
            r2.createCell(5).setCellValue(1_050_000);
            r2.createCell(6).setCellValue(1_000_000.3);
            r2.createCell(7).setCellValue(50_000);
            r2.createCell(8).setCellValue(1_050_000.3);
            r2.createCell(9).setCellValue(50_000);
            r2.createCell(10).setCellValue(50_000);

            // #3 pays Feb rapel (100/100)
            Row r3 = s.createRow(7);
            r3.createCell(0).setCellValue(3);
            r3.createCell(1).setCellValue(3);
            r3.createCell(2).setCellValue("KETUT IRAWAN");
            r3.createCell(3).setCellValue(1_000_000);
            r3.createCell(4).setCellValue(100_000);
            r3.createCell(5).setCellValue(1_100_000);
            r3.createCell(6).setCellValue(1_000_000.3);
            r3.createCell(7).setCellValue(100_000);
            r3.createCell(8).setCellValue(1_100_000.3);
            r3.createCell(11).setCellValue(100_000);
            r3.createCell(12).setCellValue(100_000);
            saveWorkbook(wb, dir.resolve("Kontrol Simpanan Wajib & CRPJAK.xlsx"));
        }
    }

    private void writeUtang(Path dir) throws IOException {
        try (Workbook wb = new XSSFWorkbook()) {
            Sheet s = wb.createSheet("TA2026");
            // Section 1: Carryover
            Row r1 = s.createRow(5);
            r1.createCell(0).setCellValue(1);
            r1.createCell(1).setCellValue(1);
            r1.createCell(2).setCellValue("I GEDE SUWECA");
            r1.createCell(4).setCellValue(10_000_000);
            r1.createCell(5).setCellValue("2025-06-15");
            r1.createCell(6).setCellValue("10 X");
            r1.createCell(7).setCellValue(6_000_000);
            r1.createCell(8).setCellValue(2_000_000);
            r1.createCell(9).setCellValue(300_000);
            r1.createCell(11).setCellValue(4_000_000);
            // Jan (cols 13..15)
            r1.createCell(13).setCellValue(1_000_000);
            r1.createCell(14).setCellValue(150_000);
            r1.createCell(15).setCellValue(1_000_000);
            // Feb (cols 16..18)
            r1.createCell(16).setCellValue(1_000_000);
            r1.createCell(17).setCellValue(150_000);
            r1.createCell(18).setCellValue(1_000_000);

            // Broken Section 1 summary row (C8=0, C9=0)
            Row s1 = s.createRow(7);
            s1.createCell(0).setCellValue("Jumlah seluruhnya");
            s1.createCell(4).setCellValue(10_000_000);
            s1.createCell(7).setCellValue(6_000_000);
            s1.createCell(8).setCellValue(0);
            s1.createCell(9).setCellValue(0);
            s1.createCell(11).setCellValue(4_000_000);

            // Section 2 header
            Row sec2 = s.createRow(10);
            sec2.createCell(0).setCellValue("Pencairan Januari s/d Desember 2026");

            Row r2 = s.createRow(12);
            r2.createCell(0).setCellValue(1);
            r2.createCell(1).setCellValue(2);
            r2.createCell(2).setCellValue("KOMANG KARMANTA");
            r2.createCell(4).setCellValue(10_000_000);
            r2.createCell(5).setCellValue("2026-02-10");
            r2.createCell(6).setCellValue("10 X");
            r2.createCell(7).setCellValue(0);
            r2.createCell(8).setCellValue(0);
            r2.createCell(9).setCellValue(0);
            r2.createCell(11).setCellValue(10_000_000);

            Row s2 = s.createRow(14);
            s2.createCell(0).setCellValue("Jumlah seluruhnya");
            s2.createCell(4).setCellValue(10_000_000);
            s2.createCell(8).setCellValue(0);
            s2.createCell(9).setCellValue(0);
            s2.createCell(11).setCellValue(10_000_000);
            saveWorkbook(wb, dir.resolve("Nominatif Utang Anggota.xlsx"));
        }
    }

    private void writeTabelarisMasuk(Path dir) throws IOException {
        try (Workbook wb = new XSSFWorkbook()) {
            CellStyle ds = dateStyle(wb);
            Sheet s = wb.createSheet("2026");
            // Jan block
            setDate(s.createRow(0), 0, LocalDate.of(2026, 1, 1), ds);
            s.createRow(5).createCell(1).setCellValue("Diterima pembayaran");
            masukRow(s.createRow(6), "Pokok hutang anggota", LocalDate.of(2026, 1, 31), ds, 1_000_000, "1", 7, 1_000_000);
            masukRow(s.createRow(7), "Bunga pinjaman", LocalDate.of(2026, 1, 31), ds, 150_000, "1", 8, 150_000);
            masukRow(s.createRow(8), "Simpanan Wajib", LocalDate.of(2026, 1, 31), ds, 100_000, "1", 10, 100_000);
            masukRow(s.createRow(9), "APJAK", LocalDate.of(2026, 1, 31), ds, 100_000, "1", 11, 100_000);
            s.createRow(10).createCell(1).setCellValue("Diterima modal dari Komparador");
            masukRow(s.createRow(11), "Sayu Made Sudiasih", LocalDate.of(2026, 1, 15), ds, 5_000_000, "1", 15, 5_000_000);
            Row jSum = s.createRow(12);
            jSum.createCell(0).setCellValue("Jumlah bulan ini");
            setDate(jSum, 2, LocalDate.of(2026, 1, 31), ds);
            jSum.createCell(3).setCellValue(6_350_000);
            jSum.createCell(4).setCellValue("1");

            // Feb block (with copy-paste typo in "Jumlah S/D Bulan Januari")
            setDate(s.createRow(15), 0, LocalDate.of(2026, 2, 1), ds);
            s.createRow(17).createCell(1).setCellValue("Diterima pembayaran");
            masukRow(s.createRow(18), "Pokok hutang anggota", LocalDate.of(2026, 2, 28), ds, 1_000_000, "3", 7, 1_000_000);
            masukRow(s.createRow(19), "Bunga pinjaman", LocalDate.of(2026, 2, 28), ds, 150_000, "3", 8, 150_000);
            masukRow(s.createRow(20), "Simpanan Wajib", LocalDate.of(2026, 2, 28), ds, 150_000, "3", 10, 150_000);
            masukRow(s.createRow(21), "APJAK", LocalDate.of(2026, 2, 28), ds, 150_000, "3", 11, 150_000);
            s.createRow(22).createCell(1).setCellValue("Diterima pembayaran simpanan");
            s.createRow(23).createCell(1).setCellValue("atas nama:");
            s.createRow(24).createCell(1).setCellValue("KOMANG KARMANTA");
            masukRow(s.createRow(25), "SWK", LocalDate.of(2026, 2, 10), ds, 100_000, "3", 12, 100_000);
            masukRow(s.createRow(26), "Administrasi pinjam", LocalDate.of(2026, 2, 10), ds, 100_000, "3", 13, 100_000);
            masukRow(s.createRow(27), "CRPPU", LocalDate.of(2026, 2, 10), ds, 100_000, "3", 14, 100_000);
            Row fSum = s.createRow(28);
            fSum.createCell(0).setCellValue("Jumlah bulan ini");
            setDate(fSum, 2, LocalDate.of(2026, 2, 28), ds);
            fSum.createCell(3).setCellValue(1_750_000);
            fSum.createCell(4).setCellValue("3");
            Row typo = s.createRow(29);
            typo.createCell(0).setCellValue("Jumlah S/D Bulan Januari");
            setDate(typo, 2, LocalDate.of(2026, 2, 28), ds);
            typo.createCell(3).setCellValue(8_100_000);
            saveWorkbook(wb, dir.resolve("Tabelaris Kas Masuk.xlsx"));
        }
    }

    private void writeTabelarisKeluar(Path dir) throws IOException {
        try (Workbook wb = new XSSFWorkbook()) {
            CellStyle ds = dateStyle(wb);
            Sheet s = wb.createSheet("2026");
            // Jan block
            setDate(s.createRow(0), 0, LocalDate.of(2026, 1, 1), ds);
            s.createRow(6).createCell(1).setCellValue("Dikeluarkan uang kas untuk");
            s.createRow(7).createCell(1).setCellValue("pembayaran pokok pinjaman");
            keluarRow(s.createRow(8), "Sayu Made Sudiasih (3X)", LocalDate.of(2026, 1, 31), ds, 1_000_000, "2", 15, 1_000_000);
            s.createRow(9).createCell(1).setCellValue("Pembayaran bunga pinjaman");
            keluarRow(s.createRow(10), "Sayu Made Sudiasih (3X)", LocalDate.of(2026, 1, 31), ds, 200_000, "2", 13, 200_000);
            keluarRow(s.createRow(11), "BO + BU", LocalDate.of(2026, 1, 31), ds, 150_000, "2", 16, 150_000);
            Row jSum = s.createRow(12);
            jSum.createCell(0).setCellValue("Jumlah bulan ini");
            setDate(jSum, 2, LocalDate.of(2026, 1, 31), ds);
            jSum.createCell(3).setCellValue(1_350_000);
            jSum.createCell(5).setCellValue("2");

            // Feb block (deliberately wrong header date 2026-01-01 + fractional PPh Final .33)
            setDate(s.createRow(15), 0, LocalDate.of(2026, 1, 1), ds);
            s.createRow(17).createCell(1).setCellValue("pembayaran pokok pinjaman");
            keluarRow(s.createRow(18), "Sayu Made Sudiasih (4X)", LocalDate.of(2026, 2, 28), ds, 1_000_000, "4", 15, 1_000_000);
            keluarRow(s.createRow(19), "Sayu Made Sudiasih (1X)", LocalDate.of(2026, 2, 28), ds, 1_000_000, "4", 15, 1_000_000);
            s.createRow(20).createCell(1).setCellValue("Pembayaran bunga pinjaman");
            keluarRow(s.createRow(21), "Sayu Made Sudiasih (4X)", LocalDate.of(2026, 2, 28), ds, 200_000, "4", 13, 200_000);
            keluarRow(s.createRow(22), "Sayu Made Sudiasih (1X)", LocalDate.of(2026, 2, 28), ds, 100_000, "4", 13, 100_000);
            s.createRow(23).createCell(1).setCellValue("Pinjaman untuk anggota:");
            keluarRow(s.createRow(24), "KOMANG KARMANTA", LocalDate.of(2026, 2, 10), ds, 10_000_000, "4", 7, 10_000_000);
            keluarRow(s.createRow(25), "Bayar PPH Final", LocalDate.of(2026, 2, 28), ds, 500_000.33, "4", 24, 500_000.33);
            Row fSum = s.createRow(26);
            fSum.createCell(0).setCellValue("Jumlah bulan ini");
            setDate(fSum, 2, LocalDate.of(2026, 2, 28), ds);
            fSum.createCell(3).setCellValue(12_800_000.33);
            fSum.createCell(5).setCellValue("4");
            saveWorkbook(wb, dir.resolve("Tabelaris Kas Keluar.xlsx"));
        }
    }

    private void masukRow(Row r, String uraian, LocalDate date, CellStyle ds, double cash, String noKas, int accCol, double accVal) {
        r.createCell(1).setCellValue(uraian);
        setDate(r, 2, date, ds);
        r.createCell(3).setCellValue(cash);
        r.createCell(4).setCellValue(noKas);
        r.createCell(accCol).setCellValue(accVal);
    }

    private void keluarRow(Row r, String uraian, LocalDate date, CellStyle ds, double cash, String noKas, int accCol, double accVal) {
        r.createCell(1).setCellValue(uraian);
        setDate(r, 2, date, ds);
        r.createCell(3).setCellValue(cash);
        r.createCell(5).setCellValue(noKas);
        r.createCell(accCol).setCellValue(accVal);
    }

    private void setNum(Sheet s, int rowIdx, int colIdx, double val) {
        Row r = s.getRow(rowIdx);
        if (r == null) r = s.createRow(rowIdx);
        Cell c = r.getCell(colIdx);
        if (c == null) c = r.createCell(colIdx);
        c.setCellValue(val);
    }

    private void setDate(Row r, int col, LocalDate d, CellStyle ds) {
        Cell c = r.createCell(col);
        c.setCellValue(d);
        c.setCellStyle(ds);
    }

    private CellStyle dateStyle(Workbook wb) {
        CellStyle st = wb.createCellStyle();
        st.setDataFormat(wb.createDataFormat().getFormat("yyyy-mm-dd"));
        return st;
    }

    private void saveWorkbook(Workbook wb, Path path) throws IOException {
        try (OutputStream out = Files.newOutputStream(path)) {
            wb.write(out);
        }
    }
}
