package id.kopds.kopkokobow.lending.domain;

import id.kopds.kopkokobow.reporting.application.DashboardSummaryQueryService.MemberSearchBy;
import id.kopds.kopkokobow.shared.domain.Money;
import id.kopds.kopkokobow.shared.domain.PageResult;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface LoanRepository {

    Optional<LoanApplication> findById(Long id);

    List<LoanApplication> findByMemberId(Long memberId);

    PageResult<LoanApplication> searchPage(
            String query,
            MemberSearchBy searchBy,
            LoanStatus statusFilter,
            int page,
            int pageSize
    );

    long countByStatus(LoanStatus status);

    String nextNoPk(int fiscalYear);

    Long insertPendingLoan(
            String noPk,
            Long memberId,
            LoanType loanType,
            Money pokokAwal,
            LocalDate tglPengajuan,
            int tenorBulan,
            double sukuBungaPersen,
            Money atbBulanan,
            LoanDeductionBreakdown deductions,
            Long parentTopupLoanId,
            Money topupPayoffPokok,
            Money topupPayoffBunga,
            String cashAccountCode,
            String requestedBy,
            String catatan
    );

    void updateDeductionsAndTerms(
            Long loanId,
            LoanDeductionBreakdown deductions,
            Money topupPayoffPokok,
            Money topupPayoffBunga,
            String cashAccountCode,
            String catatan
    );

    void markRealized(
            Long loanId,
            LocalDate tglRealisasi,
            LocalDate tglAcc,
            String approvedBy,
            Long disbursementJournalId,
            Long deductionJournalId,
            Money sisaPokok
    );

    void markRejected(Long loanId, String approvedBy, LocalDate tglAcc, String reason);

    void addMemberLoanSavingsDelta(Long memberId, Money deltaSwk, Money deltaSukarela);

    void settleTopUpParentLoan(
            Long parentLoanId,
            Long deductionJournalId,
            LocalDate payDate,
            Money payoffPokok,
            Money payoffBunga
    );
}
