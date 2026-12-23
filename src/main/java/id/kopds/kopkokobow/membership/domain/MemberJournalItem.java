package id.kopds.kopkokobow.membership.domain;

import id.kopds.kopkokobow.shared.domain.Money;

import java.time.LocalDate;

public record MemberJournalItem(
        Long journalId,
        String voucherNo,
        LocalDate entryDate,
        String journalType,
        String accountCode,
        String accountName,
        Money debit,
        Money credit,
        String memo,
        String status
) {}
