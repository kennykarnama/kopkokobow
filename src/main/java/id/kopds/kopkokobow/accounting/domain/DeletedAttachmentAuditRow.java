package id.kopds.kopkokobow.accounting.domain;

/**
 * Audit projection of soft-deleted proof attachments retained for forensic review.
 */
public record DeletedAttachmentAuditRow(
        Long id,
        String voucherNo,
        String journalDate,
        String fileName,
        String uploadedBy,
        String uploadedAt,
        String deletedBy,
        String deletedAt,
        String deleteReason
) {}
