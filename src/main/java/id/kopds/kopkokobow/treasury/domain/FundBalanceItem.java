package id.kopds.kopkokobow.treasury.domain;

import id.kopds.kopkokobow.shared.domain.Money;

public record FundBalanceItem(
        String accountCode,
        String accountName,
        Money balance
) {}
