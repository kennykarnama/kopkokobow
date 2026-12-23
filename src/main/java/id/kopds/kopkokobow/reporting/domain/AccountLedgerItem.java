package id.kopds.kopkokobow.reporting.domain;

import id.kopds.kopkokobow.shared.domain.Money;

import java.time.LocalDate;

public record AccountLedgerItem(
        Long journalId,
        String voucherNo,
        LocalDate entryDate,
        String journalType,
        String description,
        String memo,
        Money debit,
        Money credit,
        String status
) {}
