package id.kopds.kopkokobow.reporting.domain;

import id.kopds.kopkokobow.shared.domain.Money;

import java.time.LocalDate;

public record DaftarPeminjamRow(
        int noUrut,             // 1, 2, 3...
        int noAnggota,          // Col 2
        String namaPeminjam,    // Col 3
        Money pokokPinjaman,    // Col 4
        LocalDate tglRealisasi, // Col 5 (dd-MM-yyyy)
        int tenorBulan,         // Col 6 (<N> x)
        Money potonganAdm,      // Col 7
        Money potonganSwk,      // Col 8
        Money potonganAsuransi, // Col 9 (potongan_crppu)
        double totalPersen      // Col 10 (adm + swk + asuransi %)
) {
    public Money jumlahPotongan() {
        return safe(potonganAdm).plus(safe(potonganSwk)).plus(safe(potonganAsuransi));
    }

    public String formattedPersen() {
        if (totalPersen <= 0.0001) return "-";
        double rounded = Math.round(totalPersen * 100.0) / 100.0;
        if (Math.abs(rounded - Math.rint(rounded)) < 0.001) {
            return ((int) Math.rint(rounded)) + "%";
        }
        return String.valueOf(rounded).replace('.', ',') + "%";
    }

    private static Money safe(Money m) {
        return m == null ? Money.ZERO : m;
    }
}
