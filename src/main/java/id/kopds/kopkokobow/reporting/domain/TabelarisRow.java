package id.kopds.kopkokobow.reporting.domain;

import id.kopds.kopkokobow.shared.domain.Money;

import java.time.LocalDate;
import java.util.Map;

public record TabelarisRow(
        RowKind rowKind,
        Integer noUrut,
        Long journalId,
        String voucherNo,
        LocalDate entryDate,
        String journalType,
        String description,
        String status,
        Money cashAmount,
        Map<String, Money> columnsByAccount
) {
    public enum RowKind {
        MONTH_HEADER,
        GROUP_HEADER,
        SUB_HEADER,
        ITEM
    }

    public boolean isMonetary() {
        return rowKind == RowKind.ITEM;
    }

    public Money amountFor(String accountCode) {
        if (columnsByAccount == null || accountCode == null) {
            return Money.ZERO;
        }
        return columnsByAccount.getOrDefault(accountCode, Money.ZERO);
    }

    public static TabelarisRow monthHeader(String label, LocalDate monthDate) {
        return new TabelarisRow(RowKind.MONTH_HEADER, null, null, "", monthDate, "MONTH_HEADER", label, "POSTED", Money.ZERO, Map.of());
    }

    public static TabelarisRow groupHeader(Integer noUrut, String label, LocalDate date) {
        return new TabelarisRow(RowKind.GROUP_HEADER, noUrut, null, "", date, "GROUP_HEADER", label, "POSTED", Money.ZERO, Map.of());
    }

    public static TabelarisRow subHeader(String label, LocalDate date) {
        return new TabelarisRow(RowKind.SUB_HEADER, null, null, "", date, "SUB_HEADER", label, "POSTED", Money.ZERO, Map.of());
    }

    public static TabelarisRow item(
            Integer noUrut,
            Long journalId,
            String voucherNo,
            LocalDate entryDate,
            String journalType,
            String description,
            Money cashAmount,
            Map<String, Money> columnsByAccount
    ) {
        return new TabelarisRow(
                RowKind.ITEM,
                noUrut,
                journalId,
                voucherNo == null ? "" : voucherNo,
                entryDate,
                journalType == null ? "" : journalType,
                description == null ? "" : description,
                "POSTED",
                cashAmount == null ? Money.ZERO : cashAmount,
                columnsByAccount == null ? Map.of() : columnsByAccount
        );
    }
}
