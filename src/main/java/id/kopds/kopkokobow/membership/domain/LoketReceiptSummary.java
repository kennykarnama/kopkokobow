package id.kopds.kopkokobow.membership.domain;

import id.kopds.kopkokobow.shared.domain.Money;

import java.time.LocalDate;
import java.util.List;

public record LoketReceiptSummary(
        Long journalId,
        String voucherNo,
        LocalDate payDate,
        int memberNoAnggota,
        String memberName,
        String cashAccountCode,
        List<Integer> paidMonths,
        Money totalWajib,
        Money totalDauk,
        Money simpananSukarela,
        Money totalPokokPinjaman,
        Money totalBungaPinjaman,
        Money grandTotal,
        String status
) {
    public String formattedMonths() {
        if (paidMonths == null || paidMonths.isEmpty()) return "-";
        return paidMonths.stream()
                .sorted()
                .map(m -> DuesMonthStatus.unpaid(m).shortLabel())
                .reduce((a, b) -> a + ", " + b)
                .orElse("-");
    }
}
