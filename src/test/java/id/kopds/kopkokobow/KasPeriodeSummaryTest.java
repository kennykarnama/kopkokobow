package id.kopds.kopkokobow;

import id.kopds.kopkokobow.accounting.application.AccountingService;
import id.kopds.kopkokobow.accounting.domain.AccountCode;
import id.kopds.kopkokobow.accounting.domain.JournalEntry;
import id.kopds.kopkokobow.accounting.domain.JournalLine;
import id.kopds.kopkokobow.reporting.application.ReportingQueryService;
import id.kopds.kopkokobow.reporting.domain.KasPeriodeSummary;
import id.kopds.kopkokobow.reporting.domain.TabelarisRow;
import id.kopds.kopkokobow.shared.domain.Money;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
class KasPeriodeSummaryTest {

    @Autowired
    private AccountingService accountingService;

    @Autowired
    private ReportingQueryService reportingService;

    @Test
    void periodTotalsMatchTabelarisSupportDateRangeAndFullYear() {
        int fy = 2026;
        // Post one inflow on Oct 5 and one outflow on Oct 12
        accountingService.postJournal(JournalEntry.create(
                "BKM-KP-1",
                LocalDate.of(fy, 10, 5),
                fy,
                "LOKET_COLLECTION",
                "Test Masuk Okt 5",
                "TEST",
                "KP1",
                "bendahara",
                List.of(
                        JournalLine.debit(AccountCode.KAS_TUNAI.code(), Money.of(350_000), null, "Kas Masuk"),
                        JournalLine.credit(AccountCode.SIMPANAN_WAJIB.code(), Money.of(350_000), null, "Simpanan Wajib")
                )
        ));
        accountingService.postJournal(JournalEntry.create(
                "BKK-KP-1",
                LocalDate.of(fy, 10, 12),
                fy,
                "EXPENSE",
                "Test Keluar Okt 12",
                "TEST",
                "KP2",
                "bendahara",
                List.of(
                        JournalLine.debit(AccountCode.BEBAN_BO_BU.code(), Money.of(120_000), null, "BO & BU"),
                        JournalLine.credit(AccountCode.KAS_TUNAI.code(), Money.of(120_000), null, "Kas Keluar")
                )
        ));

        // 1. Monthly summary matches Tabelaris Kas Masuk & Keluar exactly
        KasPeriodeSummary oct = reportingService.getKasPeriodeSummary(fy, 10, null, null);
        long tabMasuk = reportingService.getTabelarisKasMasuk(fy, 10).stream()
                .filter(TabelarisRow::isMonetary)
                .mapToLong(r -> r.cashAmount().rupiah()).sum();
        long tabKeluar = reportingService.getTabelarisKasKeluar(fy, 10).stream()
                .filter(TabelarisRow::isMonetary)
                .mapToLong(r -> r.cashAmount().rupiah()).sum();
        assertEquals(Money.of(tabMasuk), oct.totalPenerimaan());
        assertEquals(Money.of(tabKeluar), oct.totalPengeluaran());
        assertEquals(Money.of(tabMasuk - tabKeluar), oct.selisihBersih());
        assertNotNull(oct.bkmTotalPembayaran());

        // 2. Date range filtering strictly isolates Oct 1..Oct 8 (includes Okt 5, excludes Okt 12)
        KasPeriodeSummary range = reportingService.getKasPeriodeSummary(
                fy, null, LocalDate.of(fy, 10, 1), LocalDate.of(fy, 10, 8)
        );
        assertEquals(Money.of(350_000), range.totalPenerimaan());
        assertEquals(Money.ZERO, range.totalPengeluaran());
        assertEquals(1, range.masukTxCount());
        assertEquals(0, range.keluarTxCount());
        assertNull(range.bkmTotalPembayaran());

        // 3. Full year and 12-month helper consistency
        KasPeriodeSummary fullYear = reportingService.getKasPeriodeSummary(fy, null, null, null);
        List<KasPeriodeSummary> yearly = reportingService.getKasPeriodeYearlySummaries(fy);
        assertEquals(12, yearly.size());
        long sumMonthlyIn = yearly.stream().mapToLong(s -> s.totalPenerimaan().rupiah()).sum();
        long sumMonthlyOut = yearly.stream().mapToLong(s -> s.totalPengeluaran().rupiah()).sum();
        assertEquals(Money.of(sumMonthlyIn), fullYear.totalPenerimaan());
        assertEquals(Money.of(sumMonthlyOut), fullYear.totalPengeluaran());
    }
}
