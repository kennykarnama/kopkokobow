package id.kopds.kopkokobow.reporting.domain;

import id.kopds.kopkokobow.shared.domain.Money;

public record KontrolIuranRow(
        int noUrut,
        int noAnggota,
        String nama,
        Money wajibPrev,
        Money wajibFy,
        Money wajibTotal,
        Money daukPrev,
        Money daukFy,
        Money daukTotal,
        long[] wajibPerMonth,
        long[] daukPerMonth,
        long[] monthlyTotals,
        Money totalSetahun,
        int paidMonthsCount
) {}
