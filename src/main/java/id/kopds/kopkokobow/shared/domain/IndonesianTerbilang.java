package id.kopds.kopkokobow.shared.domain;

/**
 * Pure Java Indonesian Rupiah-to-words converter ("Terbilang").
 */
public final class IndonesianTerbilang {

    private static final String[] UNITS = {
            "", "Satu", "Dua", "Tiga", "Empat", "Lima",
            "Enam", "Tujuh", "Delapan", "Sembilan", "Sepuluh", "Sebelas"
    };

    private IndonesianTerbilang() {}

    public static String toRupiahWords(Money amount) {
        return toRupiahWords(amount == null ? 0L : amount.rupiah());
    }

    public static String toRupiahWords(long rupiah) {
        if (rupiah == 0L) {
            return "Nol Rupiah";
        }
        String prefix = rupiah < 0L ? "Minus " : "";
        long abs = Math.abs(rupiah);
        return (prefix + convert(abs).trim() + " Rupiah").replaceAll("\\s+", " ");
    }

    public static String toWords(long n) {
        if (n == 0L) {
            return "Nol";
        }
        String prefix = n < 0L ? "Minus " : "";
        long abs = Math.abs(n);
        return (prefix + convert(abs).trim()).replaceAll("\\s+", " ");
    }

    public static String toPercentWords(double pct) {
        double rounded = Math.round(pct * 100.0) / 100.0;
        String prefix = rounded < 0 ? "minus " : "";
        double abs = Math.abs(rounded);
        long whole = (long) Math.floor(abs + 1e-9);
        long fracCents = Math.round((abs - whole) * 100.0);
        if (fracCents <= 0L) {
            return prefix + toWords(whole).toLowerCase(java.util.Locale.ROOT) + " persen";
        }
        String fracDigits = String.format(java.util.Locale.ROOT, "%02d", fracCents);
        while (fracDigits.endsWith("0")) {
            fracDigits = fracDigits.substring(0, fracDigits.length() - 1);
        }
        StringBuilder sb = new StringBuilder();
        sb.append(prefix).append(toWords(whole).toLowerCase(java.util.Locale.ROOT)).append(" koma");
        for (int i = 0; i < fracDigits.length(); i++) {
            int digit = fracDigits.charAt(i) - '0';
            sb.append(' ').append(digit == 0 ? "nol" : UNITS[digit].toLowerCase(java.util.Locale.ROOT));
        }
        sb.append(" persen");
        return sb.toString();
    }

    private static String convert(long n) {
        if (n < 12) return UNITS[(int) n];
        if (n < 20) return convert(n - 10) + " Belas";
        if (n < 100) return join(convert(n / 10) + " Puluh", convert(n % 10));
        if (n < 200) return join("Seratus", convert(n - 100));
        if (n < 1_000) return join(convert(n / 100) + " Ratus", convert(n % 100));
        if (n < 2_000) return join("Seribu", convert(n - 1_000));
        if (n < 1_000_000) return join(convert(n / 1_000) + " Ribu", convert(n % 1_000));
        if (n < 1_000_000_000) return join(convert(n / 1_000_000) + " Juta", convert(n % 1_000_000));
        if (n < 1_000_000_000_000L) return join(convert(n / 1_000_000_000) + " Miliar", convert(n % 1_000_000_000));
        return join(convert(n / 1_000_000_000_000L) + " Triliun", convert(n % 1_000_000_000_000L));
    }

    private static String join(String a, String b) {
        if (b == null || b.isBlank()) return a;
        return a + " " + b;
    }
}
