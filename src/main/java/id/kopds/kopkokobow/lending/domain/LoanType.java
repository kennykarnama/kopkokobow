package id.kopds.kopkokobow.lending.domain;

public enum LoanType {
    REGULER("Reguler"),
    JANGKA_PENDEK("Jangka Pendek 3X/6X");

    private final String label;

    LoanType(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
