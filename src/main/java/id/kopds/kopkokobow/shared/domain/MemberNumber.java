package id.kopds.kopkokobow.shared.domain;

public record MemberNumber(int value) implements Comparable<MemberNumber> {
    public MemberNumber {
        if (value <= 0) {
            throw new DomainException("Nomor anggota harus lebih besar dari 0: " + value);
        }
    }

    public String formatted() {
        return String.format("%03d", value);
    }

    @Override
    public int compareTo(MemberNumber other) {
        return Integer.compare(this.value, other.value);
    }

    @Override
    public String toString() {
        return formatted();
    }
}
