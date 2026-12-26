package id.kopds.kopkokobow.reporting.domain;

import id.kopds.kopkokobow.shared.domain.Money;

import java.time.LocalDate;

public record NominatifUtangRow(
        int noUrut,
        int noAnggota,
        String nama,
        String noPk,
        String pkMarker,
        String originCategory,
        boolean carryover,
        LocalDate tglRealisasi,
        int tenorBulan,
        Money pokokAwal,
        Money sisaPokokAwalTahun,
        Money bayarPokokTahunIni,
        Money bayarBungaTahunIni,
        Money bayarAtbTahunIni,
        Money sisaPokok,
        String status,
        long[] monthlyPokok,
        long[] monthlyBunga,
        long[] monthlyAtb
) {}
