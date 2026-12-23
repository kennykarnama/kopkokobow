package id.kopds.kopkokobow.accounting.domain;

public record Account(
        String code,
        String name,
        AccountType type,
        String normalSide,
        String excelColumn,
        int sortOrder,
        boolean active
) {
    public boolean isDebitNormal() {
        return "DEBIT".equals(normalSide);
    }
}
