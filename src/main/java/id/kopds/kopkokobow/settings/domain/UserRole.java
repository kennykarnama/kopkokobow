package id.kopds.kopkokobow.settings.domain;

public enum UserRole {
    KASIR("Kasir / Loket"),
    BENDAHARA("Bendahara"),
    KETUA("Ketua / Pengurus"),
    SEKRETARIS("Sekretaris"),
    PENGAWAS("Badan Pengawas");

    private final String displayName;

    UserRole(String displayName) {
        this.displayName = displayName;
    }

    public String displayName() {
        return displayName;
    }
}
