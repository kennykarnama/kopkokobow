package id.kopds.kopkokobow.shared.domain;

public class UnbalancedJournalException extends DomainException {
    public UnbalancedJournalException(String voucherNo, Money totalDebit, Money totalCredit) {
        super("Jurnal tidak seimbang [" + voucherNo + "]: Debit " + totalDebit.formatRupiah()
                + " != Kredit " + totalCredit.formatRupiah());
    }
}
