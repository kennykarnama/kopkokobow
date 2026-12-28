package id.kopds.kopkokobow.reporting.domain;

import java.time.LocalDate;
import java.util.List;

public record BuktiPenerimaanKasReport(
        String noBukti,
        int fiscalYear,
        int month,
        LocalDate tglPembayaran,
        LocalDate tglPembukuan,
        String catatanTambahan,
        boolean blankFormMode,
        List<BuktiPenerimaanKasRow> rows
) {
    private static final String[] ROMAN = {"", "I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X", "XI", "XII"};

    public static String romanMonth(int month) {
        return (month >= 1 && month <= 12) ? ROMAN[month] : String.valueOf(month);
    }
}
