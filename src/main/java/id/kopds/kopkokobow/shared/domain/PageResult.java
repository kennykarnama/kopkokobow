package id.kopds.kopkokobow.shared.domain;

import java.util.List;

/**
 * Generic immutable page wrapper for server-side paginated queries.
 */
public record PageResult<T>(
        List<T> items,
        int page,
        int pageSize,
        long totalItems
) {
    public PageResult {
        items = items == null ? List.of() : List.copyOf(items);
        pageSize = Math.max(1, pageSize);
        page = Math.max(1, page);
        totalItems = Math.max(0L, totalItems);
    }

    public int totalPages() {
        if (totalItems == 0L) return 1;
        return (int) Math.ceil((double) totalItems / pageSize);
    }

    public long fromIndex() {
        if (totalItems == 0L || items.isEmpty()) return 0L;
        return (long) (page - 1) * pageSize + 1L;
    }

    public long toIndex() {
        if (totalItems == 0L || items.isEmpty()) return 0L;
        return Math.min(totalItems, (long) (page - 1) * pageSize + items.size());
    }

    public boolean hasPrevious() {
        return page > 1;
    }

    public boolean hasNext() {
        return page < totalPages();
    }
}
