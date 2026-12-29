package id.kopds.kopkokobow.reporting.domain;

import id.kopds.kopkokobow.shared.domain.Money;

import java.time.LocalDate;

public record NominatifKomparadorRow(
        int noUrut,
        String kodeTranche,
        String namaPemodal,
        String jenis,
        LocalDate tglMulai,
        int tenorBulan,
        boolean carryover,
        Money pokokAwal,
        Money sisaAwalTahun,
        Money bayarPokokFy,
        Money bayarBungaFy,
        int angsuranKe,
        Money sisaPokokAkhir,
        String status
) {}
