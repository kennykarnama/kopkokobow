package id.kopds.kopkokobow.reporting.domain;

import id.kopds.kopkokobow.shared.domain.Money;

import java.time.LocalDate;

public record KontrolHutangRow(
        Long loanId,
        String noPk,
        int noUrut,
        int noAnggota,
        String nama,
        String noHp,
        String loanType,
        LocalDate tglRealisasi,
        int tenorBulan,
        Money pokokAwal,
        Money angsuranPokokBulanan,
        Money sisaPokok,
        String loanStatus,
        long[] pokokPerMonth,
        long[] bungaPerMonth,
        long[] totalPerMonth,
        MonthPayStatus[] monthStatuses,
        int paidMonthsCount,
        int priorUnpaidMonthsCount,
        int unpaidMonthsCount,
        boolean unpaidInRefMonth,
        boolean pastMaturity,
        Money totalBayarSetahun
) {
    public int currentYearUnpaidMonthsCount() {
        return Math.max(0, unpaidMonthsCount - priorUnpaidMonthsCount);
    }
}
