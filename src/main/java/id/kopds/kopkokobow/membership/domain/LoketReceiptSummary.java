package id.kopds.kopkokobow.membership.domain;

import id.kopds.kopkokobow.shared.domain.Money;

import java.time.LocalDate;
import java.util.ArrayList;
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
        List<Integer> sorted = paidMonths.stream()
                .filter(m -> m != null && m >= 1 && m <= 12)
                .distinct()
                .sorted()
                .toList();
        if (sorted.isEmpty()) return "-";

        List<String> parts = new ArrayList<>();
        int i = 0;
        boolean singleLongRun = false;
        while (i < sorted.size()) {
            int start = sorted.get(i);
            int end = start;
            while (i + 1 < sorted.size() && sorted.get(i + 1) == end + 1) {
                i++;
                end = sorted.get(i);
            }
            int len = end - start + 1;
            if (len >= 3) {
                parts.add(DuesMonthStatus.unpaid(start).shortLabel() + "-" + DuesMonthStatus.unpaid(end).shortLabel());
                if (len == sorted.size()) {
                    singleLongRun = true;
                }
            } else {
                for (int m = start; m <= end; m++) {
                    parts.add(DuesMonthStatus.unpaid(m).shortLabel());
                }
            }
            i++;
        }
        String joined = String.join(", ", parts);
        return singleLongRun ? joined + " (" + sorted.size() + " bln)" : joined;
    }
}
