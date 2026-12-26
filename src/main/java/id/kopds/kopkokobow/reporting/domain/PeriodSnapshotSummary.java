package id.kopds.kopkokobow.reporting.domain;

import id.kopds.kopkokobow.shared.domain.Money;

public record PeriodSnapshotSummary(
        Long id,
        int fiscalYear,
        int periodMonth,
        int version,
        Money totalPenerimaan,
        Money totalPengeluaran,
        Money totalPiutang,
        Money totalSimpanan,
        int journalCount,
        String noKasMasuk,
        String noKasKeluar,
        Money deltaPenerimaan,
        Money deltaPengeluaran,
        String revisionReason,
        String checksumSha256,
        String createdBy,
        String createdAt
) {
    public String versionLabel() {
        return "v" + version;
    }
}
