package id.kopds.kopkokobow.reporting.domain;

import id.kopds.kopkokobow.shared.domain.Money;

import java.time.LocalDate;
import java.util.Map;

public record TabelarisRow(
        Long journalId,
        String voucherNo,
        LocalDate entryDate,
        String journalType,
        String description,
        String status,
        Money cashAmount,
        Map<String, Money> columnsByAccount
) {
    public Money amountFor(String accountCode) {
        return columnsByAccount.getOrDefault(accountCode, Money.ZERO);
    }
}
