package id.kopds.kopkokobow.reporting.application;

import id.kopds.kopkokobow.accounting.application.AccountingService;
import id.kopds.kopkokobow.accounting.application.AuditLogService;
import id.kopds.kopkokobow.accounting.application.PeriodLockGuard;
import id.kopds.kopkokobow.accounting.application.PeriodLockGuard.LockState;
import id.kopds.kopkokobow.reporting.domain.PeriodDriftStatus;
import id.kopds.kopkokobow.reporting.domain.PeriodLockStatus;
import id.kopds.kopkokobow.reporting.domain.PeriodSnapshotSummary;
import id.kopds.kopkokobow.reporting.domain.TabelarisRow;
import id.kopds.kopkokobow.reporting.infrastructure.SnapshotJsonCodec;
import id.kopds.kopkokobow.shared.domain.DomainException;
import id.kopds.kopkokobow.shared.domain.Money;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Manages monthly period locks, immutable versioned report snapshots (v1, v2, ...),
 * revision unlock workflow with mandatory audit reasons, and live-vs-snapshot drift detection.
 */
@Service
public class PeriodGovernanceService {

    private static final DateTimeFormatter TS_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final String[] MONTHS_FULL = {
            "", "Januari", "Februari", "Maret", "April", "Mei", "Juni",
            "Juli", "Agustus", "September", "Oktober", "November", "Desember"
    };

    private final JdbcClient jdbc;
    private final ReportingQueryService reportingService;
    private final AccountingService accountingService;
    private final AuditLogService auditLogService;

    public PeriodGovernanceService(
            JdbcClient jdbc,
            ReportingQueryService reportingService,
            AccountingService accountingService,
            AuditLogService auditLogService
    ) {
        this.jdbc = jdbc;
        this.reportingService = reportingService;
        this.accountingService = accountingService;
        this.auditLogService = auditLogService;
    }

    public PeriodLockStatus getLockStatus(int fiscalYear, int month) {
        List<PeriodLockStatus> rows = jdbc.sql("""
                SELECT fiscal_year, period_month, status, current_version, last_reason, updated_by, updated_at
                FROM period_locks
                WHERE fiscal_year = :fy AND period_month = :m
                """)
                .param("fy", fiscalYear)
                .param("m", month)
                .query((rs, rowNum) -> new PeriodLockStatus(
                        rs.getInt("fiscal_year"),
                        rs.getInt("period_month"),
                        LockState.valueOf(rs.getString("status")),
                        rs.getInt("current_version"),
                        rs.getString("last_reason"),
                        rs.getString("updated_by"),
                        rs.getString("updated_at")
                ))
                .list();
        if (rows.isEmpty()) {
            return new PeriodLockStatus(fiscalYear, month, LockState.OPEN, 0, null, null, null);
        }
        return rows.getFirst();
    }

    public List<PeriodLockStatus> listLocksForYear(int fiscalYear) {
        List<PeriodLockStatus> rows = jdbc.sql("""
                SELECT fiscal_year, period_month, status, current_version, last_reason, updated_by, updated_at
                FROM period_locks
                WHERE fiscal_year = :fy
                """)
                .param("fy", fiscalYear)
                .query((rs, rowNum) -> new PeriodLockStatus(
                        rs.getInt("fiscal_year"),
                        rs.getInt("period_month"),
                        LockState.valueOf(rs.getString("status")),
                        rs.getInt("current_version"),
                        rs.getString("last_reason"),
                        rs.getString("updated_by"),
                        rs.getString("updated_at")
                ))
                .list();
        Map<Integer, PeriodLockStatus> byMonth = new HashMap<>();
        for (PeriodLockStatus row : rows) {
            byMonth.put(row.periodMonth(), row);
        }
        List<PeriodLockStatus> result = new ArrayList<>(12);
        for (int m = 1; m <= 12; m++) {
            result.add(byMonth.getOrDefault(m, new PeriodLockStatus(fiscalYear, m, LockState.OPEN, 0, null, null, null)));
        }
        return result;
    }

    public List<PeriodSnapshotSummary> listVersionsForPeriod(int fiscalYear, int month) {
        return jdbc.sql("""
                SELECT id, fiscal_year, period_month, version,
                       total_penerimaan, total_pengeluaran, total_piutang, total_simpanan,
                       journal_count, no_kas_masuk, no_kas_keluar,
                       delta_penerimaan, delta_pengeluaran, revision_reason,
                       checksum_sha256, created_by, created_at
                FROM period_snapshots
                WHERE fiscal_year = :fy AND period_month = :m
                ORDER BY version DESC
                """)
                .param("fy", fiscalYear)
                .param("m", month)
                .query((rs, rowNum) -> mapSummary(rs))
                .list();
    }

    public List<PeriodSnapshotSummary> listAllSnapshots(int fiscalYear) {
        return jdbc.sql("""
                SELECT id, fiscal_year, period_month, version,
                       total_penerimaan, total_pengeluaran, total_piutang, total_simpanan,
                       journal_count, no_kas_masuk, no_kas_keluar,
                       delta_penerimaan, delta_pengeluaran, revision_reason,
                       checksum_sha256, created_by, created_at
                FROM period_snapshots
                WHERE fiscal_year = :fy
                ORDER BY period_month DESC, version DESC
                """)
                .param("fy", fiscalYear)
                .query((rs, rowNum) -> mapSummary(rs))
                .list();
    }

    public Optional<PeriodSnapshotSummary> findVersion(int fiscalYear, int month, int version) {
        return jdbc.sql("""
                SELECT id, fiscal_year, period_month, version,
                       total_penerimaan, total_pengeluaran, total_piutang, total_simpanan,
                       journal_count, no_kas_masuk, no_kas_keluar,
                       delta_penerimaan, delta_pengeluaran, revision_reason,
                       checksum_sha256, created_by, created_at
                FROM period_snapshots
                WHERE fiscal_year = :fy AND period_month = :m AND version = :v
                """)
                .param("fy", fiscalYear)
                .param("m", month)
                .param("v", version)
                .query((rs, rowNum) -> mapSummary(rs))
                .optional();
    }

    public PeriodDriftStatus inspectPeriodStatus(int fiscalYear, int month) {
        PeriodLockStatus lock = getLockStatus(fiscalYear, month);
        List<PeriodSnapshotSummary> versions = listVersionsForPeriod(fiscalYear, month);
        PeriodSnapshotSummary latest = versions.isEmpty() ? null : versions.getFirst();

        List<TabelarisRow> masukRows = reportingService.getTabelarisKasMasuk(fiscalYear, month);
        List<TabelarisRow> keluarRows = reportingService.getTabelarisKasKeluar(fiscalYear, month);
        long liveIn = masukRows.stream().mapToLong(r -> r.cashAmount().rupiah()).sum();
        long liveOut = keluarRows.stream().mapToLong(r -> r.cashAmount().rupiah()).sum();

        if (latest == null) {
            return new PeriodDriftStatus(
                    lock, null, versions,
                    Money.of(liveIn), Money.of(liveOut),
                    Money.ZERO, Money.ZERO, false
            );
        }

        String liveChecksum = SnapshotJsonCodec.sha256Hex(SnapshotJsonCodec.encode(masukRows, keluarRows));
        long dIn = liveIn - latest.totalPenerimaan().rupiah();
        long dOut = liveOut - latest.totalPengeluaran().rupiah();
        boolean hasDrift = dIn != 0L || dOut != 0L || !liveChecksum.equals(latest.checksumSha256());

        return new PeriodDriftStatus(
                lock, latest, versions,
                Money.of(liveIn), Money.of(liveOut),
                Money.of(dIn), Money.of(dOut), hasDrift
        );
    }

    @Transactional
    public PeriodSnapshotSummary lockAndSnapshot(int fiscalYear, int month, String reason, String actor) {
        if (month < 1 || month > 12) {
            throw new DomainException("Bulan harus antara 1 sampai 12.");
        }
        PeriodLockStatus currentLock = getLockStatus(fiscalYear, month);
        if (currentLock.isLocked()) {
            throw new DomainException("Periode " + MONTHS_FULL[month] + " " + fiscalYear
                    + " sudah dikunci (v" + currentLock.currentVersion() + ").");
        }
        int nextVersion = currentLock.currentVersion() + 1;
        String cleanReason = (reason == null || reason.isBlank())
                ? (nextVersion == 1 ? "Serah terima bulanan" : currentLock.lastReason())
                : reason.trim();
        if (cleanReason == null || cleanReason.isBlank()) {
            cleanReason = "Revisi periode v" + nextVersion;
        }
        String safeActor = (actor == null || actor.isBlank()) ? "system" : actor.trim();
        String now = LocalDateTime.now().format(TS_FMT);

        List<TabelarisRow> masukRows = reportingService.getTabelarisKasMasuk(fiscalYear, month);
        List<TabelarisRow> keluarRows = reportingService.getTabelarisKasKeluar(fiscalYear, month);
        long totalIn = masukRows.stream().mapToLong(r -> r.cashAmount().rupiah()).sum();
        long totalOut = keluarRows.stream().mapToLong(r -> r.cashAmount().rupiah()).sum();

        Map<String, Money> balances = accountingService.getAccountBalances(fiscalYear);
        long totalPiutang = balances.getOrDefault("1201", Money.ZERO).rupiah();
        long totalSimpanan = balances.getOrDefault("3101", Money.ZERO).rupiah()
                + balances.getOrDefault("3102", Money.ZERO).rupiah()
                + balances.getOrDefault("3103", Money.ZERO).rupiah()
                + balances.getOrDefault("2101", Money.ZERO).rupiah();

        LocalDate start = LocalDate.of(fiscalYear, month, 1);
        LocalDate end = start.withDayOfMonth(start.lengthOfMonth());
        Integer journalCount = jdbc.sql("""
                SELECT COUNT(*) FROM journals
                WHERE fiscal_year = :fy
                  AND status = 'POSTED'
                  AND journal_type NOT IN ('OPENING_BALANCE', 'REVERSAL')
                  AND entry_date >= :startDate
                  AND entry_date <= :endDate
                """)
                .param("fy", fiscalYear)
                .param("startDate", start.toString())
                .param("endDate", end.toString())
                .query(Integer.class)
                .single();

        String noKasM = reportingService.getEffectiveNoKas(fiscalYear, month, true);
        String noKasK = reportingService.getEffectiveNoKas(fiscalYear, month, false);

        Optional<PeriodSnapshotSummary> prevOpt = currentLock.currentVersion() > 0
                ? findVersion(fiscalYear, month, currentLock.currentVersion())
                : Optional.empty();
        long deltaIn = prevOpt.map(p -> totalIn - p.totalPenerimaan().rupiah()).orElse(0L);
        long deltaOut = prevOpt.map(p -> totalOut - p.totalPengeluaran().rupiah()).orElse(0L);

        String payload = SnapshotJsonCodec.encode(masukRows, keluarRows);
        String checksum = SnapshotJsonCodec.sha256Hex(payload);

        KeyHolder kh = new GeneratedKeyHolder();
        jdbc.sql("""
                INSERT INTO period_snapshots (
                    fiscal_year, period_month, version,
                    total_penerimaan, total_pengeluaran, total_piutang, total_simpanan,
                    journal_count, no_kas_masuk, no_kas_keluar,
                    delta_penerimaan, delta_pengeluaran, revision_reason,
                    checksum_sha256, payload_json, created_by, created_at
                ) VALUES (
                    :fy, :m, :v,
                    :tin, :tout, :tpiu, :tsimp,
                    :jcnt, :nkm, :nkk,
                    :din, :dout, :reason,
                    :chk, :payload, :cby, :cat
                )
                """)
                .param("fy", fiscalYear)
                .param("m", month)
                .param("v", nextVersion)
                .param("tin", totalIn)
                .param("tout", totalOut)
                .param("tpiu", totalPiutang)
                .param("tsimp", totalSimpanan)
                .param("jcnt", journalCount == null ? 0 : journalCount)
                .param("nkm", noKasM)
                .param("nkk", noKasK)
                .param("din", deltaIn)
                .param("dout", deltaOut)
                .param("reason", cleanReason)
                .param("chk", checksum)
                .param("payload", payload)
                .param("cby", safeActor)
                .param("cat", now)
                .update(kh, "id");
        long snapId = kh.getKey().longValue();

        upsertLock(fiscalYear, month, LockState.LOCKED, nextVersion, cleanReason, safeActor, now);

        String action = nextVersion == 1 ? "PERIOD_LOCKED" : "PERIOD_REVISED";
        String detail = MONTHS_FULL[month] + " " + fiscalYear + " v" + nextVersion
                + " • Masuk: " + Money.of(totalIn).formatRupiah()
                + ", Keluar: " + Money.of(totalOut).formatRupiah()
                + (nextVersion > 1 ? " (Δ Masuk: " + formatSigned(deltaIn) + ", Δ Keluar: " + formatSigned(deltaOut) + ")" : "")
                + " • Alasan: " + cleanReason;
        auditLogService.record(safeActor, action, "PERIOD", PeriodLockGuard.periodKey(fiscalYear, month), detail);

        return new PeriodSnapshotSummary(
                snapId, fiscalYear, month, nextVersion,
                Money.of(totalIn), Money.of(totalOut), Money.of(totalPiutang), Money.of(totalSimpanan),
                journalCount == null ? 0 : journalCount, noKasM, noKasK,
                Money.of(deltaIn), Money.of(deltaOut), cleanReason, checksum, safeActor, now
        );
    }

    @Transactional
    public PeriodLockStatus unlockForRevision(int fiscalYear, int month, String reason, String actor) {
        String cleanReason = reason == null ? "" : reason.trim();
        if (cleanReason.length() < 5) {
            throw new DomainException("Alasan revisi wajib diisi (minimal 5 karakter).");
        }
        PeriodLockStatus current = getLockStatus(fiscalYear, month);
        if (!current.isLocked()) {
            throw new DomainException("Periode " + MONTHS_FULL[month] + " " + fiscalYear + " tidak sedang terkunci.");
        }
        String safeActor = (actor == null || actor.isBlank()) ? "system" : actor.trim();
        String now = LocalDateTime.now().format(TS_FMT);

        upsertLock(fiscalYear, month, LockState.REVISING, current.currentVersion(), cleanReason, safeActor, now);

        auditLogService.record(
                safeActor,
                "PERIOD_UNLOCKED_FOR_REVISION",
                "PERIOD",
                PeriodLockGuard.periodKey(fiscalYear, month),
                "Buka revisi dari v" + current.currentVersion() + " • Alasan: " + cleanReason
        );

        return new PeriodLockStatus(fiscalYear, month, LockState.REVISING, current.currentVersion(), cleanReason, safeActor, now);
    }

    public List<TabelarisRow> loadFrozenTabelaris(long snapshotId, boolean isMasuk) {
        List<String> payloads = jdbc.sql("SELECT payload_json FROM period_snapshots WHERE id = :id")
                .param("id", snapshotId)
                .query(String.class)
                .list();
        if (payloads.isEmpty()) {
            throw new DomainException("Snapshot laporan tidak ditemukan (ID " + snapshotId + ").");
        }
        var decoded = SnapshotJsonCodec.decode(payloads.getFirst());
        return isMasuk ? decoded.masukRows() : decoded.keluarRows();
    }

    private void upsertLock(int fy, int month, LockState status, int version, String reason, String actor, String now) {
        int updated = jdbc.sql("""
                UPDATE period_locks
                SET status = :st, current_version = :ver, last_reason = :reason, updated_by = :uby, updated_at = :uat
                WHERE fiscal_year = :fy AND period_month = :m
                """)
                .param("st", status.name())
                .param("ver", version)
                .param("reason", reason)
                .param("uby", actor)
                .param("uat", now)
                .param("fy", fy)
                .param("m", month)
                .update();
        if (updated == 0) {
            jdbc.sql("""
                    INSERT INTO period_locks (fiscal_year, period_month, status, current_version, last_reason, updated_by, updated_at)
                    VALUES (:fy, :m, :st, :ver, :reason, :uby, :uat)
                    """)
                    .param("fy", fy)
                    .param("m", month)
                    .param("st", status.name())
                    .param("ver", version)
                    .param("reason", reason)
                    .param("uby", actor)
                    .param("uat", now)
                    .update();
        }
    }

    private static PeriodSnapshotSummary mapSummary(ResultSet rs) throws SQLException {
        return new PeriodSnapshotSummary(
                rs.getLong("id"),
                rs.getInt("fiscal_year"),
                rs.getInt("period_month"),
                rs.getInt("version"),
                Money.of(rs.getLong("total_penerimaan")),
                Money.of(rs.getLong("total_pengeluaran")),
                Money.of(rs.getLong("total_piutang")),
                Money.of(rs.getLong("total_simpanan")),
                rs.getInt("journal_count"),
                rs.getString("no_kas_masuk"),
                rs.getString("no_kas_keluar"),
                Money.of(rs.getLong("delta_penerimaan")),
                Money.of(rs.getLong("delta_pengeluaran")),
                rs.getString("revision_reason"),
                rs.getString("checksum_sha256"),
                rs.getString("created_by"),
                rs.getString("created_at")
        );
    }

    public static String formatSigned(long rupiah) {
        if (rupiah == 0L) return "Rp 0";
        return (rupiah > 0L ? "+" : "-") + Money.of(Math.abs(rupiah)).formatRupiah();
    }
}
