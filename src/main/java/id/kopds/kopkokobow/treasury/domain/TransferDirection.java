package id.kopds.kopkokobow.treasury.domain;

public enum TransferDirection {
    SETOR_KE_BANK("Setor Kas Tunai ke Bank BRI"),
    TARIK_DARI_BANK("Tarik dari Bank BRI ke Kas Tunai");

    private final String label;

    TransferDirection(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
