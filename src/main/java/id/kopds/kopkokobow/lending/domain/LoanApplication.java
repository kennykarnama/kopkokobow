package id.kopds.kopkokobow.lending.domain;

import id.kopds.kopkokobow.shared.domain.Money;

import java.time.LocalDate;

public record LoanApplication(
        Long id,
        String noPk,
        Long memberId,
        int noAnggota,
        Integer noUrut,
        String memberNama,
        LoanType loanType,
        String originCategory,
        Money pokokAwal,
        LocalDate tglPengajuan,
        LocalDate tglRealisasi,
        int tenorBulan,
        double sukuBungaPersen,
        Money atbBulanan,
        LoanDeductionBreakdown deductions,
        Money sisaPokok,
        Long parentTopupLoanId,
        Money topupPayoffPokok,
        Money topupPayoffBunga,
        LoanStatus status,
        String cashAccountCode,
        String requestedBy,
        String approvedBy,
        LocalDate tglAcc,
        String catatan,
        Long disbursementJournalId,
        Long deductionJournalId
) {
    public Money netCashHanded() {
        return pokokAwal
                .minus(deductions.totalPotongan())
                .minus(topupPayoffPokok == null ? Money.ZERO : topupPayoffPokok)
                .minus(topupPayoffBunga == null ? Money.ZERO : topupPayoffBunga);
    }

    public Money monthlyInterest(String metodeBunga) {
        Money base = "MENURUN".equalsIgnoreCase(metodeBunga) && sisaPokok != null && sisaPokok.isPositive()
                ? sisaPokok : pokokAwal;
        return Money.of(Math.round(base.rupiah() * (sukuBungaPersen / 100.0)));
    }
}
