package id.kopds.kopkokobow.accounting.application;

import id.kopds.kopkokobow.shared.domain.DomainException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.List;

/**
 * Lightweight guard living in the accounting context so posting/voiding/attachments
 * can enforce monthly period locks without depending on reporting services.
 */
@Service
public class PeriodLockGuard {

    public enum LockState {
        OPEN,
        LOCKED,
        REVISING
    }

    private static final String[] MONTHS_FULL = {
            "", "Januari", "Februari", "Maret", "April", "Mei", "Juni",
            "Juli", "Agustus", "September", "Oktober", "November", "Desember"
    };

    private final JdbcClient jdbc;

    public PeriodLockGuard(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public LockState getLockState(int fiscalYear, int month) {
        List<String> rows = jdbc.sql("""
                SELECT status FROM period_locks
                WHERE fiscal_year = :fy AND period_month = :m
                """)
                .param("fy", fiscalYear)
                .param("m", month)
                .query(String.class)
                .list();
        if (rows.isEmpty() || rows.getFirst() == null) {
            return LockState.OPEN;
        }
        try {
            return LockState.valueOf(rows.getFirst().trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return LockState.OPEN;
        }
    }

    public int getCurrentVersion(int fiscalYear, int month) {
        List<Integer> rows = jdbc.sql("""
                SELECT current_version FROM period_locks
                WHERE fiscal_year = :fy AND period_month = :m
                """)
                .param("fy", fiscalYear)
                .param("m", month)
                .query(Integer.class)
                .list();
        return rows.isEmpty() || rows.getFirst() == null ? 0 : rows.getFirst();
    }

    public void assertWritable(LocalDate entryDate) {
        if (entryDate == null) return;
        assertWritable(entryDate.getYear(), entryDate.getMonthValue());
    }

    public void assertWritable(int fiscalYear, int month) {
        if (month < 1 || month > 12) return;
        if (getLockState(fiscalYear, month) == LockState.LOCKED) {
            int ver = getCurrentVersion(fiscalYear, month);
            String vLabel = ver > 0 ? " (v" + ver + ")" : "";
            throw new DomainException("Periode " + MONTHS_FULL[month] + " " + fiscalYear
                    + " sudah dikunci" + vLabel + ". Klik 'Buka Revisi' di Cetak Bulanan dengan alasan terlebih dahulu.");
        }
    }

    public boolean isRevising(LocalDate entryDate) {
        if (entryDate == null) return false;
        return getLockState(entryDate.getYear(), entryDate.getMonthValue()) == LockState.REVISING;
    }

    public static String periodKey(int fiscalYear, int month) {
        return String.format("%d-%02d", fiscalYear, month);
    }

    public static String periodKey(LocalDate date) {
        return date == null ? "-" : periodKey(date.getYear(), date.getMonthValue());
    }
}
