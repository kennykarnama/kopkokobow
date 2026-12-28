package id.kopds.kopkokobow.reporting.domain;

import id.kopds.kopkokobow.shared.domain.Money;

import java.time.LocalDate;

public record BuktiPenerimaanKasRow(
        Integer noUrut,             // Col 1: 2-digit formatted; null on 2nd-loan sub-row
        Integer noAnggota,          // Col 2: 2-digit formatted; null on 2nd-loan sub-row
        String nama,                // Col 3
        boolean hasLoan,
        boolean pinjamanSementara,  // true when loan_type == 'JANGKA_PENDEK'
        Money pokokPinjaman,        // Col 4 (pokok_awal)
        LocalDate tglRealisasi,     // Col 5 (dd-MMM-yy)
        Integer jangkaWaktuBulan,   // Col 6 (<N> X)
        Money bayarPokokSimpanan,   // Col 7 (3101)
        Money bayarWajib,           // Col 8 (3102)
        Money bayarApjak,           // Col 9 (2201)
        Money bayarAngsuranPokok,   // Col 10
        Money bayarAngsuranBunga,   // Col 11
        Integer bayarAngsKe,        // Col 13 (cumulative installments paid as of month-end; 0 -> "-")
        Money sisaPokokPinjaman,    // Col 14 (exact remaining principal as of month-end)
        Integer sisaAngsKe          // Col 15 (tenor - bayarAngsKe)
) {
    public Money jumlahPembayaran() {
        return safe(bayarPokokSimpanan)
                .plus(safe(bayarWajib))
                .plus(safe(bayarApjak))
                .plus(safe(bayarAngsuranPokok))
                .plus(safe(bayarAngsuranBunga));
    }

    private static Money safe(Money m) {
        return m == null ? Money.ZERO : m;
    }
}
