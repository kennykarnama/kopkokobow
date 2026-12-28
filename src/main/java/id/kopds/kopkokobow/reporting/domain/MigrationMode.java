package id.kopds.kopkokobow.reporting.domain;

public enum MigrationMode {
    FULL_YTD_REPLAY("Mode A — Replay Lengkap Jan s/d Bulan Cutover (Ground-Truth Bulanan)"),
    BALANCE_SNAPSHOT("Mode B — Snapshot Saldo Akhir (Cocok untuk Cutover 1 Januari)");

    private final String label;

    MigrationMode(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
