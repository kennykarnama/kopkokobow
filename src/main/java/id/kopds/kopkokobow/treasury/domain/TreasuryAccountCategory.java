package id.kopds.kopkokobow.treasury.domain;

public enum TreasuryAccountCategory {
    BIAYA_OPERASIONAL("Biaya Operasional (BO & BU)"),
    PAJAK("Pajak PPh"),
    DANA_SHU("Pencairan 7 Pos Dana SHU");

    private final String label;

    TreasuryAccountCategory(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
