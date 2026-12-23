package id.kopds.kopkokobow.treasury.domain;

import id.kopds.kopkokobow.shared.domain.Money;

import java.time.LocalDate;

public record ExpenseRequest(
        Long id,
        String requestNo,
        LocalDate tglTransaksi,
        String accountCode,
        String accountName,
        String sourceAccountCode,
        Money nominal,
        String uraian,
        ExpenseRequestStatus status,
        String requestedBy,
        String approvedBy,
        Long journalId,
        String voucherNo,
        String journalStatus
) {}
