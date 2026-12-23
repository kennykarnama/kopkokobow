package id.kopds.kopkokobow.lending.domain;

public enum LoanStatus {
    DRAFT("Draft"),
    MENUNGGU_ACC("Menunggu ACC"),
    BERJALAN("Berjalan"),
    LUNAS("Lunas"),
    DITOLAK("Ditolak");

    private final String label;

    LoanStatus(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
