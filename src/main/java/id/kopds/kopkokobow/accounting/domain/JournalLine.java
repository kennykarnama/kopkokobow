package id.kopds.kopkokobow.accounting.domain;

import id.kopds.kopkokobow.shared.domain.DomainException;
import id.kopds.kopkokobow.shared.domain.Money;

public record JournalLine(
        Long id,
        String accountCode,
        Money debit,
        Money credit,
        Long memberId,
        String memo
) {
    public JournalLine {
        if (accountCode == null || accountCode.isBlank()) {
            throw new DomainException("Kode akun wajib diisi pada baris jurnal.");
        }
        if (debit == null) debit = Money.ZERO;
        if (credit == null) credit = Money.ZERO;
        if (debit.isNegative() || credit.isNegative()) {
            throw new DomainException("Nominal debit/kredit tidak boleh negatif.");
        }
        if (debit.isPositive() && credit.isPositive()) {
            throw new DomainException("Satu baris jurnal tidak boleh memiliki debit dan kredit sekaligus.");
        }
    }

    public static JournalLine debit(String accountCode, Money amount, Long memberId, String memo) {
        return new JournalLine(null, accountCode, amount, Money.ZERO, memberId, memo);
    }

    public static JournalLine credit(String accountCode, Money amount, Long memberId, String memo) {
        return new JournalLine(null, accountCode, Money.ZERO, amount, memberId, memo);
    }

    public JournalLine reversed() {
        return new JournalLine(null, accountCode, credit, debit, memberId, "BALIK: " + (memo == null ? "" : memo));
    }
}
