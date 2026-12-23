package id.kopds.kopkokobow.funding.domain;

import id.kopds.kopkokobow.shared.domain.Money;

import java.time.LocalDate;

public record TrancheScheduleRow(
        int angsuranKe,
        LocalDate estimasiTanggal,
        Money pokok,
        Money bunga,
        Money totalBayar,
        Money proyeksiSisaPokok,
        String keterangan
) {}
