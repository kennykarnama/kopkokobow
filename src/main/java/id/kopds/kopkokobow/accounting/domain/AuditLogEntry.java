package id.kopds.kopkokobow.accounting.domain;

public record AuditLogEntry(
        Long id,
        String actor,
        String action,
        String entityType,
        String entityId,
        String details,
        String createdAt
) {}
