package id.kopds.kopkokobow.reporting.domain;

import id.kopds.kopkokobow.shared.domain.Money;

import java.util.List;

public record LaporanPosisiKeuanganSnapshot(
        int fiscalYear,
        int priorFiscalYear,
        String currentLabel,
        String priorLabel,
        List<LpkRow> aktivaRows,
        List<LpkRow> pasivaRows,
        Money totalAktiva,
        Money priorTotalAktiva,
        Money totalPasiva,
        Money priorTotalPasiva,
        Money nilaiPenyusutanMemo,
        boolean balanced
) {
    public Money selisih() {
        return totalAktiva.minus(totalPasiva);
    }

    public Money priorSelisih() {
        return priorTotalAktiva.minus(priorTotalPasiva);
    }

    public Money totalAktivaDenganPenyusutan() {
        return totalAktiva.plus(nilaiPenyusutanMemo);
    }

    public Money priorTotalAktivaDenganPenyusutan() {
        return priorTotalAktiva.plus(nilaiPenyusutanMemo);
    }

    public Money totalPasivaDenganPenyusutan() {
        return totalPasiva.plus(nilaiPenyusutanMemo);
    }

    public Money priorTotalPasivaDenganPenyusutan() {
        return priorTotalPasiva.plus(nilaiPenyusutanMemo);
    }

    public record LpkRow(
            String no,
            String accountCode,
            String label,
            Money currentYear,
            Money priorYear,
            boolean isHeader,
            boolean isSubtotal,
            boolean isMemo
    ) {
        public static LpkRow header(String no, String label) {
            return new LpkRow(no, null, label, Money.ZERO, Money.ZERO, true, false, false);
        }

        public static LpkRow item(String no, String accountCode, String label, Money currentYear, Money priorYear) {
            return new LpkRow(no, accountCode, label, currentYear, priorYear, false, false, false);
        }

        public static LpkRow memoItem(String no, String label, Money currentYear, Money priorYear) {
            return new LpkRow(no, null, label, currentYear, priorYear, false, false, true);
        }

        public static LpkRow subtotal(String label, Money currentYear, Money priorYear) {
            return new LpkRow("", null, label, currentYear, priorYear, false, true, false);
        }
    }
}
