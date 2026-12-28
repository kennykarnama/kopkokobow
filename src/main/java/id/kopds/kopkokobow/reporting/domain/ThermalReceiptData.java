package id.kopds.kopkokobow.reporting.domain;

import id.kopds.kopkokobow.shared.domain.IndonesianTerbilang;
import id.kopds.kopkokobow.shared.domain.Money;

import java.time.LocalDate;

/**
 * Unified 11-item MODEL: KM thermal receipt ("Bukti Penerimaan Uang Kas")
 * for 80mm thermal printers (Iware XH-80UL).
 */
public record ThermalReceiptData(
        String voucherNo,
        LocalDate tglPembayaran,
        LocalDate tglPembukuan,
        int noAnggota,
        String namaAnggota,
        String metodeBayar,
        boolean hasLoanInfo,
        LocalDate tglRealisasiPinjaman,
        Money pokokPinjaman,
        Integer tenorBulan,
        Money simpananPokok,        // 1
        Money simpananWajib,        // 2
        Money apjak,                // 3
        Money angsuranPokok,        // 4
        Money angsuranBunga,        // 5
        Money potonganAdm,          // 6
        double admPersen,
        Money potonganSwk,          // 7
        double swkPersen,
        Money potonganAsuransi,     // 8
        double asuransiPersen,
        Money simpananSukarela,     // 9
        String angsuranKeText,      // 10
        String sisaAngsuranText,    // 11
        String keteranganBulan,
        String namaBendahara
) {
    public Money totalDiterima() {
        return safe(simpananPokok)
                .plus(safe(simpananWajib))
                .plus(safe(apjak))
                .plus(safe(angsuranPokok))
                .plus(safe(angsuranBunga))
                .plus(safe(potonganAdm))
                .plus(safe(potonganSwk))
                .plus(safe(potonganAsuransi))
                .plus(safe(simpananSukarela));
    }

    public String terbilang() {
        return IndonesianTerbilang.toRupiahWords(totalDiterima());
    }

    private static Money safe(Money m) {
        return m == null ? Money.ZERO : m;
    }
}
