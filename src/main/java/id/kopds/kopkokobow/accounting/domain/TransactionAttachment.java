package id.kopds.kopkokobow.accounting.domain;

import java.util.Locale;

public record TransactionAttachment(
        Long id,
        Long journalId,
        Long expenseRequestId,
        String fileName,
        String contentType,
        long fileSizeBytes,
        String uploadedBy,
        String uploadedAt
) {
    public boolean isImage() {
        return contentType != null && contentType.toLowerCase(Locale.ROOT).startsWith("image/");
    }

    public boolean isPdf() {
        return contentType != null && contentType.toLowerCase(Locale.ROOT).contains("pdf");
    }

    public String formattedSize() {
        if (fileSizeBytes < 1024) {
            return fileSizeBytes + " B";
        }
        if (fileSizeBytes < 1_048_576) {
            return Math.max(1L, Math.round(fileSizeBytes / 1024.0)) + " KB";
        }
        return String.format(Locale.US, "%.1f MB", fileSizeBytes / 1_048_576.0);
    }
}
