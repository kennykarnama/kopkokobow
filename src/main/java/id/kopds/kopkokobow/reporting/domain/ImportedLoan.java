package id.kopds.kopkokobow.reporting.domain;

public record ImportedLoan(
        String noPk,
        int noAnggota,
        String nama,
        String originCategory, // CARRYOVER_2025 | NEW_2026
        long pokokAwal,
        String tglRealisasi,
        int tenorBulan,
        long sisaPokokAwalTahun,
        long terbayarPokok2026,
        long terbayarBunga2026,
        long sisaPokokAkhir
) {}
