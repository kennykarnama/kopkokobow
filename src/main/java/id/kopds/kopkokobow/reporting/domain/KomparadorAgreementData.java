package id.kopds.kopkokobow.reporting.domain;

import id.kopds.kopkokobow.funding.domain.TrancheScheduleRow;
import id.kopds.kopkokobow.shared.domain.Money;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Data payload for the official A4 Surat Perjanjian Pinjaman Tambahan Modal (Pihak Ketiga / Komparador).
 */
public record KomparadorAgreementData(
        String noSurat,
        String namaKetua,
        String namaBendahara,
        String namaPemodal,
        String alamatPemodal,
        Money pokokPinjaman,
        double bungaPersen,
        int tenorBulan,
        Money cicilanPokokBulanan,
        Money bungaBulanan,
        LocalDate tglMulaiBayar,
        LocalDate tglSelesaiBayar,
        String kotaTtd,
        LocalDate tglPerjanjian,
        boolean includeScheduleAttachment,
        List<TrancheScheduleRow> scheduleRows
) {
    public static final String DEFAULT_KETUA = "I Gede Suweca";
    public static final String DEFAULT_BENDAHARA = "I Dewa Putu Ariyoga";
    public static final String DEFAULT_KOTA = "Sumbawa Besar";

    private static final String[] ROMAN_MONTHS = {
            "I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X", "XI", "XII"
    };

    public static String defaultNoSurat(Long trancheId, LocalDate date) {
        LocalDate d = date == null ? LocalDate.now() : date;
        long seq = (trancheId == null || trancheId <= 0) ? 1L : trancheId;
        String roman = ROMAN_MONTHS[d.getMonthValue() - 1];
        return String.format("%02d/%s/KSP.DHS/Bend/%d", seq, roman, d.getYear());
    }

    public static double computeDefaultBungaPersen(Money pokokAwal, Money bungaBulanan) {
        if (pokokAwal == null || !pokokAwal.isPositive() || bungaBulanan == null || !bungaBulanan.isPositive()) {
            return 0.0;
        }
        double pct = (bungaBulanan.rupiah() * 100.0) / pokokAwal.rupiah();
        return Math.round(pct * 100.0) / 100.0;
    }

    public static List<TrancheScheduleRow> buildFullAgreementSchedule(
            Money pokokAwal,
            Money cicilanPokokBulanan,
            Money bungaBulanan,
            int tenorBulan,
            LocalDate tglMulaiBayar
    ) {
        if (tenorBulan <= 0 || tglMulaiBayar == null) {
            return List.of();
        }
        boolean trackSisa = pokokAwal != null && pokokAwal.isPositive();
        long sisa = trackSisa ? pokokAwal.rupiah() : 0L;
        long cicilan = cicilanPokokBulanan == null ? 0L : Math.max(0L, cicilanPokokBulanan.rupiah());
        Money bunga = bungaBulanan == null ? Money.ZERO : bungaBulanan;

        List<TrancheScheduleRow> rows = new ArrayList<>(tenorBulan);
        for (int i = 1; i <= tenorBulan; i++) {
            LocalDate jatuhTempo = tglMulaiBayar.plusMonths(i - 1L);
            boolean isLast = (i == tenorBulan);
            long payPokok;
            if (trackSisa) {
                payPokok = isLast ? sisa : Math.min(cicilan, sisa);
                sisa = Math.max(0L, sisa - payPokok);
            } else {
                payPokok = cicilan;
            }
            Money pokokMoney = Money.of(payPokok);
            rows.add(new TrancheScheduleRow(
                    i,
                    jatuhTempo,
                    pokokMoney,
                    bunga,
                    pokokMoney.plus(bunga),
                    trackSisa ? Money.of(sisa) : Money.ZERO,
                    isLast ? "Pelunasan Terakhir" : "Angsuran Rutin"
            ));
        }
        return rows;
    }
}
