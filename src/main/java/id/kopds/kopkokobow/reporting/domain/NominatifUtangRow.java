package id.kopds.kopkokobow.reporting.domain;

import id.kopds.kopkokobow.shared.domain.Money;

import java.time.LocalDate;

public record NominatifUtangRow(
        String noPk,
        int noAnggota,
        String nama,
        String originCategory,
        LocalDate tglRealisasi,
        int tenorBulan,
        Money pokokAwal,
        Money sisaPokokAwalTahun,
        Money bayarPokokTahunIni,
        Money bayarBungaTahunIni,
        Money sisaPokok,
        String status
) {}
