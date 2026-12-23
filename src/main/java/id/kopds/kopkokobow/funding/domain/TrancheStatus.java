package id.kopds.kopkokobow.funding.domain;

public enum TrancheStatus {
    AKTIF("Aktif"),
    LUNAS("Lunas");

    private final String label;

    TrancheStatus(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
