package id.kopds.kopkokobow.membership.domain;

import id.kopds.kopkokobow.shared.domain.IndonesianTerbilang;
import id.kopds.kopkokobow.shared.domain.Money;

import java.time.LocalDate;
import java.util.List;

/**
 * Immutable settlement snapshot for Member Resignation ("Anggota Keluar") invoices:
 * A4 PDF ("Bukti Penyelesaian & Pengunduran Diri Anggota") and 80mm thermal slip.
 */
public record MemberExitInvoiceData(
        Long memberId,
        int noAnggota,
        String nama,
        String noHp,
        String tempatTinggal,
        LocalDate tglGabung,
        LocalDate tglKeluar,
        String alasan,
        String bkkVoucherNo,
        String bkmVoucherNo,
        String cashAccountCode,
        String cashAccountLabel,
        Money simpananPokok,
        Money simpananWajib,
        Money swk,
        Money simpananSukarela,
        Money crpjakDauk,
        boolean includeCrpjak,
        List<SettledLoanLine> settledLoans,
        Money totalLoanPrincipal,
        Money totalLoanInterest,
        String namaKetua,
        String namaBendahara,
        String processedBy
) {
    public MemberExitInvoiceData {
        simpananPokok = safe(simpananPokok);
        simpananWajib = safe(simpananWajib);
        swk = safe(swk);
        simpananSukarela = safe(simpananSukarela);
        crpjakDauk = safe(crpjakDauk);
        settledLoans = settledLoans == null ? List.of() : List.copyOf(settledLoans);
        totalLoanPrincipal = safe(totalLoanPrincipal);
        totalLoanInterest = safe(totalLoanInterest);
    }

    public Money totalSavingsRefunded() {
        Money core = simpananPokok.plus(simpananWajib).plus(swk).plus(simpananSukarela);
        return includeCrpjak ? core.plus(crpjakDauk) : core;
    }

    public Money totalLoanDue() {
        return totalLoanPrincipal.plus(totalLoanInterest);
    }

    public SettlementDirection direction() {
        long diff = totalSavingsRefunded().rupiah() - totalLoanDue().rupiah();
        if (diff > 0) return SettlementDirection.REFUND_TO_MEMBER;
        if (diff < 0) return SettlementDirection.TOPUP_FROM_MEMBER;
        return SettlementDirection.BREAK_EVEN;
    }

    public Money netCashToMember() {
        long diff = totalSavingsRefunded().rupiah() - totalLoanDue().rupiah();
        return diff > 0 ? Money.of(diff) : Money.ZERO;
    }

    public Money memberTopUpCash() {
        long diff = totalLoanDue().rupiah() - totalSavingsRefunded().rupiah();
        return diff > 0 ? Money.of(diff) : Money.ZERO;
    }

    public Money netAbsoluteAmount() {
        return Money.of(Math.abs(totalSavingsRefunded().rupiah() - totalLoanDue().rupiah()));
    }

    public String terbilang() {
        if (direction() == SettlementDirection.BREAK_EVEN) {
            return "Nol Rupiah (Impas)";
        }
        return IndonesianTerbilang.toRupiahWords(netAbsoluteAmount());
    }

    private static Money safe(Money m) {
        return m == null ? Money.ZERO : m;
    }

    public record SettledLoanLine(
            String noPk,
            Money pokokAwal,
            Money sisaPokokDilunasi,
            Money bungaPelunasan
    ) {
        public SettledLoanLine {
            pokokAwal = safe(pokokAwal);
            sisaPokokDilunasi = safe(sisaPokokDilunasi);
            bungaPelunasan = safe(bungaPelunasan);
        }

        public Money subtotal() {
            return sisaPokokDilunasi.plus(bungaPelunasan);
        }
    }

    public enum SettlementDirection {
        REFUND_TO_MEMBER,
        TOPUP_FROM_MEMBER,
        BREAK_EVEN
    }
}
