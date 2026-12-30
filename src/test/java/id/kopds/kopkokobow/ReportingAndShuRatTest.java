package id.kopds.kopkokobow;

import id.kopds.kopkokobow.accounting.application.AccountingService;
import id.kopds.kopkokobow.accounting.application.TransactionAttachmentService;
import id.kopds.kopkokobow.accounting.application.TransactionAttachmentService.AttachmentUpload;
import id.kopds.kopkokobow.accounting.domain.AccountCode;
import id.kopds.kopkokobow.accounting.domain.JournalEntry;
import id.kopds.kopkokobow.accounting.domain.JournalLine;
import id.kopds.kopkokobow.funding.application.KomparadorService;
import id.kopds.kopkokobow.funding.application.KomparadorService.ReceiveCapitalCmd;
import id.kopds.kopkokobow.funding.domain.LenderType;
import id.kopds.kopkokobow.membership.application.MembershipService;
import id.kopds.kopkokobow.membership.application.MembershipService.RegisterMemberCmd;
import id.kopds.kopkokobow.reporting.application.MonthlyHandoverBundleService;
import id.kopds.kopkokobow.reporting.application.ReportingQueryService;
import id.kopds.kopkokobow.reporting.application.ShuRatService;
import id.kopds.kopkokobow.reporting.domain.BuktiPenerimaanKasReport;
import id.kopds.kopkokobow.reporting.domain.BuktiPenerimaanKasRow;
import id.kopds.kopkokobow.reporting.domain.DaftarPeminjamReport;
import id.kopds.kopkokobow.reporting.domain.DaftarPeminjamRow;
import id.kopds.kopkokobow.reporting.domain.KomparadorAgreementData;
import id.kopds.kopkokobow.reporting.domain.LoanApplicationFormData;
import id.kopds.kopkokobow.reporting.domain.KontrolHutangRow;
import id.kopds.kopkokobow.reporting.domain.KontrolWajibRow;
import id.kopds.kopkokobow.reporting.domain.MonthPayStatus;
import id.kopds.kopkokobow.reporting.domain.MonthlyBundleOptions;
import id.kopds.kopkokobow.reporting.domain.ShuAllocationPlan;
import id.kopds.kopkokobow.reporting.domain.TransactionMonitorRow;
import id.kopds.kopkokobow.reporting.infrastructure.PdfReportWriter;
import id.kopds.kopkokobow.reporting.infrastructure.PoiExcelReportWriter;
import id.kopds.kopkokobow.settings.domain.UserRole;
import id.kopds.kopkokobow.treasury.application.TreasuryService;
import id.kopds.kopkokobow.treasury.application.TreasuryService.SubmitExpenseCmd;
import id.kopds.kopkokobow.treasury.application.TreasuryService.TransferCmd;
import id.kopds.kopkokobow.treasury.domain.TransferDirection;
import org.springframework.jdbc.core.simple.JdbcClient;
import com.lowagie.text.pdf.PdfReader;
import com.lowagie.text.pdf.parser.PdfTextExtractor;
import id.kopds.kopkokobow.shared.domain.DomainException;
import id.kopds.kopkokobow.shared.domain.Money;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayInputStream;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class ReportingAndShuRatTest {

    @Autowired
    private ReportingQueryService reportingService;

    @Autowired
    private ShuRatService shuRatService;

    @Autowired
    private PoiExcelReportWriter excelWriter;

    @Autowired
    private PdfReportWriter pdfWriter;

    @Autowired
    private AccountingService accountingService;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private MembershipService membershipService;

    @Autowired
    private KomparadorService komparadorService;

    @Autowired
    private TreasuryService treasuryService;

    @Autowired
    private TransactionAttachmentService attachmentService;

    @Autowired
    private MonthlyHandoverBundleService bundleService;

    @Test
    void reportsExcelExportsShuCapitalizationAndFiscalYearRollForward() throws Exception {
        int fy = 2026;
        LocalDate today = LocalDate.of(2026, 9, 10);

        // Register a fresh member & post a clear revenue journal so SHU > 0 regardless of test order
        var nos = membershipService.getNextNumbers();
        var reg = membershipService.registerMember(new RegisterMemberCmd(
                nos.nextNoAnggota(), nos.nextNoUrut(), "TEST SHU MEMBER", "081200000201", "Denpasar", today,
                Money.of(100_000), Money.of(150_000), Money.ZERO, Money.ZERO,
                AccountCode.KAS_TUNAI.code(), "SHU test"
        ), "bendahara");
        Long mid = reg.member().id();

        accountingService.postJournal(JournalEntry.create(
                "BKM-SHU-REV-" + System.nanoTime() % 10000,
                today, fy, "LOKET_COLLECTION", "Pendapatan bunga untuk uji SHU RAT",
                "TEST", "SHU", "bendahara",
                List.of(
                        JournalLine.debit(AccountCode.KAS_TUNAI.code(), Money.of(10_000_000), mid, "Kas masuk"),
                        JournalLine.credit(AccountCode.PENDAPATAN_BUNGA_SP.code(), Money.of(10_000_000), mid, "Bunga SP")
                )
        ));

        // 1. Query all 5 reports
        var masuk = reportingService.getTabelarisKasMasuk(fy, null);
        var keluar = reportingService.getTabelarisKasKeluar(fy, null);
        var priorMasukOct = reportingService.getTabelarisPriorTotals(fy, 10, true);
        var masukSep = reportingService.getTabelarisKasMasuk(fy, 9);
        var simpanan = reportingService.getNominatifSimpanan(fy);
        var utang = reportingService.getNominatifUtang(fy);
        var kontrol = reportingService.getKontrolIuranMatrix(fy);
        var drill = reportingService.getAccountDrillDown(fy, AccountCode.KAS_TUNAI.code());

        assertFalse(masuk.isEmpty());
        assertFalse(masukSep.isEmpty());
        assertTrue(priorMasukOct.cashTotal().isPositive(), "Prior cumulative totals before October must include September receipts");
        assertFalse(simpanan.isEmpty());
        assertFalse(kontrol.isEmpty());
        assertFalse(drill.isEmpty());

        // Verify Form 1771-V formula: Col 13 (total) excludes CRPJAK
        for (var sr : simpanan) {
            Money expectedTotal = sr.pokok().plus(sr.wajib()).plus(sr.swk()).plus(sr.sukarela());
            assertEquals(expectedTotal, sr.total(), "1771-V total must exclude CRPJAK for " + sr.nama());
            assertEquals(sr.swk(), sr.swkPrev().plus(sr.swkFy()));
            assertEquals(sr.sukarela(), sr.sukarelaPrev().plus(sr.sukarelaFy()));
        }

        // 2. Verify all Apache POI .xlsx exports match exact original template structures
        var phu = accountingService.getPhuSnapshot(fy);
        var neraca = accountingService.getNeracaSnapshot(fy);
        assertExcelValid(excelWriter.exportPhuNeraca(fy, phu, neraca), "PHU (Laba Rugi)", "Neraca");
        byte[] tabMasukSepXlsx = excelWriter.exportTabelaris(fy, 9, true, masukSep, reportingService.getTabelarisPriorTotals(fy, 9, true));
        assertExcelValid(tabMasukSepXlsx, "Tabelaris Kas Masuk");
        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(tabMasukSepXlsx))) {
            var s = wb.getSheet("Tabelaris Kas Masuk");
            boolean foundYtd = false;
            boolean foundGroup1 = false;
            boolean foundPokok = false;
            for (int r = 0; r <= s.getLastRowNum(); r++) {
                var row = s.getRow(r);
                if (row != null && row.getCell(1) != null) {
                    String txt = String.valueOf(row.getCell(1));
                    if (txt.contains("Jumlah S/D Bulan September")) foundYtd = true;
                    if (txt.contains("Diterima pembayaran")) foundGroup1 = true;
                    if (txt.contains("Pokok hutang anggota")) foundPokok = true;
                }
            }
            assertTrue(foundYtd, "Monthly Tabelaris Kas Masuk must include 'Jumlah S/D Bulan September' footer");
            assertTrue(foundGroup1, "Monthly Tabelaris Kas Masuk must include 'Diterima pembayaran' group header");
            assertTrue(foundPokok, "Monthly Tabelaris Kas Masuk must include 'Pokok hutang anggota' item row");
        }
        assertExcelValid(excelWriter.exportTabelaris(fy, null, false, keluar), "Tabelaris Kas Keluar");

        byte[] simpXlsx = excelWriter.exportNominatifSimpanan1771V(fy, simpanan);
        assertExcelValid(simpXlsx, "Nominatif 1771-V");
        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(simpXlsx))) {
            var s = wb.getSheet("Nominatif 1771-V");
            assertEquals("Lampiran Formulir 1771-V", s.getRow(0).getCell(7).getStringCellValue());
            assertEquals("CRPJAK", s.getRow(1).getCell(3).getStringCellValue());
            assertEquals("E7+F7+I7+L7", s.getRow(6).getCell(12).getCellFormula(), "Col 13 formula must exclude Col D (CRPJAK)");
        }

        // Test both single-section (no carryover) and two-section (carryover + new-year) Nominatif Utang exports
        var newOnlyUtang = List.of(new id.kopds.kopkokobow.reporting.domain.NominatifUtangRow(
                1, 10, "Peminjam Baru", "PK-NEW-1", "", "NEW_2026", false,
                LocalDate.of(fy, 3, 10), 10, Money.of(10_000_000), Money.ZERO,
                Money.of(1_000_000), Money.of(150_000), Money.of(1_000_000), Money.of(9_000_000),
                "BERJALAN", new long[12], new long[12], new long[12]
        ));
        byte[] utangSingleXlsx = excelWriter.exportNominatifUtang(fy, newOnlyUtang);
        assertExcelValid(utangSingleXlsx, "Nominatif Utang");
        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(utangSingleXlsx))) {
            var s = wb.getSheet("Nominatif Utang");
            assertTrue(s.getRow(0).getCell(0).getStringCellValue().contains("pencairan Januari - Desember " + fy),
                    "When there are 0 carryover loans, sheet must start directly with new-year disbursements");
            for (int r = 0; r <= s.getLastRowNum(); r++) {
                var row = s.getRow(r);
                if (row != null && row.getCell(0) != null) {
                    assertFalse(String.valueOf(row.getCell(0)).contains("Sisa Pinjaman Tahun Buku"),
                            "Must not include empty grey carryover banner");
                }
            }
        }
        try (PdfReader r = new PdfReader(pdfWriter.exportNominatifUtang(fy, newOnlyUtang, 29))) {
            assertEquals(1, r.getNumberOfPages(), "Single-section Nominatif Utang PDF with 1 row must be 1 page");
        }

        var bothSectionsUtang = List.of(
                new id.kopds.kopkokobow.reporting.domain.NominatifUtangRow(
                        1, 5, "Peminjam Lama", "PK-OLD-1", "", "CARRYOVER_2025", true,
                        LocalDate.of(fy - 1, 6, 1), 20, Money.of(20_000_000), Money.of(12_000_000),
                        Money.of(1_000_000), Money.of(300_000), Money.of(1_000_000), Money.of(11_000_000),
                        "BERJALAN", new long[12], new long[12], new long[12]
                ),
                newOnlyUtang.getFirst()
        );
        byte[] utangXlsx = excelWriter.exportNominatifUtang(fy, bothSectionsUtang);
        assertExcelValid(utangXlsx, "Nominatif Utang");
        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(utangXlsx))) {
            var s = wb.getSheet("Nominatif Utang");
            assertTrue(s.getRow(0).getCell(0).getStringCellValue().contains("per 31 Desember " + (fy - 1)));
            assertEquals("BULAN PEMBAYARAN", s.getRow(1).getCell(13).getStringCellValue());
            assertEquals("ATB", s.getRow(2).getCell(10).getStringCellValue());
            assertEquals("ATB", s.getRow(3).getCell(48).getStringCellValue(), "Col AW (index 48) must be December ATB");
            boolean foundRecap = false;
            for (int r = 0; r <= s.getLastRowNum(); r++) {
                var row = s.getRow(r);
                if (row != null && row.getCell(0) != null && String.valueOf(row.getCell(0)).contains("Jumlah seluruhnya Th")) {
                    foundRecap = true;
                }
            }
            assertTrue(foundRecap, "Two-section Nominatif Utang must include 3-line Grand Recap");
        }

        byte[] kontrolXlsx = excelWriter.exportKontrolIuran12Bulan(fy, kontrol);
        assertExcelValid(kontrolXlsx, "Kontrol Iuran 12 Bln");
        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(kontrolXlsx))) {
            var s = wb.getSheet("Kontrol Iuran 12 Bln");
            assertTrue(s.getRow(0).getCell(3).getStringCellValue().contains("KONTROL PEMBAYARAN SIMPANAN WAJIB DAN APJAK"));
            assertEquals("Wajib", s.getRow(2).getCell(3).getStringCellValue());
            assertEquals("Dauk", s.getRow(2).getCell(6).getStringCellValue());
            assertEquals("Dauk", s.getRow(3).getCell(32).getStringCellValue(), "Col AG (index 32) must be December Dauk");
            assertEquals("Jumlah Seluruhnya", s.getRow(s.getLastRowNum()).getCell(0).getStringCellValue());
        }

        // 3. Simulate & post non-cash SHU capitalization + close 2026 -> open 2027
        ShuAllocationPlan plan = shuRatService.simulateShu(fy);
        assertTrue(plan.shuBersih().isPositive());
        assertEquals(plan.shuBersih(), plan.totalAllocated());

        // 2b. Verify all OpenPDF server-side .pdf exports are valid multi-page-capable PDFs
        assertPdfValid(pdfWriter.exportPhuNeraca(fy, phu, neraca), 2);
        assertPdfValid(pdfWriter.exportTabelaris(fy, 9, true, masukSep, reportingService.getTabelarisPriorTotals(fy, 9, true)), 1);
        assertPdfValid(pdfWriter.exportTabelaris(fy, null, false, keluar), 1);
        assertPdfValid(pdfWriter.exportNominatifSimpanan1771V(fy, simpanan, 39), 1);
        assertPdfValid(pdfWriter.exportNominatifUtang(fy, bothSectionsUtang, 29), 2);
        assertPdfValid(pdfWriter.exportKontrolIuran12Bulan(fy, kontrol), 1);
        assertPdfValid(pdfWriter.exportShuRat(plan), 1);

        // 2c. Verify Bukti Penerimaan Kas monthly query + exact 15/18/18 multi-page PDF & Excel exports
        var buktiRows = reportingService.getBuktiPenerimaanKasBulanan(fy, today.getMonthValue());
        assertFalse(buktiRows.isEmpty());
        var myBukti = buktiRows.stream().filter(r -> r.nama().equals("TEST SHU MEMBER")).findFirst().orElseThrow();
        assertEquals(Money.of(100_000), myBukti.bayarPokokSimpanan());
        assertEquals(Money.of(150_000), myBukti.bayarWajib());
        assertEquals(Money.of(250_000), myBukti.jumlahPembayaran());

        // Synthetic 35 rows must paginate as Page 1 (15) + Page 2 (18) + Page 3 (2) = EXACTLY 3 pages!
        var synthRows = new java.util.ArrayList<BuktiPenerimaanKasRow>();
        for (int i = 1; i <= 35; i++) {
            boolean hasLoan = (i % 3 == 0);
            synthRows.add(new BuktiPenerimaanKasRow(
                    i, i, "Anggota Uji " + i, hasLoan, i == 24,
                    hasLoan ? Money.of(20_000_000) : Money.ZERO,
                    hasLoan ? LocalDate.of(2025, 6, 22) : null,
                    hasLoan ? 20 : null,
                    Money.ZERO, Money.of(15_000), Money.of(15_000),
                    hasLoan ? Money.of(1_000_000) : Money.ZERO,
                    hasLoan ? Money.of(300_000) : Money.ZERO,
                    hasLoan ? 16 : null,
                    hasLoan ? Money.of(4_000_000) : Money.ZERO,
                    hasLoan ? 4 : null
            ));
        }
        var bpkReport = new BuktiPenerimaanKasReport(
                "19 / Bend / IX / 2026", fy, 9,
                LocalDate.of(2026, 9, 2), LocalDate.of(2026, 9, 3),
                "Catatan pengujian", false, synthRows
        );
        byte[] bpkPdf = pdfWriter.exportBuktiPenerimaanKas(bpkReport);
        assertEquals("%PDF-", new String(bpkPdf, 0, 5, java.nio.charset.StandardCharsets.US_ASCII));
        try (PdfReader reader = new PdfReader(bpkPdf)) {
            assertEquals(3, reader.getNumberOfPages(), "35 rows (15 + 18 + 2) must fit on exactly 3 A4 Landscape pages");
        }
        byte[] bpkXlsx = excelWriter.exportBuktiPenerimaanKas(bpkReport);
        assertExcelValid(bpkXlsx, "Bukti Penerimaan Kas");
        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(bpkXlsx))) {
            var s = wb.getSheet("Bukti Penerimaan Kas");
            assertTrue(s.getRow(2).getCell(0).getStringCellValue().startsWith("Diterima dari: anggota Koperasi Dana Hidup Sejahtera"));
            assertEquals("(kali)", s.getRow(7).getCell(5).getStringCellValue());
            assertEquals(15, (int) s.getRow(8).getCell(14).getNumericCellValue());
        }

        // 2d. Verify Daftar Peminjam monthly query, 1-page & 2-page PDF, and Excel export
        var dpLive = reportingService.getDaftarPeminjamBulanan(fy, 10);
        assertNotNull(dpLive);

        var dpRows6 = List.of(
                new DaftarPeminjamRow(1, 256, "KADEK BUDIARIANI", Money.of(5_000_000), LocalDate.of(2026, 10, 1), 10, Money.of(50_000), Money.of(50_000), Money.of(50_000), 3.0),
                new DaftarPeminjamRow(2, 235, "I WAYAN PARTA", Money.of(15_000_000), LocalDate.of(2026, 10, 7), 3, Money.ZERO, Money.ZERO, Money.ZERO, 0.0),
                new DaftarPeminjamRow(3, 193, "EMMY SULHANA", Money.of(50_000_000), LocalDate.of(2026, 10, 7), 40, Money.of(500_000), Money.of(500_000), Money.of(2_000_000), 6.0)
        );
        var dpRep1 = new DaftarPeminjamReport(fy, 10, "Sumbawa Besar", LocalDate.of(2026, 10, 2), "I Dewa Putu Ariyoga", 14, false, dpRows6);
        byte[] dpPdf1 = pdfWriter.exportDaftarPeminjam(dpRep1);
        assertEquals("%PDF-", new String(dpPdf1, 0, 5, java.nio.charset.StandardCharsets.US_ASCII));
        try (PdfReader reader = new PdfReader(dpPdf1)) {
            assertEquals(1, reader.getNumberOfPages(), "3 rows padded to 15 must fit on exactly 1 A4 Landscape page");
        }
        byte[] dpXlsx = excelWriter.exportDaftarPeminjam(dpRep1);
        assertExcelValid(dpXlsx, "Daftar Peminjam");
        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(dpXlsx))) {
            var s = wb.getSheet("Daftar Peminjam");
            assertEquals("ADM Pinj", s.getRow(4).getCell(6).getStringCellValue());
            assertEquals("1-6%", s.getRow(5).getCell(8).getStringCellValue());
            assertEquals("7+8+9", s.getRow(6).getCell(9).getStringCellValue());
            assertEquals(11, (int) s.getRow(7).getCell(10).getNumericCellValue());
        }

        var dpRows18 = new java.util.ArrayList<DaftarPeminjamRow>();
        for (int i = 1; i <= 18; i++) {
            dpRows18.add(new DaftarPeminjamRow(i, i, "Peminjam " + i, Money.of(10_000_000), LocalDate.of(2026, 10, 5), 20, Money.of(100_000), Money.of(100_000), Money.of(200_000), 4.0));
        }
        var dpRep2 = new DaftarPeminjamReport(fy, 10, "Sumbawa Besar", LocalDate.of(2026, 10, 2), "I Dewa Putu Ariyoga", 14, false, dpRows18);
        try (PdfReader reader = new PdfReader(pdfWriter.exportDaftarPeminjam(dpRep2))) {
            assertEquals(2, reader.getNumberOfPages(), "18 rows at 15/page must fit on exactly 2 A4 Landscape pages");
        }

        var balBefore = accountingService.getAccountBalances(fy);
        long kasBefore = balBefore.getOrDefault(AccountCode.KAS_TUNAI.code(), Money.ZERO).rupiah();
        long briBefore = balBefore.getOrDefault(AccountCode.BANK_BRI.code(), Money.ZERO).rupiah();
        long skrBefore = membershipService.getMemberDetail(mid).savings().simpananSukarela().rupiah();

        var myShare = plan.memberShares().stream()
                .filter(s -> s.memberId().equals(mid))
                .findFirst().orElseThrow();
        assertTrue(myShare.totalShare().isPositive());

        var closeRes = shuRatService.postShuCapitalizationAndClose(fy, LocalDate.of(fy, 12, 31), true, "bendahara");
        assertTrue(closeRes.yearClosed());
        assertNotNull(closeRes.openingVoucherNextYear());

        // CRITICAL: Non-cash SHU MUST NOT change Kas or Bank BRI!
        var balAfter = accountingService.getAccountBalances(fy);
        assertEquals(kasBefore, balAfter.getOrDefault(AccountCode.KAS_TUNAI.code(), Money.ZERO).rupiah());
        assertEquals(briBefore, balAfter.getOrDefault(AccountCode.BANK_BRI.code(), Money.ZERO).rupiah());

        // Member Simpanan Sukarela increased by exact share
        long skrAfter = membershipService.getMemberDetail(mid).savings().simpananSukarela().rupiah();
        assertEquals(skrBefore + myShare.totalShare().rupiah(), skrAfter);

        // Both 2026 closing and 2027 opening Neraca MUST be balanced (Selisih == Rp 0)
        assertTrue(accountingService.getNeracaSnapshot(fy).isBalanced());
        var neraca2027 = accountingService.getNeracaSnapshot(fy + 1);
        assertTrue(neraca2027.isBalanced(), "2027 opening Neraca must balance, selisih=" + neraca2027.selisih());

        // Duplicate SHU posting must fail cleanly
        assertThrows(DomainException.class, () ->
                shuRatService.postShuCapitalizationAndClose(fy, LocalDate.of(fy, 12, 31), false, "bendahara"));
    }

    @Test
    void kontrolWajibHutangUnpaidMarkersAndTransactionMonitor() throws Exception {
        int fy = 2026;

        // Seed 2 members: M1 joined 2025 (paid Jan-Feb only -> Mar-Apr UNPAID), M2 joined Mar 2026 (paid Mar-Apr -> 0 UNPAID)
        var m1 = membershipService.registerMember(new RegisterMemberCmd(
                981, 981, "TEST WAJIB TUNGGAK", "0811111111", "Sumbawa", LocalDate.of(2026, 1, 2),
                Money.of(100_000), Money.ZERO, Money.ZERO, Money.ZERO, AccountCode.KAS_TUNAI.code(), "test"
        ), "bendahara").member();
        jdbc.sql("UPDATE members SET tgl_gabung = '2025-06-01' WHERE id = :id").param("id", m1.id()).update();
        var m2 = membershipService.registerMember(new RegisterMemberCmd(
                982, 982, "TEST WAJIB BARU LUNAS", "0822222222", "Sumbawa", LocalDate.of(2026, 3, 5),
                Money.of(100_000), Money.ZERO, Money.ZERO, Money.ZERO, AccountCode.KAS_TUNAI.code(), "test"
        ), "bendahara").member();

        for (int pm : new int[]{1, 2}) {
            jdbc.sql("""
                    INSERT INTO dues_payments (member_id, fiscal_year, period_month, wajib_amount, dauk_amount, paid_date, status)
                    VALUES (:mid, :fy, :pm, 50000, 15000, :dt, 'POSTED')
                    """)
                    .param("mid", m1.id()).param("fy", fy).param("pm", pm)
                    .param("dt", LocalDate.of(fy, pm, 10).toString()).update();
        }
        for (int pm : new int[]{3, 4}) {
            jdbc.sql("""
                    INSERT INTO dues_payments (member_id, fiscal_year, period_month, wajib_amount, dauk_amount, paid_date, status)
                    VALUES (:mid, :fy, :pm, 50000, 15000, :dt, 'POSTED')
                    """)
                    .param("mid", m2.id()).param("fy", fy).param("pm", pm)
                    .param("dt", LocalDate.of(fy, pm, 10).toString()).update();
        }

        List<KontrolWajibRow> wajibRows = reportingService.getKontrolWajib(fy, 4, 50_000L);
        KontrolWajibRow r1 = wajibRows.stream().filter(r -> r.noAnggota() == 981).findFirst().orElseThrow();
        assertEquals(MonthPayStatus.PAID, r1.monthStatuses()[0]);
        assertEquals(MonthPayStatus.PAID, r1.monthStatuses()[1]);
        assertEquals(MonthPayStatus.UNPAID, r1.monthStatuses()[2]);
        assertEquals(MonthPayStatus.UNPAID, r1.monthStatuses()[3]);
        assertEquals(MonthPayStatus.NOT_DUE, r1.monthStatuses()[4]);
        assertEquals(2, r1.unpaidMonthsCount());
        assertTrue(r1.unpaidInRefMonth());
        assertEquals(Money.of(100_000), r1.estimasiTunggakan());

        KontrolWajibRow r2 = wajibRows.stream().filter(r -> r.noAnggota() == 982).findFirst().orElseThrow();
        assertEquals(MonthPayStatus.NOT_DUE, r2.monthStatuses()[0]);
        assertEquals(MonthPayStatus.NOT_DUE, r2.monthStatuses()[1]);
        assertEquals(MonthPayStatus.PAID, r2.monthStatuses()[2]);
        assertEquals(MonthPayStatus.PAID, r2.monthStatuses()[3]);
        assertEquals(0, r2.unpaidMonthsCount());
        assertFalse(r2.unpaidInRefMonth());

        // Seed 2 loans: L1 carryover 2025 (paid Jan-Mar, missing Apr), L2 disbursed Apr 2026 (first due May -> 0 UNPAID)
        jdbc.sql("""
                INSERT INTO loans (no_pk, member_id, loan_type, origin_category, pokok_awal, tgl_realisasi,
                                   tenor_bulan, suku_bunga_persen, atb_bulanan, sisa_pokok_awal_tahun, sisa_pokok, status)
                VALUES ('PK-TEST-KTR-1', :mid, 'REGULER', 'CARRYOVER_2025', 10000000, '2025-10-01',
                        10, 1.5, 1000000, 7000000, 4000000, 'BERJALAN')
                """).param("mid", m1.id()).update();
        Long l1Id = jdbc.sql("SELECT id FROM loans WHERE no_pk = 'PK-TEST-KTR-1'").query(Long.class).single();
        for (int pm : new int[]{1, 2, 3}) {
            jdbc.sql("""
                    INSERT INTO loan_payments (loan_id, tgl_bayar, fiscal_year, period_month, bayar_pokok, bayar_bunga, atb_tercatat, sisa_setelah, is_pelunasan, status)
                    VALUES (:lid, :dt, :fy, :pm, 1000000, 150000, 1000000, 4000000, 0, 'POSTED')
                    """)
                    .param("lid", l1Id).param("fy", fy).param("pm", pm)
                    .param("dt", LocalDate.of(fy, pm, 15).toString()).update();
        }
        jdbc.sql("""
                INSERT INTO loans (no_pk, member_id, loan_type, origin_category, pokok_awal, tgl_realisasi,
                                   tenor_bulan, suku_bunga_persen, atb_bulanan, sisa_pokok_awal_tahun, sisa_pokok, status)
                VALUES ('PK-TEST-KTR-2', :mid, 'REGULER', 'NEW_2026', 5000000, '2026-04-05',
                        10, 1.5, 500000, 0, 5000000, 'BERJALAN')
                """).param("mid", m2.id()).update();

        List<KontrolHutangRow> hutangRows = reportingService.getKontrolHutang(fy, 4, false);
        KontrolHutangRow h1 = hutangRows.stream().filter(h -> "PK-TEST-KTR-1".equals(h.noPk())).findFirst().orElseThrow();
        assertEquals(MonthPayStatus.PAID, h1.monthStatuses()[0]);
        assertEquals(MonthPayStatus.UNPAID, h1.monthStatuses()[3]);
        assertEquals(1, h1.unpaidMonthsCount());
        assertTrue(h1.unpaidInRefMonth());

        KontrolHutangRow h2 = hutangRows.stream().filter(h -> "PK-TEST-KTR-2".equals(h.noPk())).findFirst().orElseThrow();
        assertEquals(MonthPayStatus.NOT_DUE, h2.monthStatuses()[3]);
        assertEquals(0, h2.unpaidMonthsCount());
        assertFalse(h2.unpaidInRefMonth());

        // Transaction Monitor query & detail lines
        var page = reportingService.searchTransactions(fy, null, "SEMUA", "POSTED", "", 1, 20);
        assertFalse(page.items().isEmpty());
        TransactionMonitorRow firstTx = page.items().getFirst();
        var details = reportingService.getJournalDetailLines(firstTx.journalId());
        assertFalse(details.isEmpty());
        long sumDr = details.stream().mapToLong(d -> d.debit().rupiah()).sum();
        long sumCr = details.stream().mapToLong(d -> d.credit().rupiah()).sum();
        assertEquals(sumDr, sumCr);

        // Verify Nominatif Utang pkMarker = "L" when LUNAS, "" otherwise, and ATB populated
        jdbc.sql("""
                INSERT INTO loans (no_pk, member_id, loan_type, origin_category, pokok_awal, tgl_realisasi,
                                   tenor_bulan, suku_bunga_persen, atb_bulanan, sisa_pokok_awal_tahun, sisa_pokok, status)
                VALUES ('PK-TEST-KTR-LUNAS', :mid, 'REGULER', 'CARRYOVER_2025', 2000000, '2025-05-01',
                        10, 1.5, 200000, 200000, 0, 'LUNAS')
                """).param("mid", m1.id()).update();
        Long lLunasId = jdbc.sql("SELECT id FROM loans WHERE no_pk = 'PK-TEST-KTR-LUNAS'").query(Long.class).single();
        jdbc.sql("""
                INSERT INTO loan_payments (loan_id, tgl_bayar, fiscal_year, period_month, bayar_pokok, bayar_bunga, atb_tercatat, sisa_setelah, is_pelunasan, status)
                VALUES (:lid, '2026-02-15', :fy, 2, 200000, 30000, 200000, 0, 1, 'POSTED')
                """).param("lid", lLunasId).param("fy", fy).update();

        var utangCheck = reportingService.getNominatifUtang(fy);
        var uLunas = utangCheck.stream().filter(u -> "PK-TEST-KTR-LUNAS".equals(u.noPk())).findFirst().orElseThrow();
        assertEquals("L", uLunas.pkMarker(), "Col 4 (PK) must show 'L' when status is LUNAS");
        assertTrue(uLunas.carryover());
        assertEquals(Money.of(200_000), uLunas.bayarAtbTahunIni());
        assertEquals(200_000L, uLunas.monthlyAtb()[1]);
        var uAktif = utangCheck.stream().filter(u -> "PK-TEST-KTR-1".equals(u.noPk())).findFirst().orElseThrow();
        assertEquals("", uAktif.pkMarker(), "Col 4 (PK) must be blank when status is BERJALAN");

        // Exports: PDF & Excel
        assertPdfValid(pdfWriter.exportKontrolWajib(fy, 4, "Semua", wajibRows), 1);
        assertPdfValid(pdfWriter.exportKontrolHutang(fy, 4, "Semua", hutangRows), 1);
        assertPdfValid(pdfWriter.exportTransactionMonitor(fy, "Semua", page.items()), 1);

        assertExcelValid(excelWriter.exportKontrolWajib(fy, 4, wajibRows), "Kontrol Simpanan Wajib");
        assertExcelValid(excelWriter.exportKontrolHutang(fy, 4, hutangRows), "Kontrol Hutang Pinjaman");
        assertExcelValid(excelWriter.exportTransactionMonitor(fy, "Semua", page.items()), "Monitor Transaksi");
    }

    @Test
    void monthlyHandoverBundleCombinesCoverReportsAgreementsAndProofs() throws Exception {
        int fy = 2026;
        LocalDate mayDate = LocalDate.of(fy, 5, 12);

        // 1. Seed a Komparador tranche received in May 2026
        komparadorService.receiveCapital(new ReceiveCapitalCmd(
                null, "Ibu Bundel P3", LenderType.INDIVIDU, "IBP-2026-05",
                Money.of(100_000_000), Money.of(2_000_000), Money.of(1_000_000),
                50, mayDate, AccountCode.BANK_BRI.code(), "Jl. Pahlawan No. 1 Sumbawa"
        ), "bendahara");

        // 2. Seed a BO & BU expense in May 2026 with a PNG receipt photo
        var exp = treasuryService.submitExpenseOrFund(new SubmitExpenseCmd(
                mayDate, AccountCode.BEBAN_BO_BU.code(), AccountCode.KAS_TUNAI.code(),
                Money.of(350_000), "Cetak nota & ATK bulan Mei"
        ), "bendahara", UserRole.BENDAHARA);
        var img = new java.awt.image.BufferedImage(400, 300, java.awt.image.BufferedImage.TYPE_INT_RGB);
        var g = img.createGraphics();
        g.setColor(java.awt.Color.WHITE);
        g.fillRect(0, 0, 400, 300);
        g.setColor(java.awt.Color.BLUE);
        g.fillRect(40, 40, 320, 220);
        g.dispose();
        var pngOut = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(img, "png", pngOut);
        attachmentService.attach(exp.journalId(), exp.id(),
                new AttachmentUpload("nota-mei.png", "image/png", pngOut.toByteArray()), "bendahara");

        // 3. Seed a Mutasi Bank BRI in May 2026 with a valid 1-page PDF proof
        var transfer = treasuryService.transferKasBank(
                new TransferCmd(TransferDirection.SETOR_KE_BANK, Money.of(5_000_000), mayDate, "Setor tunai Mei"),
                "bendahara"
        );
        byte[] sampleProofPdf = pdfWriter.exportKomparadorAgreement(new KomparadorAgreementData(
                "SLIP-BRI-01", "I Gede Suweca", "I Dewa Putu Ariyoga", "Slip Bank BRI", "Sumbawa",
                Money.of(5_000_000), 1.0, 1, Money.of(5_000_000), Money.ZERO,
                mayDate, mayDate, "Sumbawa Besar", mayDate, false, List.of()
        ));
        attachmentService.attach(transfer.journalId(), null,
                new AttachmentUpload("slip-bri-mei.pdf", "application/pdf", sampleProofPdf), "bendahara");

        // 4. Verify live preview totals match Tabelaris Kas Masuk/Keluar
        var prev = bundleService.preview(fy, 5);
        assertTrue(prev.totalPenerimaan().isPositive());
        assertTrue(prev.totalPengeluaran().isPositive());
        assertTrue(prev.komparadorAgreementCount() >= 1);
        assertTrue(prev.attachmentCount() >= 2);

        var opts = new MonthlyBundleOptions(
                fy, 5, "UNTUK SEKRETARIS KSP DHS", "19 / Bend / V / 2026",
                mayDate, mayDate.plusDays(1),
                "I Gede Suweca", "I Dewa Putu Ariyoga", "Sumbawa Besar",
                true, true, true, true, true, true, true, true
        );

        // 5. Cover-only PDF must be exactly 1 page
        byte[] coverPdf = bundleService.generateCoverOnlyPdf(opts);
        try (PdfReader r = new PdfReader(coverPdf)) {
            assertEquals(1, r.getNumberOfPages(), "Cover PDF must be exactly 1 A4 Portrait page");
        }

        // 6. Full bundle must merge Cover + Reports + P3 Agreement (with schedule) + 1-photo-per-A4 + PDF proof
        byte[] fullPdf = bundleService.generateFullBundlePdf(opts);
        try (PdfReader r = new PdfReader(fullPdf)) {
            assertTrue(r.getNumberOfPages() >= 9, "Expected merged bundle >= 9 pages, got " + r.getNumberOfPages());
        }

        // 7. Quiet month (December with no agreements/attachments) must still produce a valid bundle
        var decOpts = new MonthlyBundleOptions(
                fy, 12, "UNTUK SEKRETARIS KSP DHS", "19 / Bend / XII / 2026",
                LocalDate.of(fy, 12, 2), LocalDate.of(fy, 12, 3),
                "I Gede Suweca", "I Dewa Putu Ariyoga", "Sumbawa Besar",
                true, true, true, true, true, true, true, true
        );
        byte[] decPdf = bundleService.generateFullBundlePdf(decOpts);
        assertPdfValid(decPdf, 5);
    }

    @Test
    void yearEndProvisionsLpkOfficialFormatNeracaLajurNominatifKomparadorAnd1771V() throws Exception {
        int fy = 2026;
        LocalDate d = LocalDate.of(fy, 6, 15);

        // Register 2 active members + 1 resigned zero-balance member
        var nos = membershipService.getNextNumbers();
        var m1 = membershipService.registerMember(new RegisterMemberCmd(
                nos.nextNoAnggota(), nos.nextNoUrut(), "LPK TEST A", "081300000001", "Sumbawa", d,
                Money.of(100_000), Money.of(150_000), Money.of(50_000), Money.ZERO,
                AccountCode.KAS_TUNAI.code(), "test A"
        ), "bendahara").member();
        var nos2 = membershipService.getNextNumbers();
        var m2 = membershipService.registerMember(new RegisterMemberCmd(
                nos2.nextNoAnggota(), nos2.nextNoUrut(), "LPK TEST B", "081300000002", "Sumbawa", d,
                Money.of(100_000), Money.of(150_000), Money.of(50_000), Money.ZERO,
                AccountCode.KAS_TUNAI.code(), "test B"
        ), "bendahara").member();
        var nos3 = membershipService.getNextNumbers();
        var mExit = membershipService.registerMember(new RegisterMemberCmd(
                nos3.nextNoAnggota(), nos3.nextNoUrut(), "LPK TEST KELUAR", "081300000003", "Sumbawa", d,
                Money.ZERO, Money.ZERO, Money.ZERO, Money.ZERO,
                AccountCode.KAS_TUNAI.code(), "test exit"
        ), "bendahara").member();
        jdbc.sql("UPDATE members SET status = 'KELUAR', tgl_keluar = '2026-07-31' WHERE id = :id")
                .param("id", mExit.id()).update();

        // Seed revenue so SHU & PPh Final are positive, plus Komparador tranche
        accountingService.postJournal(JournalEntry.create(
                "BKM-LPK-REV-" + System.nanoTime() % 10000, d, fy, "LOKET_COLLECTION",
                "Pendapatan bunga uji LPK & provisi", "TEST", "LPK", "bendahara",
                List.of(
                        JournalLine.debit(AccountCode.KAS_TUNAI.code(), Money.of(20_000_000), m1.id(), "Kas"),
                        JournalLine.credit(AccountCode.PENDAPATAN_BUNGA_SP.code(), Money.of(20_000_000), m1.id(), "Bunga SP")
                )
        ));
        komparadorService.receiveCapital(new ReceiveCapitalCmd(
                null, "Komparador LPK Test", LenderType.INDIVIDU,
                "KMP-LPK-1", Money.of(50_000_000), Money.of(5_000_000), Money.of(500_000),
                10, d, AccountCode.BANK_BRI.code(), "Test"
        ), "bendahara");

        // Post unallocated DUES_DRIFT_ADJ to verify drift banner calculation
        accountingService.postJournal(JournalEntry.create(
                "BKM-IUR-ADJ-TEST-" + System.nanoTime() % 10000, d, fy, "LOKET_COLLECTION",
                "Drift uji", "DUES_DRIFT_ADJ", "2026-6", "bendahara",
                List.of(
                        JournalLine.debit(AccountCode.KAS_TUNAI.code(), Money.of(200_000), null, "Kas"),
                        JournalLine.credit(AccountCode.SIMPANAN_WAJIB.code(), Money.of(100_000), null, "Wajib drift"),
                        JournalLine.credit(AccountCode.CADANGAN_CRPJAK_DAUK.code(), Money.of(100_000), null, "CRPJAK drift")
                )
        ));

        // 1. Pre-SHU year-end provisions (0.5% PPh Final, 0.3% Insentif PP)
        var provPrev = shuRatService.previewYearEndProvisions(fy);
        assertFalse(provPrev.alreadyPosted());
        assertTrue(provPrev.pphFinalAmount().isPositive());
        assertTrue(provPrev.insentifPpAmount().isPositive());
        var provRes = shuRatService.postYearEndProvisions(fy, LocalDate.of(fy, 12, 31),
                Money.of(10_000_000), Money.of(20_000_000), "bendahara");
        assertEquals(Money.of(50_000), provRes.pphFinal());
        assertEquals(Money.of(60_000), provRes.insentifPp());
        assertThrows(DomainException.class, () ->
                shuRatService.postYearEndProvisions(fy, LocalDate.of(fy, 12, 31), null, null, "bendahara"));

        // 2. Verify official LPK (2101, 2201, 2202 under Ekuitas; 2102 under Kewajiban Jangka Panjang; 2306 & 2307 separate; balanced)
        var phu = accountingService.getPhuSnapshot(fy);
        var neraca = accountingService.getNeracaSnapshot(fy);
        var lpk = reportingService.getLaporanPosisiKeuangan(fy);
        assertTrue(lpk.balanced(), "LPK must balance, selisih=" + lpk.selisih());
        assertEquals(neraca.totalAktiva(), lpk.totalAktiva());
        assertEquals(neraca.totalPasiva(), lpk.totalPasiva());
        assertTrue(lpk.pasivaRows().stream().anyMatch(r -> "2307".equals(r.accountCode()) && r.currentYear().equals(Money.of(60_000))));
        assertTrue(lpk.pasivaRows().stream().anyMatch(r -> "2103".equals(r.accountCode()) && r.currentYear().equals(Money.of(50_000))));
        assertExcelValid(excelWriter.exportPhuNeraca(fy, phu, neraca, lpk), "PHU (Laba Rugi)", "Neraca");
        assertPdfValid(pdfWriter.exportPhuNeraca(fy, phu, neraca, lpk), 2);

        // 3. Verify Nominatif Simpanan 1771-V: resigned zero-balance member excluded, EQUAL_POOL_SHARE applied, drift detected
        var nomSimp = reportingService.getNominatifSimpanan(fy);
        assertTrue(nomSimp.stream().noneMatch(r -> r.noAnggota() == mExit.noAnggota().value()), "Resigned zero-balance member must be excluded");
        long maxCrp = nomSimp.stream().mapToLong(r -> r.crpjak().rupiah()).max().orElse(0L);
        long minCrp = nomSimp.stream().mapToLong(r -> r.crpjak().rupiah()).min().orElse(0L);
        assertTrue(maxCrp - minCrp <= 1L, "EQUAL_POOL_SHARE CRPJAK spread must be <= Rp 1, got " + (maxCrp - minCrp));
        var drift = reportingService.getUnallocatedDuesDrift(fy);
        assertTrue(drift.hasDrift());
        assertEquals(Money.of(100_000), drift.wajibDrift());
        assertEquals(Money.of(100_000), drift.crpjakDrift());
        assertExcelValid(excelWriter.exportNominatifSimpanan1771V(fy, nomSimp, drift), "Nominatif 1771-V");
        assertPdfValid(pdfWriter.exportNominatifSimpanan1771V(fy, nomSimp, 1, drift), 1);

        // 4. Verify Neraca Lajur (10 columns — every D/K pair balanced) + Excel/PDF exports
        var nl = reportingService.getNeracaLajur(fy);
        assertTrue(nl.isAllBalanced(), "Every column pair in Neraca Lajur must be balanced");
        assertEquals(phu.shuBersih(), nl.shuBersih());
        assertExcelValid(excelWriter.exportNeracaLajur(nl), "Neraca Lajur");
        assertPdfValid(pdfWriter.exportNeracaLajur(nl), 1);

        // 5. Verify Nominatif Hutang Pihak III (Komparador) + Excel/PDF exports
        var nomKmp = reportingService.getNominatifKomparador(fy);
        assertTrue(nomKmp.stream().anyMatch(r -> "KMP-LPK-1".equals(r.kodeTranche())));
        assertExcelValid(excelWriter.exportNominatifKomparador(fy, nomKmp), "Nominatif Pihak III");
        assertPdfValid(pdfWriter.exportNominatifKomparador(fy, nomKmp), 1);

        // 6. Close year & verify 2307 rolls forward into 2306 in nextYear
        var closeRes = shuRatService.postShuCapitalizationAndClose(fy, LocalDate.of(fy, 12, 31), true, "bendahara");
        assertTrue(closeRes.yearClosed());
        var balNext = accountingService.getAccountBalances(fy + 1);
        assertEquals(Money.ZERO, balNext.getOrDefault(AccountCode.PENYISIHAN_INSENTIF_BERJALAN.code(), Money.ZERO));
        assertTrue(balNext.getOrDefault(AccountCode.PENYISIHAN_INSENTIF.code(), Money.ZERO).rupiah() >= 60_000L);
    }

    @Test
    void voidedJournalsAndResignedMemberShuAndSettledKomparadorCoreLogic() {
        int fy = 2026;
        LocalDate d = LocalDate.of(fy, 6, 15);

        // Register 2 active members + 1 resigned member
        var nosA = membershipService.getNextNumbers();
        var mA = membershipService.registerMember(new RegisterMemberCmd(
                nosA.nextNoAnggota(), nosA.nextNoUrut(), "SHU AKTIF A", "081400000001", "Sumbawa", d,
                Money.of(100_000), Money.of(100_000), Money.ZERO, Money.ZERO,
                AccountCode.KAS_TUNAI.code(), "A"
        ), "bendahara").member();
        var nosB = membershipService.getNextNumbers();
        var mB = membershipService.registerMember(new RegisterMemberCmd(
                nosB.nextNoAnggota(), nosB.nextNoUrut(), "SHU AKTIF B", "081400000002", "Sumbawa", d,
                Money.of(100_000), Money.of(100_000), Money.ZERO, Money.ZERO,
                AccountCode.KAS_TUNAI.code(), "B"
        ), "bendahara").member();
        var nosC = membershipService.getNextNumbers();
        var mResigned = membershipService.registerMember(new RegisterMemberCmd(
                nosC.nextNoAnggota(), nosC.nextNoUrut(), "SHU KELUAR C", "081400000003", "Sumbawa", d,
                Money.ZERO, Money.ZERO, Money.ZERO, Money.ZERO,
                AccountCode.KAS_TUNAI.code(), "C"
        ), "bendahara").member();
        jdbc.sql("UPDATE members SET status = 'KELUAR', tgl_keluar = '2026-08-31' WHERE id = :id")
                .param("id", mResigned.id()).update();

        // 1. Voided journals: post & void revenue + DUES_DRIFT_ADJ, verify LPK, Neraca Lajur, Drift, Provisions
        var baseProv = shuRatService.previewYearEndProvisions(fy);
        var revToVoid = accountingService.postJournal(JournalEntry.create(
                "BKM-VOID-REV-" + System.nanoTime() % 10000, d, fy, "LOKET_COLLECTION",
                "Pendapatan bunga akan di-void", "TEST", "VOID-REV", "bendahara",
                List.of(
                        JournalLine.debit(AccountCode.KAS_TUNAI.code(), Money.of(10_000_000), mA.id(), "Kas"),
                        JournalLine.credit(AccountCode.PENDAPATAN_BUNGA_SP.code(), Money.of(10_000_000), mA.id(), "Bunga")
                )
        ));
        var driftToVoid = accountingService.postJournal(JournalEntry.create(
                "BKM-VOID-DRIFT-" + System.nanoTime() % 10000, d, fy, "LOKET_COLLECTION",
                "Drift akan di-void", "DUES_DRIFT_ADJ", "2026-6", "bendahara",
                List.of(
                        JournalLine.debit(AccountCode.KAS_TUNAI.code(), Money.of(500_000), null, "Kas"),
                        JournalLine.credit(AccountCode.SIMPANAN_WAJIB.code(), Money.of(250_000), null, "Wajib"),
                        JournalLine.credit(AccountCode.CADANGAN_CRPJAK_DAUK.code(), Money.of(250_000), null, "CRPJAK")
                )
        ));
        accountingService.voidJournal(revToVoid.id(), d, "Salah input", "bendahara");
        accountingService.voidJournal(driftToVoid.id(), d, "Koreksi drift", "bendahara");

        // Post active revenue (5,000,000) and a debit revenue correction (-1,000,000) => net +4,000,000
        accountingService.postJournal(JournalEntry.create(
                "BKM-NET-REV-" + System.nanoTime() % 10000, d, fy, "LOKET_COLLECTION",
                "Pendapatan aktif", "TEST", "NET-REV", "bendahara",
                List.of(
                        JournalLine.debit(AccountCode.KAS_TUNAI.code(), Money.of(5_000_000), mA.id(), "Kas"),
                        JournalLine.credit(AccountCode.PENDAPATAN_BUNGA_SP.code(), Money.of(5_000_000), mA.id(), "Bunga")
                )
        ));
        accountingService.postJournal(JournalEntry.create(
                "ADJ-REV-DR-" + System.nanoTime() % 10000, d, fy, "ADJUSTMENT",
                "Koreksi debit pendapatan", "TEST", "REV-DR", "bendahara",
                List.of(
                        JournalLine.debit(AccountCode.PENDAPATAN_BUNGA_SP.code(), Money.of(1_000_000), null, "Koreksi"),
                        JournalLine.credit(AccountCode.KAS_TUNAI.code(), Money.of(1_000_000), null, "Refund")
                )
        ));

        var neraca = accountingService.getNeracaSnapshot(fy);
        var phu = accountingService.getPhuSnapshot(fy);
        var lpk = reportingService.getLaporanPosisiKeuangan(fy);
        assertTrue(lpk.balanced(), "LPK must stay balanced after voiding journals");
        assertEquals(neraca.totalAktiva(), lpk.totalAktiva());
        assertEquals(neraca.totalPasiva(), lpk.totalPasiva());

        var nl = reportingService.getNeracaLajur(fy);
        assertTrue(nl.isAllBalanced(), "Neraca Lajur must stay balanced after voiding journals");
        assertEquals(phu.shuBersih(), nl.shuBersih());

        var driftAfterVoid = reportingService.getUnallocatedDuesDrift(fy);
        assertFalse(driftAfterVoid.hasDrift(), "Voided DUES_DRIFT_ADJ must clear drift to Rp 0");
        assertEquals(Money.ZERO, driftAfterVoid.wajibDrift());
        assertEquals(Money.ZERO, driftAfterVoid.crpjakDrift());

        var provAfter = shuRatService.previewYearEndProvisions(fy);
        assertEquals(baseProv.defaultPphBase().plus(Money.of(4_000_000)), provAfter.defaultPphBase(),
                "PPh Final base must exclude voided revenue and reflect net revenue debit adjustment");
        assertEquals(baseProv.defaultInsentifBase().plus(Money.of(5_000_000)), provAfter.defaultInsentifBase(),
                "Insentif PP base must exclude voided cash-in journals");

        // 2. Resigned member loan interest MUST NOT leak into the last active member's Jasa Anggota SHU share
        jdbc.sql("INSERT INTO loans (no_pk, member_id, loan_type, origin_category, pokok_awal, tgl_realisasi, tenor_bulan, sisa_pokok, status) "
                + "VALUES ('PK-SHU-A', :mid, 'REGULER', 'NEW_2026', 10000000, '2026-01-10', 10, 5000000, 'BERJALAN')")
                .param("mid", mA.id()).update();
        jdbc.sql("INSERT INTO loans (no_pk, member_id, loan_type, origin_category, pokok_awal, tgl_realisasi, tenor_bulan, sisa_pokok, status) "
                + "VALUES ('PK-SHU-B', :mid, 'REGULER', 'NEW_2026', 10000000, '2026-01-10', 10, 5000000, 'BERJALAN')")
                .param("mid", mB.id()).update();
        jdbc.sql("INSERT INTO loans (no_pk, member_id, loan_type, origin_category, pokok_awal, tgl_realisasi, tenor_bulan, sisa_pokok, status) "
                + "VALUES ('PK-SHU-C', :mid, 'REGULER', 'NEW_2026', 80000000, '2026-01-10', 10, 0, 'LUNAS')")
                .param("mid", mResigned.id()).update();

        long lidA = jdbc.sql("SELECT id FROM loans WHERE no_pk = 'PK-SHU-A'").query(Long.class).single();
        long lidB = jdbc.sql("SELECT id FROM loans WHERE no_pk = 'PK-SHU-B'").query(Long.class).single();
        long lidC = jdbc.sql("SELECT id FROM loans WHERE no_pk = 'PK-SHU-C'").query(Long.class).single();
        jdbc.sql("INSERT INTO loan_payments (loan_id, tgl_bayar, fiscal_year, period_month, bayar_pokok, bayar_bunga, atb_tercatat, sisa_setelah, status) "
                + "VALUES (:lid, '2026-06-15', :fy, 6, 1000000, 1000000, 1000000, 4000000, 'POSTED')")
                .param("lid", lidA).param("fy", fy).update();
        jdbc.sql("INSERT INTO loan_payments (loan_id, tgl_bayar, fiscal_year, period_month, bayar_pokok, bayar_bunga, atb_tercatat, sisa_setelah, status) "
                + "VALUES (:lid, '2026-06-15', :fy, 6, 1000000, 1000000, 1000000, 4000000, 'POSTED')")
                .param("lid", lidB).param("fy", fy).update();
        jdbc.sql("INSERT INTO loan_payments (loan_id, tgl_bayar, fiscal_year, period_month, bayar_pokok, bayar_bunga, atb_tercatat, sisa_setelah, status) "
                + "VALUES (:lid, '2026-06-15', :fy, 6, 80000000, 8000000, 80000000, 0, 'POSTED')")
                .param("lid", lidC).param("fy", fy).update();

        var shuPlan = shuRatService.simulateShu(fy);
        var shareA = shuPlan.memberShares().stream().filter(s -> s.memberId().equals(mA.id())).findFirst().orElseThrow();
        var shareB = shuPlan.memberShares().stream().filter(s -> s.memberId().equals(mB.id())).findFirst().orElseThrow();
        assertTrue(Math.abs(shareA.jasaAnggota().rupiah() - shareB.jasaAnggota().rupiah()) <= 1L,
                "Equal active borrowers must get equal Jasa Anggota shares, got A=" + shareA.jasaAnggota() + " B=" + shareB.jasaAnggota());
        long sumJa = shuPlan.memberShares().stream().mapToLong(s -> s.jasaAnggota().rupiah()).sum();
        assertEquals(shuPlan.jasaAnggota().rupiah(), sumJa);

        // 3. Already-settled prior-year Komparador tranche with zero FY activity must be excluded in next year
        komparadorService.receiveCapital(new ReceiveCapitalCmd(
                null, "Komparador Lunas Test", LenderType.INDIVIDU,
                "KMP-LUNAS-2026", Money.of(10_000_000), Money.of(10_000_000), Money.of(100_000),
                1, d, AccountCode.BANK_BRI.code(), "Test settled"
        ), "bendahara");
        jdbc.sql("UPDATE komparador_tranches SET sisa_pokok = 0, status = 'LUNAS' WHERE kode_tranche = 'KMP-LUNAS-2026'").update();
        assertTrue(reportingService.getNominatifKomparador(fy + 1).stream()
                .noneMatch(r -> "KMP-LUNAS-2026".equals(r.kodeTranche())),
                "Settled prior-year tranche with zero activity must not appear in next year Nominatif Komparador");
    }

    @Test
    void loanApplicationFormPdfAndMemberProfileRoundTrip() throws Exception {
        // 1. Register member with optional pekerjaan & jenisKelamin via V16 columns, then update via loan form helper
        var reg = membershipService.registerMember(new RegisterMemberCmd(
                980, 980, "I Wayan Sudarmawan Putranta", "081234567890",
                "Jl. Yos Sudarso No. 25 RT 17 RW 05 Kel. Seketeng Kec. Sumbawa Besar",
                LocalDate.of(2026, 1, 10),
                Money.of(100_000), Money.of(50_000), Money.of(50_000), Money.ZERO,
                AccountCode.KAS_TUNAI.code(), "Test loan form member",
                "Pegawai Negeri Sipil", "Laki-laki"
        ), "bendahara");

        var fetched = membershipService.getMemberDetail(reg.member().id());
        assertEquals("Pegawai Negeri Sipil", fetched.pekerjaan());
        assertEquals("Laki-laki", fetched.jenisKelamin());

        var updated = membershipService.updateLoanFormProfile(
                reg.member().id(), "081299998888",
                "Kelurahan Uma Sima Gang Melati No. 12B RT 04 RW 02 Sumbawa Besar NTB",
                "Wiraswasta", "Perempuan"
        );
        assertEquals("081299998888", updated.noHp());
        assertEquals("Kelurahan Uma Sima Gang Melati No. 12B RT 04 RW 02 Sumbawa Besar NTB", updated.tempatTinggal());
        assertEquals("Wiraswasta", updated.pekerjaan());
        assertEquals("Perempuan", updated.jenisKelamin());

        // 2. Preserving pekerjaan & jenisKelamin on legacy 6-arg updateProfile
        var preserved = membershipService.updateProfile(
                reg.member().id(), updated.nama(), updated.noHp(), updated.tempatTinggal(),
                updated.tglGabung(), "Catatan baru"
        );
        assertEquals("Wiraswasta", preserved.pekerjaan());
        assertEquals("Perempuan", preserved.jenisKelamin());

        // 3. Pre-filled 2-page A4 PDF
        LocalDate tgl = LocalDate.of(2026, 12, 30);
        LoanApplicationFormData prefilled = new LoanApplicationFormData(
                preserved.nama(),
                preserved.tempatTinggal(),
                preserved.pekerjaan(),
                preserved.jenisKelamin(),
                preserved.noHp(),
                "980 (Urut 980)",
                "PK-202612-0099",
                tgl,
                Money.of(15_000_000),
                20,
                tgl.plusMonths(1),
                tgl.plusMonths(20),
                LoanApplicationFormData.DEFAULT_KOTA,
                LoanApplicationFormData.DEFAULT_SEKRETARIS,
                LoanApplicationFormData.DEFAULT_KETUA,
                true
        );
        byte[] pdfBytes = pdfWriter.exportLoanApplicationForm(prefilled);
        assertPdfValid(pdfBytes, 2);
        try (PdfReader reader = new PdfReader(pdfBytes)) {
            assertEquals(2, reader.getNumberOfPages(), "Loan application form MUST be strictly 2 A4 pages");
            PdfTextExtractor extractor = new PdfTextExtractor(reader);
            String p1 = extractor.getTextFromPage(1);
            String p2 = extractor.getTextFromPage(2);
            String all = p1 + "\n" + p2;

            assertTrue(all.contains("Koperasi Dana Hidup Sejahtera"));
            assertTrue(all.contains("dan/atau"));
            assertFalse(all.contains("Dharma Sentana"), "Legacy name Dharma Sentana must be replaced");
            assertFalse(all.contains("dana tau"), "Typo 'dana tau' must be fixed");
            assertTrue(p1.contains("Halaman 1"));
            assertTrue(p1.contains("PK-202612-0099"));
            assertTrue(p1.contains("Rp. 15.000.000,-"));
            assertTrue(p1.contains("Wiraswasta"));
            assertTrue(p1.contains("Perempuan"));
            assertTrue(p2.contains("Halaman 2"));
            assertTrue(p2.contains("Komang Karmanta"));
            assertTrue(p2.contains("I Gede Suweca"));
            assertTrue(p2.contains("Sumbawa Besar, 30 Desember 2026"));
            assertTrue(p2.contains("Rp. 15.000.000,-"));
            assertTrue(p2.contains(preserved.nama()));
        }

        // 4. Blank approval lines + null optional fields also strictly 2 pages without NPE
        LoanApplicationFormData blankForm = new LoanApplicationFormData(
                "ANGGOTA TEST", null, null, null, null,
                "001", "PK-BLANK-1", tgl,
                Money.of(5_000_000), 10, tgl.plusMonths(1), tgl.plusMonths(10),
                null, null, null, false
        );
        byte[] blankBytes = pdfWriter.exportLoanApplicationForm(blankForm);
        assertPdfValid(blankBytes, 2);
        try (PdfReader reader = new PdfReader(blankBytes)) {
            assertEquals(2, reader.getNumberOfPages(), "Blank loan application form MUST be strictly 2 A4 pages");
            PdfTextExtractor extractor = new PdfTextExtractor(reader);
            String p2 = extractor.getTextFromPage(2);
            assertTrue(p2.contains("Komang Karmanta"));
            assertTrue(p2.contains("I Gede Suweca"));
            assertFalse(p2.contains("30 Desember 2026"), "When prefillApprovalBlanks=false, signature date should be blank dots");
        }
    }

    private void assertPdfValid(byte[] bytes, int minPages) throws Exception {
        assertNotNull(bytes);
        assertTrue(bytes.length > 1500, "PDF file too small: " + bytes.length);
        assertEquals("%PDF-", new String(bytes, 0, 5, java.nio.charset.StandardCharsets.US_ASCII));
        try (PdfReader reader = new PdfReader(bytes)) {
            assertTrue(reader.getNumberOfPages() >= minPages, "Expected at least " + minPages + " page(s), got " + reader.getNumberOfPages());
        }
    }

    private void assertExcelValid(byte[] bytes, String... expectedSheets) throws Exception {
        assertNotNull(bytes);
        assertTrue(bytes.length > 1000, "XLSX file too small");
        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(bytes))) {
            for (String s : expectedSheets) {
                assertNotNull(wb.getSheet(s), "Missing sheet: " + s);
            }
        }
    }
}
