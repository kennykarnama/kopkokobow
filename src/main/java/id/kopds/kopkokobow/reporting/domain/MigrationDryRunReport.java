package id.kopds.kopkokobow.reporting.domain;

import id.kopds.kopkokobow.shared.domain.Money;

import java.util.List;
import java.util.Map;

public record MigrationDryRunReport(
        int fiscalYear,
        int cutoverMonth,
        MigrationMode mode,
        String sourceLabel,
        boolean hasSupplementFile,
        int memberCount,
        int duesCount,
        int carryoverLoanCount,
        int newYearLoanCount,
        int komparadorTrancheCount,
        int tabelarisMasukMonthCount,
        int tabelarisKeluarMonthCount,
        Money openingTotalAktiva,
        Money openingTotalKewajibanCadangan,
        Money openingTotalEkuitas,
        Money openingNeracaSelisih,
        Map<String, Money> openingAccountPreview,
        List<MonthFlowPreview> monthlyFlowPreviews,
        List<MigrationAnomaly> anomalies
) {
    public record MonthFlowPreview(
            int month,
            String noKasMasuk,
            String noKasKeluar,
            Money totalMasuk,
            Money totalKeluar
    ) {}

    public long blockingErrorCount() {
        return anomalies.stream().filter(a -> a.severity() == MigrationAnomaly.Severity.BLOCKING_ERROR).count();
    }

    public long formulaDriftCount() {
        return anomalies.stream().filter(a -> a.severity() == MigrationAnomaly.Severity.EXCEL_FORMULA_DRIFT).count();
    }

    public long autoFixedCount() {
        return anomalies.stream().filter(a -> a.severity() == MigrationAnomaly.Severity.AUTO_FIXED).count();
    }

    public boolean hasBlockingErrors() {
        return blockingErrorCount() > 0;
    }

    public boolean canExecute() {
        return !hasBlockingErrors();
    }
}
