package id.kopds.kopkokobow.membership.domain;

public enum MemberStatus {
    AKTIF("Aktif"),
    KELUAR("Keluar"),
    MENINGGAL("Meninggal");

    private final String label;

    MemberStatus(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
