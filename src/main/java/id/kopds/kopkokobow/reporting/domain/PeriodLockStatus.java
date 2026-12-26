package id.kopds.kopkokobow.reporting.domain;

import id.kopds.kopkokobow.accounting.application.PeriodLockGuard.LockState;

public record PeriodLockStatus(
        int fiscalYear,
        int periodMonth,
        LockState status,
        int currentVersion,
        String lastReason,
        String updatedBy,
        String updatedAt
) {
    public boolean isLocked() {
        return status == LockState.LOCKED;
    }

    public boolean isRevising() {
        return status == LockState.REVISING;
    }

    public boolean isOpen() {
        return status == LockState.OPEN;
    }
}
