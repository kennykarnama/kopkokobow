package id.kopds.kopkokobow.reporting.domain;

import id.kopds.kopkokobow.shared.domain.Money;

import java.util.List;

public record PeriodDriftStatus(
        PeriodLockStatus lock,
        PeriodSnapshotSummary latestSnapshot,
        List<PeriodSnapshotSummary> allVersions,
        Money livePenerimaan,
        Money livePengeluaran,
        Money driftPenerimaan,
        Money driftPengeluaran,
        boolean hasDrift
) {}
