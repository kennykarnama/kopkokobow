package id.kopds.kopkokobow.accounting.domain;

import id.kopds.kopkokobow.shared.domain.Money;

import java.util.List;
import java.util.Map;
import java.util.Optional;

public interface JournalRepository {
    JournalEntry save(JournalEntry entry);
    Optional<JournalEntry> findById(Long id);
    Optional<JournalEntry> findByVoucherNo(String voucherNo);
    void markReversed(Long journalId, Long reversedByJournalId, String reason);
    List<JournalEntry> findByFiscalYear(int fiscalYear);
    Map<String, Money> sumNetBalancesByAccount(int fiscalYear);
    long countNonOpeningJournals();
    void deleteByJournalType(String journalType);
    void deleteByJournalTypeAndFiscalYear(String journalType, int fiscalYear);
}
