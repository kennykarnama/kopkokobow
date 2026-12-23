package id.kopds.kopkokobow.membership.domain;

import id.kopds.kopkokobow.shared.domain.DomainException;
import id.kopds.kopkokobow.shared.domain.Money;

public record SavingsSnapshot(
        Money simpananPokok,
        Money simpananWajib,
        Money swk,
        Money simpananSukarela,
        Money crpjakDauk
) {
    public static final SavingsSnapshot ZERO = new SavingsSnapshot(
            Money.ZERO, Money.ZERO, Money.ZERO, Money.ZERO, Money.ZERO
    );

    public SavingsSnapshot {
        if (simpananPokok == null) simpananPokok = Money.ZERO;
        if (simpananWajib == null) simpananWajib = Money.ZERO;
        if (swk == null) swk = Money.ZERO;
        if (simpananSukarela == null) simpananSukarela = Money.ZERO;
        if (crpjakDauk == null) crpjakDauk = Money.ZERO;
    }

    public Money totalAll() {
        return simpananPokok.plus(simpananWajib).plus(swk).plus(simpananSukarela).plus(crpjakDauk);
    }

    public Money totalCoreSavings() {
        return simpananPokok.plus(simpananWajib).plus(swk).plus(simpananSukarela);
    }

    public Money totalRefundable(boolean includeCrpjak) {
        return includeCrpjak ? totalAll() : totalCoreSavings();
    }

    public void validateSukarelaWithdrawal(Money amount, Money minRemaining) {
        if (amount == null || !amount.isPositive()) {
            throw new DomainException("Nominal penarikan harus lebih besar dari Rp 0.");
        }
        Money remaining = simpananSukarela.minus(amount);
        if (remaining.compareTo(minRemaining) < 0) {
            throw new DomainException(
                    "Penarikan ditolak: Saldo Simpanan Sukarela saat ini (" + simpananSukarela.formatRupiah()
                            + ") dikurangi penarikan (" + amount.formatRupiah()
                            + ") berada di bawah batas saldo mengendap minimum (" + minRemaining.formatRupiah() + ")."
            );
        }
    }
}
