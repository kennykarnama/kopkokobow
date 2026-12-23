package id.kopds.kopkokobow.treasury.domain;

import id.kopds.kopkokobow.shared.domain.Money;

import java.util.List;

public record TreasuryBalances(
        Money kasTunai,
        Money bankBri,
        Money totalLiquidity,
        List<FundBalanceItem> shuFunds
) {}
