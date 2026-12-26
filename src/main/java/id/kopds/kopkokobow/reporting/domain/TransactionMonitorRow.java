package id.kopds.kopkokobow.reporting.domain;

import id.kopds.kopkokobow.shared.domain.Money;

import java.time.LocalDate;

public record TransactionMonitorRow(
        Long journalId,
        String voucherNo,
        LocalDate entryDate,
        String journalType,
        String description,
        String status,
        String createdBy,
        String createdAt,
        String reversalReason,
        Money totalNominal,
        String memberSummary
) {
    public record JournalLineDetail(
            String accountCode,
            String accountName,
            Money debit,
            Money credit,
            String memberName,
            String memo
    ) {}
}
