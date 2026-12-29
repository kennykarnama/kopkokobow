package id.kopds.kopkokobow.reporting.domain;

import id.kopds.kopkokobow.shared.domain.Money;

import java.util.List;

public record NeracaLajurReport(
        int fiscalYear,
        List<NeracaLajurRow> rows,
        Totals subtotalBeforeShu,
        Money shuBersih,
        Totals grandTotals
) {
    public boolean isAllBalanced() {
        return grandTotals.isBalanced();
    }

    public record NeracaLajurRow(
            int no,
            String accountCode,
            String accountName,
            String accountType,
            String normalSide,
            Money laluD, Money laluK,
            Money mutasiD, Money mutasiK,
            Money percobaanD, Money percobaanK,
            Money sisaD, Money sisaK,
            Money penyesuaianD, Money penyesuaianK,
            Money disesuaikanD, Money disesuaikanK,
            Money rugiLabaD, Money rugiLabaK,
            Money akhirD, Money akhirK
    ) {}

    public record Totals(
            Money laluD, Money laluK,
            Money mutasiD, Money mutasiK,
            Money percobaanD, Money percobaanK,
            Money sisaD, Money sisaK,
            Money penyesuaianD, Money penyesuaianK,
            Money disesuaikanD, Money disesuaikanK,
            Money rugiLabaD, Money rugiLabaK,
            Money akhirD, Money akhirK
    ) {
        public boolean isBalanced() {
            return laluD.equals(laluK)
                    && mutasiD.equals(mutasiK)
                    && percobaanD.equals(percobaanK)
                    && sisaD.equals(sisaK)
                    && penyesuaianD.equals(penyesuaianK)
                    && disesuaikanD.equals(disesuaikanK)
                    && rugiLabaD.equals(rugiLabaK)
                    && akhirD.equals(akhirK);
        }
    }
}
