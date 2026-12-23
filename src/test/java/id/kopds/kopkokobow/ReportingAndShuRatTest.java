package id.kopds.kopkokobow;

import id.kopds.kopkokobow.accounting.application.AccountingService;
import id.kopds.kopkokobow.accounting.domain.AccountCode;
import id.kopds.kopkokobow.accounting.domain.JournalEntry;
import id.kopds.kopkokobow.accounting.domain.JournalLine;
import id.kopds.kopkokobow.membership.application.MembershipService;
import id.kopds.kopkokobow.membership.application.MembershipService.RegisterMemberCmd;
import id.kopds.kopkokobow.reporting.application.ReportingQueryService;
import id.kopds.kopkokobow.reporting.application.ShuRatService;
import id.kopds.kopkokobow.reporting.domain.ShuAllocationPlan;
import id.kopds.kopkokobow.reporting.infrastructure.PoiExcelReportWriter;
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
    private AccountingService accountingService;

    @Autowired
    private MembershipService membershipService;

    @Test
    void reportsExcelExportsShuCapitalizationAndFiscalYearRollForward() throws Exception {
        int fy = 2026;
        LocalDate today = LocalDate.of(2026, 9, 10);

        // Register a fresh member & post a clear revenue journal so SHU > 0 regardless of test order
        var nos = membershipService.getNextNumbers();
        var reg = membershipService.registerMember(new RegisterMemberCmd(
                nos.nextNoAnggota(), nos.nextNoUrut(), "TEST SHU MEMBER", today,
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
