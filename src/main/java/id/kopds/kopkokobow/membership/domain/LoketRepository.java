package id.kopds.kopkokobow.membership.domain;

import id.kopds.kopkokobow.shared.domain.Money;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface LoketRepository {
    List<DuesMonthStatus> findDuesMatrix(Long memberId, int fiscalYear);
    List<ActiveLoanItem> findActiveLoans(Long memberId);
    List<ActiveLoanItem> findLoansByJournalId(Long journalId);
    Optional<ActiveLoanItem> findLoanById(Long loanId);
    void insertDuesPayment(Long memberId, int fiscalYear, int periodMonth, Money wajib, Money dauk, LocalDate payDate, Long journalId);
    void addSavingsDelta(Long memberId, Money deltaWajib, Money deltaDauk, Money deltaSukarela);
    void recordLoanInstallment(Long loanId, Long journalId, LocalDate payDate, Money pokok, Money bunga, Money atbTercatat, Money sisaSetelah, boolean isPelunasan);
    void reverseLoketSideEffects(Long journalId);
    List<LoketReceiptSummary> findRecentReceipts(Long memberId, int fiscalYear, int limit);
}
