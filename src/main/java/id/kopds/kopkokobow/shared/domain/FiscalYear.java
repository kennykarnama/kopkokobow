package id.kopds.kopkokobow.shared.domain;

public record FiscalYear(int value) {
    public FiscalYear {
        if (value < 2000 || value > 2100) {
            throw new DomainException("Tahun buku tidak valid: " + value);
        }
    }

    @Override
    public String toString() {
        return String.valueOf(value);
    }
}
