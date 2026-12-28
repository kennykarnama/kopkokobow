package id.kopds.kopkokobow.membership.domain;

import id.kopds.kopkokobow.shared.domain.Money;

import java.time.LocalDate;

public record ActiveLoanItem(
        Long loanId,
        String noPk,
        String loanType,
        Money pokokAwal,
        LocalDate tglRealisasi,
        int tenorBulan,
        double sukuBungaPersen,
        Money atbBulanan,
        Money sisaPokok,
        String status
) {
    public Money monthlyInterest(String metodeBunga) {
        if ("MENURUN".equalsIgnoreCase(metodeBunga)) {
            return sisaPokok.percent(sukuBungaPersen);
        }
        return pokokAwal.percent(sukuBungaPersen);
    }

    public Money scheduledPrincipal() {
        if (sisaPokok.compareTo(atbBulanan) < 0) {
            return sisaPokok;
        }
        return atbBulanan.isPositive() ? atbBulanan : sisaPokok;
    }

    public Money suggestedAtb(Money bayarPokok, Money bayarBunga, String metodeBunga) {
        if (bayarPokok == null || !bayarPokok.isPositive() || bayarBunga == null || !bayarBunga.isPositive()) {
            return Money.ZERO;
        }
        Money monthlyBunga = monthlyInterest(metodeBunga);
        Money unitAtb = scheduledPrincipal();
        if (monthlyBunga.isPositive()) {
            long months = Math.max(1L, Math.round((double) bayarBunga.rupiah() / monthlyBunga.rupiah()));
            return Money.of(Math.min(bayarPokok.rupiah(), months * unitAtb.rupiah()));
        }
        return Money.of(Math.min(bayarPokok.rupiah(), unitAtb.rupiah()));
    }
}
