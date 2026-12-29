package id.kopds.kopkokobow.reporting.domain;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Pure domain allocator that converts cash-receipt dues payments (where a single
 * Excel/cash cell may hold a multi-month lump-sum "rapel" or new-member equalization)
 * into per-period-month coverage slots while preserving each payment's original
 * {@code paidDate} and {@code journalId}.
 */
public final class DuesCoverageAllocator {

    public static final long DEFAULT_MONTHLY_RATE = 15_000L;

    private DuesCoverageAllocator() {
    }

    public record CashDuesPayment(
            int cashMonth,
            long wajibAmount,
            long daukAmount,
            String paidDate,
            Long journalId
    ) {}

    public record AllocatedDuesSlot(
            int periodMonth,
            long wajibAmount,
            long daukAmount,
            String paidDate,
            Long journalId
    ) {}

    public static List<AllocatedDuesSlot> allocateForMember(
            List<CashDuesPayment> payments,
            long monthlyWajibRate,
            long monthlyDaukRate
    ) {
        if (payments == null || payments.isEmpty()) {
            return List.of();
        }

        long safeWajibRate = monthlyWajibRate > 0 ? monthlyWajibRate : DEFAULT_MONTHLY_RATE;
        long safeDaukRate = monthlyDaukRate > 0 ? monthlyDaukRate : DEFAULT_MONTHLY_RATE;

        List<CashDuesPayment> sorted = new ArrayList<>(payments);
        sorted.sort(Comparator
                .comparingInt(CashDuesPayment::cashMonth)
                .thenComparing(CashDuesPayment::paidDate, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(CashDuesPayment::journalId, Comparator.nullsLast(Comparator.naturalOrder())));

        boolean hasLumpSum = false;
        for (CashDuesPayment p : sorted) {
            if (p.wajibAmount() > safeWajibRate || p.daukAmount() > safeDaukRate) {
                hasLumpSum = true;
                break;
            }
        }

        // Rule 1: Strictly regular monthly payers keep their exact cash months so genuine gaps remain visible.
        if (!hasLumpSum) {
            List<AllocatedDuesSlot> regular = new ArrayList<>(sorted.size());
            for (CashDuesPayment p : sorted) {
                if (p.wajibAmount() <= 0 && p.daukAmount() <= 0) {
                    continue;
                }
                int pm = Math.max(1, Math.min(12, p.cashMonth()));
                regular.add(new AllocatedDuesSlot(pm, p.wajibAmount(), p.daukAmount(), p.paidDate(), p.journalId()));
            }
            return regular;
        }

        // Rule 2: Rapel / lump-sum payers are allocated sequentially from January (month 1) forward.
        List<AllocatedDuesSlot> out = new ArrayList<>();
        int nextFreeMonth = 1;
        for (CashDuesPayment p : sorted) {
            long totalW = Math.max(0L, p.wajibAmount());
            long totalD = Math.max(0L, p.daukAmount());
            if (totalW <= 0 && totalD <= 0) {
                continue;
            }

            int remainingSlots = 12 - nextFreeMonth + 1;
            if (remainingSlots <= 0) {
                out.add(new AllocatedDuesSlot(12, totalW, totalD, p.paidDate(), p.journalId()));
                continue;
            }

            long rawMonths = totalW > 0 ? (totalW / safeWajibRate) : (totalD / safeDaukRate);
            int monthsCovered = (int) Math.max(1L, Math.min(remainingSlots, rawMonths));
            int startM = nextFreeMonth;
            int endM = nextFreeMonth + monthsCovered - 1;
            int surplusMonth = (p.cashMonth() >= startM && p.cashMonth() <= endM) ? p.cashMonth() : endM;

            long[] slotW = new long[monthsCovered];
            long[] slotD = new long[monthsCovered];
            long remW = totalW;
            long remD = totalD;

            // Regular months get up to the monthly rate; surplus/equalization remainder lands in surplusMonth.
            for (int m = startM; m <= endM; m++) {
                if (m == surplusMonth) {
                    continue;
                }
                int idx = m - startM;
                slotW[idx] = Math.min(remW, safeWajibRate);
                remW -= slotW[idx];
                slotD[idx] = Math.min(remD, safeDaukRate);
                remD -= slotD[idx];
            }
            int surplusIdx = surplusMonth - startM;
            slotW[surplusIdx] = remW;
            slotD[surplusIdx] = remD;

            for (int m = startM; m <= endM; m++) {
                int idx = m - startM;
                out.add(new AllocatedDuesSlot(m, slotW[idx], slotD[idx], p.paidDate(), p.journalId()));
            }
            nextFreeMonth += monthsCovered;
        }
        return out;
    }
}
