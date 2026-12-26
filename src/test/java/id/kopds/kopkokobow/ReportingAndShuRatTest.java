package id.kopds.kopkokobow;

import id.kopds.kopkokobow.accounting.application.AccountingService;
import id.kopds.kopkokobow.accounting.domain.AccountCode;
import id.kopds.kopkokobow.accounting.domain.JournalEntry;
import id.kopds.kopkokobow.accounting.domain.JournalLine;
import id.kopds.kopkokobow.membership.application.MembershipService;
import id.kopds.kopkokobow.membership.application.MembershipService.RegisterMemberCmd;
import id.kopds.kopkokobow.reporting.application.ReportingQueryService;
import id.kopds.kopkokobow.reporting.application.ShuRatService;
import id.kopds.kopkokobow.reporting.domain.BuktiPenerimaanKasReport;
import id.kopds.kopkokobow.reporting.domain.BuktiPenerimaanKasRow;
import id.kopds.kopkokobow.reporting.domain.DaftarPeminjamReport;
import id.kopds.kopkokobow.reporting.domain.DaftarPeminjamRow;
import id.kopds.kopkokobow.reporting.domain.KontrolHutangRow;
import id.kopds.kopkokobow.reporting.domain.KontrolWajibRow;
import id.kopds.kopkokobow.reporting.domain.MonthPayStatus;
import id.kopds.kopkokobow.reporting.domain.ShuAllocationPlan;
import id.kopds.kopkokobow.reporting.domain.TransactionMonitorRow;
import id.kopds.kopkokobow.reporting.infrastructure.PdfReportWriter;
import id.kopds.kopkokobow.reporting.infrastructure.PoiExcelReportWriter;
import org.springframework.jdbc.core.simple.JdbcClient;
import com.lowagie.text.pdf.PdfReader;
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
        var simpanan = reportingService.getNominatifSimpanan();
        var utang = reportingService.getNominatifUtang(fy);
        var kontrol = reportingService.getKontrolIuranMatrix(fy);
        var drill = reportingService.getAccountDrillDown(fy, AccountCode.KAS_TUNAI.code());

        assertFalse(masuk.isEmpty());
        assertFalse(simpanan.isEmpty());
        assertFalse(kontrol.isEmpty());
        assertFalse(drill.isEmpty());

        // 2. Verify all 5 Apache POI .xlsx exports are valid readable Excel files
        var phu = accountingService.getPhuSnapshot(fy);
        var neraca = accountingService.getNeracaSnapshot(fy);
        assertExcelValid(excelWriter.exportPhuNeraca(fy, phu, neraca), "PHU (Laba Rugi)", "Neraca");
        assertExcelValid(excelWriter.exportTabelaris(fy, null, true, masuk), "Tabelaris Kas Masuk");
        assertExcelValid(excelWriter.exportTabelaris(fy, null, false, keluar), "Tabelaris Kas Keluar");
        assertExcelValid(excelWriter.exportNominatifSimpanan1771V(fy, simpanan), "Nominatif 1771-V");
        assertExcelValid(excelWriter.exportNominatifUtang(fy, utang), "Nominatif Utang");
        assertExcelValid(excelWriter.exportKontrolIuran12Bulan(fy, kontrol), "Kontrol Iuran 12 Bln");

        // 3. Simulate & post non-cash SHU capitalization + close 2026 -> open 2027
        ShuAllocationPlan plan = shuRatService.simulateShu(fy);
        assertTrue(plan.shuBersih().isPositive());
        assertEquals(plan.shuBersih(), plan.totalAllocated());

        // 2b. Verify all 6 OpenPDF server-side .pdf exports are valid multi-page-capable PDFs
        assertPdfValid(pdfWriter.exportPhuNeraca(fy, phu, neraca), 2);
        assertPdfValid(pdfWriter.exportTabelaris(fy, null, true, masuk), 1);
        assertPdfValid(pdfWriter.exportTabelaris(fy, null, false, keluar), 1);
        assertPdfValid(pdfWriter.exportNominatifSimpanan1771V(fy, simpanan), 1);
        assertPdfValid(pdfWriter.exportNominatifUtang(fy, utang), 1);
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
        assertExcelValid(excelWriter.exportBuktiPenerimaanKas(bpkReport), "Bukti Penerimaan Kas");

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
        assertExcelValid(excelWriter.exportDaftarPeminjam(dpRep1), "Daftar Peminjam");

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

        // Exports: PDF & Excel
        assertPdfValid(pdfWriter.exportKontrolWajib(fy, 4, "Semua", wajibRows), 1);
        assertPdfValid(pdfWriter.exportKontrolHutang(fy, 4, "Semua", hutangRows), 1);
        assertPdfValid(pdfWriter.exportTransactionMonitor(fy, "Semua", page.items()), 1);

        assertExcelValid(excelWriter.exportKontrolWajib(fy, 4, wajibRows), "Kontrol Simpanan Wajib");
        assertExcelValid(excelWriter.exportKontrolHutang(fy, 4, hutangRows), "Kontrol Hutang Pinjaman");
        assertExcelValid(excelWriter.exportTransactionMonitor(fy, "Semua", page.items()), "Monitor Transaksi");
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
