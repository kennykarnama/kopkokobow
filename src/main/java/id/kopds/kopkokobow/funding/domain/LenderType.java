package id.kopds.kopkokobow.funding.domain;

public enum LenderType {
    INDIVIDU("Individu"),
    KOPERASI("Koperasi"),
    LEMBAGA("Lembaga");

    private final String label;

    LenderType(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
