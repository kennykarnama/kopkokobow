package id.kopds.kopkokobow.treasury.domain;

public enum ExpenseRequestStatus {
    MENUNGGU_ACC("Menunggu ACC"),
    DISETUJUI("Disetujui"),
    DITOLAK("Ditolak");

    private final String label;

    ExpenseRequestStatus(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
