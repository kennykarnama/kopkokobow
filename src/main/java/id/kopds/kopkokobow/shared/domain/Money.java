package id.kopds.kopkokobow.shared.domain;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;

/**
 * Immutable exact-rupiah Value Object (zero floating-point drift).
 */
public record Money(long rupiah) implements Comparable<Money> {

    public static final Money ZERO = new Money(0L);

    private static final DecimalFormatSymbols ID_SYMBOLS = createSymbols();

    private static DecimalFormatSymbols createSymbols() {
        DecimalFormatSymbols symbols = new DecimalFormatSymbols(Locale.forLanguageTag("id-ID"));
        symbols.setGroupingSeparator('.');
        symbols.setDecimalSeparator(',');
        return symbols;
    }

    public static Money of(long rupiah) {
        return new Money(rupiah);
    }

    public Money plus(Money other) {
        return new Money(Math.addExact(this.rupiah, other.rupiah));
    }

    public Money minus(Money other) {
        return new Money(Math.subtractExact(this.rupiah, other.rupiah));
    }

    public Money multiply(long factor) {
        return new Money(Math.multiplyExact(this.rupiah, factor));
    }

    public Money percent(double pct) {
        return new Money(Math.round(this.rupiah * (pct / 100.0)));
    }

    public Money negate() {
        return new Money(Math.negateExact(this.rupiah));
    }

    public Money abs() {
        return new Money(Math.abs(this.rupiah));
    }

    public boolean isZero() {
        return this.rupiah == 0L;
    }

    public boolean isPositive() {
        return this.rupiah > 0L;
    }

    public boolean isNegative() {
        return this.rupiah < 0L;
    }

    public String formatRupiah() {
        DecimalFormat df = new DecimalFormat("#,##0", ID_SYMBOLS);
        if (rupiah < 0) {
            return "-Rp " + df.format(Math.abs(rupiah));
        }
        return "Rp " + df.format(rupiah);
    }

    public String formatPlain() {
        DecimalFormat df = new DecimalFormat("#,##0", ID_SYMBOLS);
        return df.format(rupiah);
    }

    @Override
    public int compareTo(Money other) {
        return Long.compare(this.rupiah, other.rupiah);
    }

    @Override
    public String toString() {
        return formatRupiah();
    }
}
