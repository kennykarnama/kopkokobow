package id.kopds.kopkokobow.membership.domain;

import id.kopds.kopkokobow.shared.domain.DomainException;
import id.kopds.kopkokobow.shared.domain.MemberNumber;
import id.kopds.kopkokobow.shared.domain.Money;

import java.time.LocalDate;

/**
 * Aggregate Root for Koperasi Dana Hidup Sejahtera (DHS) membership lifecycle.
 */
public record Member(
        Long id,
        MemberNumber noAnggota,
        Integer noUrut,
        String nama,
        String noHp,
        String tempatTinggal,
        MemberStatus status,
        LocalDate tglGabung,
        LocalDate tglKeluar,
        String catatan,
        SavingsSnapshot savings,
        Money activeLoanPrincipal,
        int activeLoanCount
) {
    public Member {
        if (savings == null) savings = SavingsSnapshot.ZERO;
        if (activeLoanPrincipal == null) activeLoanPrincipal = Money.ZERO;
    }

    public void requireActive() {
        if (status != MemberStatus.AKTIF) {
            throw new DomainException(
                    "Anggota #" + noAnggota.formatted() + " (" + nama + ") sudah berstatus " + status.label() + "."
            );
        }
    }

    public void validateCanResign(boolean allowLoanOffset, boolean includeCrpjak) {
        requireActive();
        if (activeLoanPrincipal.isPositive() && !allowLoanOffset) {
            throw new DomainException(
                    "Anggota masih memiliki sisa pinjaman aktif sebesar " + activeLoanPrincipal.formatRupiah()
                            + ". Lunasi terlebih dahulu atau aktifkan opsi potong sisa utang dari simpanan."
            );
        }
        if (allowLoanOffset && activeLoanPrincipal.isPositive()) {
            Money refundable = savings.totalRefundable(includeCrpjak);
            if (refundable.compareTo(activeLoanPrincipal) < 0) {
                throw new DomainException(
                        "Saldo simpanan yang dapat dicairkan (" + refundable.formatRupiah()
                                + ") tidak cukup untuk menutup sisa pinjaman (" + activeLoanPrincipal.formatRupiah() + ")."
                );
            }
        }
    }
}
