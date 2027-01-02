package id.kopds.kopkokobow.reporting.domain;

import id.kopds.kopkokobow.shared.domain.Money;

import java.time.LocalDate;
import java.util.List;

public record KasPeriodeSummary(
        int fiscalYear,
        Integer periodMonth,
        LocalDate fromDate,
        LocalDate toDate,
        String periodLabel,
        Money totalPenerimaan,
        Money totalPengeluaran,
        int masukTxCount,
        int keluarTxCount,
        List<CategoryLine> masukBreakdown,
        List<CategoryLine> keluarBreakdown,
        Money bkmTotalPembayaran,
        int daftarPeminjamCount,
        Money daftarPeminjamTotal
) {
    public Money selisihBersih() {
        return (totalPenerimaan == null ? Money.ZERO : totalPenerimaan)
                .minus(totalPengeluaran == null ? Money.ZERO : totalPengeluaran);
    }

    public record CategoryLine(String accountCode, String label, Money amount) {}
}
