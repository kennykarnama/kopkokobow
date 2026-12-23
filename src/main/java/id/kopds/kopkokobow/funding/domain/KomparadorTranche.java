package id.kopds.kopkokobow.funding.domain;

import id.kopds.kopkokobow.shared.domain.Money;

import java.time.LocalDate;

public record KomparadorTranche(
        Long id,
        Long lenderId,
        String lenderNama,
        LenderType lenderJenis,
        String kodeTranche,
        Money pokokAwal,
        Money cicilanPokokBulanan,
        Money bungaBulanan,
        int angsuranKe,
        Money sisaPokok,
        int tenorBulan,
        LocalDate tglMulai,
        TrancheStatus status
) {
    /**
     * Returns true when this tranche tracks remaining principal balance
     * (new tranches received via app or historical tranches updated with opening balance).
     */
    public boolean hasTrackedPrincipal() {
        return (pokokAwal != null && pokokAwal.isPositive())
                || (sisaPokok != null && sisaPokok.isPositive());
    }

    public int nextInstallmentNumber() {
        return angsuranKe + 1;
    }

    public int effectiveTenor() {
        if (tenorBulan > 0) {
            return tenorBulan;
        }
        if (pokokAwal != null && pokokAwal.isPositive()
                && cicilanPokokBulanan != null && cicilanPokokBulanan.isPositive()) {
            return (int) Math.ceil((double) pokokAwal.rupiah() / cicilanPokokBulanan.rupiah());
        }
        return 0;
    }

    /**
     * Returns remaining installment count, or -1 if unknown (historical tranche with no tenor/sisa).
     */
    public int remainingInstallments() {
        if (status == TrancheStatus.LUNAS) {
            return 0;
        }
        int eff = effectiveTenor();
        if (eff > 0) {
            return Math.max(0, eff - angsuranKe);
        }
        if (sisaPokok != null && sisaPokok.isPositive()
                && cicilanPokokBulanan != null && cicilanPokokBulanan.isPositive()) {
            return (int) Math.ceil((double) sisaPokok.rupiah() / cicilanPokokBulanan.rupiah());
        }
        return -1;
    }

    public LocalDate estimatedFinishDate(LocalDate referenceDate) {
        if (status == TrancheStatus.LUNAS) {
            return null;
        }
        int rem = remainingInstallments();
        if (rem <= 0) {
            return null;
        }
        if (tglMulai != null && angsuranKe == 0 && effectiveTenor() > 0) {
            return tglMulai.plusMonths(effectiveTenor());
        }
        LocalDate base = referenceDate == null ? LocalDate.now() : referenceDate;
        return base.plusMonths(rem);
    }

    public String formattedProgress() {
        int eff = effectiveTenor();
        return eff > 0 ? angsuranKe + " / " + eff + "X" : angsuranKe + "X";
    }
}
