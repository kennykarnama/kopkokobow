package id.kopds.kopkokobow.reporting.domain;

import id.kopds.kopkokobow.shared.domain.Money;

public record KontrolWajibRow(
        int noUrut,
        int noAnggota,
        String nama,
        String noHp,
        long[] wajibPerMonth,
        long[] daukPerMonth,
        MonthPayStatus[] monthStatuses,
        int paidMonthsCount,
        int unpaidMonthsCount,
        boolean unpaidInRefMonth,
        Money totalWajibSetahun,
        Money totalWajibDaukSetahun,
        Money estimasiTunggakan,
        String[] paidDatesPerMonth
) {}
