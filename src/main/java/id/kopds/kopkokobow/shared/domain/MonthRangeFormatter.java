package id.kopds.kopkokobow.shared.domain;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * Utility for formatting sets of calendar months (1..12) into compact Indonesian ranges
 * (e.g. {@code "Jan-Des (12 bln)"}, {@code "Jan-Mar, Jun, Jul"}) and formatting ISO dates.
 */
public final class MonthRangeFormatter {

    public static final String[] MONTHS_SHORT = {
            "Jan", "Feb", "Mar", "Apr", "Mei", "Jun",
            "Jul", "Agu", "Sep", "Okt", "Nov", "Des"
    };
    public static final String[] MONTHS_FULL = {
            "Januari", "Februari", "Maret", "April", "Mei", "Juni",
            "Juli", "Agustus", "September", "Oktober", "November", "Desember"
    };
    private static final DateTimeFormatter SHORT_DATE_FMT = DateTimeFormatter.ofPattern("dd-MM-yyyy");

    private MonthRangeFormatter() {
    }

    public static String formatMonths(Collection<Integer> months, boolean includeCountOnSingleRange) {
        if (months == null || months.isEmpty()) {
            return "-";
        }
        List<Integer> sorted = months.stream()
                .filter(m -> m != null && m >= 1 && m <= 12)
                .distinct()
                .sorted()
                .toList();
        if (sorted.isEmpty()) {
            return "-";
        }

        List<String> parts = new ArrayList<>();
        int i = 0;
        boolean singleLongRun = false;
        while (i < sorted.size()) {
            int start = sorted.get(i);
            int end = start;
            while (i + 1 < sorted.size() && sorted.get(i + 1) == end + 1) {
                i++;
                end = sorted.get(i);
            }
            int len = end - start + 1;
            if (len >= 3) {
                parts.add(MONTHS_SHORT[start - 1] + "-" + MONTHS_SHORT[end - 1]);
                if (len == sorted.size()) {
                    singleLongRun = true;
                }
            } else {
                for (int m = start; m <= end; m++) {
                    parts.add(MONTHS_SHORT[m - 1]);
                }
            }
            i++;
        }
        String joined = String.join(", ", parts);
        return (includeCountOnSingleRange && singleLongRun) ? joined + " (" + sorted.size() + " bln)" : joined;
    }

    public static String formatMonthFlags(boolean[] mask, boolean includeCountOnSingleRange) {
        if (mask == null || mask.length == 0) {
            return "-";
        }
        List<Integer> months = new ArrayList<>();
        int limit = Math.min(12, mask.length);
        for (int i = 0; i < limit; i++) {
            if (mask[i]) {
                months.add(i + 1);
            }
        }
        return formatMonths(months, includeCountOnSingleRange);
    }

    public static String formatShortDate(String isoDate) {
        if (isoDate == null || isoDate.isBlank()) {
            return "";
        }
        String s = isoDate.trim();
        if (s.length() > 10) {
            s = s.substring(0, 10);
        }
        try {
            return LocalDate.parse(s).format(SHORT_DATE_FMT);
        } catch (Exception ignored) {
            return s;
        }
    }
}
