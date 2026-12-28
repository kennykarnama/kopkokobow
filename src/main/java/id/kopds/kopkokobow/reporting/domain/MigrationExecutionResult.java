package id.kopds.kopkokobow.reporting.domain;

public record MigrationExecutionResult(
        int memberCount,
        int duesCount,
        int carryoverLoanCount,
        int newYearLoanCount,
        int loanPaymentCount,
        int komparadorTrancheCount,
        int komparadorPaymentCount,
        int journalCount,
        String openingVoucherNo,
        int lockedMonthsCount,
        boolean rolledBack,
        MigrationVerificationReport verification
) {}
