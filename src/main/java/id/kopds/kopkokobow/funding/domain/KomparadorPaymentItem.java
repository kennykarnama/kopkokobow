package id.kopds.kopkokobow.funding.domain;

import id.kopds.kopkokobow.shared.domain.Money;

import java.time.LocalDate;

public record KomparadorPaymentItem(
        Long paymentId,
        Long trancheId,
        Long journalId,
        String voucherNo,
        LocalDate payDate,
        String lenderNama,
        String kodeTranche,
        int angsuranKe,
        Money bayarPokok,
        Money bayarBunga,
        String status
) {
    public Money total() {
        Money p = bayarPokok == null ? Money.ZERO : bayarPokok;
        Money b = bayarBunga == null ? Money.ZERO : bayarBunga;
        return p.plus(b);
    }
}
