package id.kopds.kopkokobow.treasury.domain;

import id.kopds.kopkokobow.shared.domain.Money;
import id.kopds.kopkokobow.shared.domain.PageResult;

import java.time.LocalDate;
import java.util.Optional;

public interface TreasuryRepository {

    Optional<ExpenseRequest> findById(Long id);

    PageResult<ExpenseRequest> searchPage(ExpenseRequestStatus statusFilter, int page, int pageSize);

    long countPending();

    PageResult<BankTransferItem> findBankTransfersPage(int fiscalYear, int page, int pageSize);

    String nextRequestNo(int fiscalYear);

    Long insertRequest(
            String requestNo,
            LocalDate tglTransaksi,
            String accountCode,
            String sourceAccountCode,
            Money nominal,
            String uraian,
            ExpenseRequestStatus status,
            String requestedBy,
            String approvedBy,
            Long journalId
    );

    void markApproved(Long id, String approvedBy, Long journalId);

    void markRejected(Long id, String approvedBy, String reason);
}
