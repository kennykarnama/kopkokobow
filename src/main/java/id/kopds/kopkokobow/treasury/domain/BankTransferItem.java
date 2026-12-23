package id.kopds.kopkokobow.treasury.domain;

import id.kopds.kopkokobow.shared.domain.Money;

import java.time.LocalDate;

public record BankTransferItem(
        Long journalId,
        String voucherNo,
        LocalDate transferDate,
        TransferDirection direction,
        Money nominal,
        String description,
        String status,
        String createdBy
) {}
