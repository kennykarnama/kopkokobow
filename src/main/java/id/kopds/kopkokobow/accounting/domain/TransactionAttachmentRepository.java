package id.kopds.kopkokobow.accounting.domain;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public interface TransactionAttachmentRepository {
    TransactionAttachment insert(
            Long journalId,
            Long expenseRequestId,
            String fileName,
            String contentType,
            byte[] content,
            String uploadedBy
    );

    List<TransactionAttachment> findByJournalId(Long journalId);

    List<TransactionAttachment> findByExpenseRequestId(Long expenseRequestId);

    Optional<byte[]> findContentById(Long attachmentId);

    Map<Long, Integer> countByJournalIds(Collection<Long> journalIds);

    Map<Long, Integer> countByExpenseRequestIds(Collection<Long> expenseRequestIds);

    void linkExpenseAttachmentsToJournal(Long expenseRequestId, Long journalId);

    Optional<LocalDate> findJournalEntryDateByJournalId(Long journalId);

    Optional<LocalDate> findJournalEntryDateByAttachmentId(Long attachmentId);

    void softDeleteById(Long attachmentId, String actor, String reason);

    void deleteById(Long attachmentId);
}
