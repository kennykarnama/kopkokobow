package id.kopds.kopkokobow.membership.domain;

import id.kopds.kopkokobow.shared.domain.DomainException;
import id.kopds.kopkokobow.shared.domain.MemberNumber;
import id.kopds.kopkokobow.shared.domain.Money;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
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
        String pekerjaan,
        String jenisKelamin,
        MemberStatus status,
        LocalDate tglGabung,
        LocalDate tglKeluar,
        String catatan,
        SavingsSnapshot savings,
        Money activeLoanPrincipal,
        int activeLoanCount,
        String profilePhotoUpdatedAt
) {
    public Member {
        if (savings == null) savings = SavingsSnapshot.ZERO;
        if (activeLoanPrincipal == null) activeLoanPrincipal = Money.ZERO;
    }

    public boolean hasProfilePhoto() {
        return profilePhotoUpdatedAt != null && !profilePhotoUpdatedAt.isBlank();
    }

    public String avatarUrl() {
        if (!hasProfilePhoto() || id == null) {
            return null;
        }
        return "/api/avatars/members/" + id + "?v=" + URLEncoder.encode(profilePhotoUpdatedAt, StandardCharsets.UTF_8);
    }

    public void requireActive() {
        if (status != MemberStatus.AKTIF) {
            throw new DomainException(
                    "Anggota #" + noAnggota.formatted() + " (" + nama + ") sudah berstatus " + status.label() + "."
            );
        }
    }

    public void validateCanResign(boolean allowLoanOffset, boolean includeCrpjak) {
        validateCanResign(allowLoanOffset, includeCrpjak, Money.ZERO, Money.ZERO);
    }

    public void validateCanResign(boolean allowLoanOffset, boolean includeCrpjak, Money bungaPelunasan, Money topUpCash) {
        requireActive();
        Money bunga = bungaPelunasan == null ? Money.ZERO : bungaPelunasan;
        Money topUp = topUpCash == null ? Money.ZERO : topUpCash;
        if (bunga.isNegative()) {
            throw new DomainException("Bunga pelunasan tidak boleh negatif.");
        }
        if (topUp.isNegative()) {
            throw new DomainException("Nominal tambahan (top-up) tidak boleh negatif.");
        }
        if (activeLoanPrincipal.isPositive() && !allowLoanOffset) {
            throw new DomainException(
                    "Anggota masih memiliki sisa pinjaman aktif sebesar " + activeLoanPrincipal.formatRupiah()
                            + ". Lunasi terlebih dahulu atau aktifkan opsi potong sisa utang dari simpanan."
            );
        }
        if (!activeLoanPrincipal.isPositive() && (bunga.isPositive() || topUp.isPositive())) {
            throw new DomainException("Anggota tidak memiliki pinjaman aktif, bunga pelunasan dan top-up harus Rp 0.");
        }
        if (allowLoanOffset && activeLoanPrincipal.isPositive()) {
            Money totalDue = activeLoanPrincipal.plus(bunga);
            Money refundable = savings.totalRefundable(includeCrpjak);
            long shortfall = Math.max(0L, totalDue.rupiah() - refundable.rupiah());
            if (shortfall > 0 && topUp.rupiah() != shortfall) {
                throw new DomainException(
                        "Saldo simpanan yang dapat dicairkan (" + refundable.formatRupiah()
                                + ") kurang dari total pelunasan pinjaman (" + totalDue.formatRupiah()
                                + "). Anggota harus menyetor tambahan (top-up) tepat sebesar "
                                + Money.of(shortfall).formatRupiah() + "."
                );
            }
            if (shortfall == 0 && topUp.isPositive()) {
                throw new DomainException(
                        "Saldo simpanan (" + refundable.formatRupiah()
                                + ") sudah mencukupi untuk menutup pinjaman (" + totalDue.formatRupiah()
                                + "). Tambahan (top-up) tidak diperlukan."
                );
            }
        }
    }
}
