package id.kopds.kopkokobow.reporting.domain;

import id.kopds.kopkokobow.shared.domain.Money;

public record KontrolIuranRow(
        int noUrut,
        int noAnggota,
        String nama,
        long[] monthlyTotals,
        Money totalSetahun,
        int paidMonthsCount
) {}
