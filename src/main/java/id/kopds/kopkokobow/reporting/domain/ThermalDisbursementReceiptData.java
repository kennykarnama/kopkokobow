package id.kopds.kopkokobow.reporting.domain;

import id.kopds.kopkokobow.shared.domain.IndonesianTerbilang;
import id.kopds.kopkokobow.shared.domain.Money;

import java.time.LocalDate;

/**
 * Official MODEL: KK thermal receipt ("Bukti Pengeluaran Uang Kas")
 * for 80mm thermal printers (Iware XH-80UL) and 80mm PDF export.
 */
public record ThermalDisbursementReceiptData(
        String noSurat,
        String noPk,
        LocalDate tglPembayaran,
        LocalDate tglPembukuan,
        int noAnggota,
        String namaAnggota,
        Money pokokPinjaman,
        int tenorBulan,
        String mulaiDiangsurBulan,
        Money angsuranPokok,
        double bungaPersen,
        Money bungaBulanan,
        String kotaTtd,
        String namaKetua,
        String namaBendahara
) {
    private static final String[] ROMAN_MONTHS = {
            "I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X", "XI", "XII"
    };

    private static final String[] INDONESIAN_MONTHS = {
            "Januari", "Februari", "Maret", "April", "Mei", "Juni",
            "Juli", "Agustus", "September", "Oktober", "November", "Desember"
    };

    public Money totalAngsuranBulanan() {
        return safe(angsuranPokok).plus(safe(bungaBulanan));
    }

    public String terbilang() {
        return IndonesianTerbilang.toRupiahWords(safe(pokokPinjaman));
    }

    public static String formatDefaultNoSurat(String noPk, LocalDate tgl) {
        LocalDate d = tgl == null ? LocalDate.now() : tgl;
        String seq = "-";
        if (noPk != null && !noPk.isBlank()) {
            String trimmed = noPk.trim();
            int idx = trimmed.lastIndexOf('-');
            if (idx >= 0 && idx < trimmed.length() - 1) {
                String tail = trimmed.substring(idx + 1).trim();
                seq = tail.matches("\\d+") ? tail : trimmed;
            } else {
                seq = trimmed;
            }
        }
        String roman = ROMAN_MONTHS[d.getMonthValue() - 1];
        return seq + " / BEND. / " + roman + " / " + d.getYear();
    }

    public static String formatMulaiDiangsurBulan(LocalDate tglRealisasi) {
        if (tglRealisasi == null) {
            return "-";
        }
        LocalDate next = tglRealisasi.plusMonths(1);
        return INDONESIAN_MONTHS[next.getMonthValue() - 1] + " " + next.getYear();
    }

    public static String formatIndonesianDate(LocalDate date) {
        if (date == null) {
            return "-";
        }
        return String.format("%02d %s %d",
                date.getDayOfMonth(),
                INDONESIAN_MONTHS[date.getMonthValue() - 1],
                date.getYear());
    }

    public static String formatPercentPlain(double pct) {
        if (pct <= 0.0001) {
            return "0";
        }
        double rounded = Math.round(pct * 100.0) / 100.0;
        if (Math.abs(rounded - Math.rint(rounded)) < 0.001) {
            return String.valueOf((int) Math.rint(rounded));
        }
        return String.valueOf(rounded).replace('.', ',');
    }

    private static Money safe(Money m) {
        return m == null ? Money.ZERO : m;
    }
}
