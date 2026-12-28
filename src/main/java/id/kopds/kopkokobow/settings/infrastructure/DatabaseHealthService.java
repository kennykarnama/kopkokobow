package id.kopds.kopkokobow.settings.infrastructure;

import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.CannotGetJdbcConnectionException;
import org.springframework.stereotype.Service;

import javax.sql.DataSource;
import java.net.ConnectException;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.sql.Connection;
import java.sql.SQLNonTransientConnectionException;
import java.sql.SQLTransientConnectionException;
import java.sql.Statement;
import java.time.Instant;
import java.util.Locale;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.BiConsumer;

/**
 * 3-state database connectivity & latency probe (CONNECTED / SLOW / DISCONNECTED)
 * with hard probe timeout, short TTL caching, and plain-Indonesian user-facing messages.
 */
@Service
public class DatabaseHealthService {

    private static final Logger log = LoggerFactory.getLogger(DatabaseHealthService.class);
    private static final long CACHE_TTL_MS = 10_000L;
    private static final long DEFAULT_SLOW_THRESHOLD_MS = 1_500L;
    private static final long PROBE_TIMEOUT_MS = 3_500L;
    private static final int QUERY_TIMEOUT_SECONDS = 3;

    public enum ConnectionState {
        CONNECTED,
        SLOW,
        DISCONNECTED
    }

    private final DataSource dataSource;
    private final long slowThresholdMs;
    private final ExecutorService probeExecutor = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "db-health-probe");
        t.setDaemon(true);
        return t;
    });
    private volatile HealthStatus cachedStatus;
    private volatile long cachedAtMs;
    private volatile BiConsumer<ConnectionState, ConnectionState> transitionListener;

    @Autowired
    public DatabaseHealthService(DataSource dataSource) {
        this(dataSource, DEFAULT_SLOW_THRESHOLD_MS);
    }

    public DatabaseHealthService(DataSource dataSource, long slowThresholdMs) {
        this.dataSource = dataSource;
        this.slowThresholdMs = Math.max(0L, slowThresholdMs);
    }

    @PreDestroy
    public void shutdown() {
        probeExecutor.shutdownNow();
    }

    public HealthStatus checkHealth() {
        return checkHealth(false);
    }

    public void setTransitionListener(BiConsumer<ConnectionState, ConnectionState> listener) {
        this.transitionListener = listener;
    }

    public ConnectionState lastKnownState() {
        HealthStatus st = this.cachedStatus;
        return st == null ? ConnectionState.CONNECTED : st.state();
    }

    public long lastLatencyMs() {
        HealthStatus st = this.cachedStatus;
        return st == null ? 0L : st.latencyMs();
    }

    public HealthStatus markDisconnected(String userMessage, String technicalDetail) {
        HealthStatus prev = this.cachedStatus;
        HealthStatus offline = new HealthStatus(
                ConnectionState.DISCONNECTED,
                0L,
                Instant.now(),
                userMessage == null || userMessage.isBlank()
                        ? "Koneksi internet perangkat terputus. Periksa Wi-Fi atau hotspot Anda, lalu klik Coba Lagi."
                        : userMessage,
                technicalDetail
        );
        this.cachedStatus = offline;
        this.cachedAtMs = System.currentTimeMillis();
        notifyTransition(prev == null ? null : prev.state(), offline.state(), offline);
        return offline;
    }

    public HealthStatus checkHealth(boolean forceRefresh) {
        long nowMs = System.currentTimeMillis();
        HealthStatus cached = this.cachedStatus;
        if (!forceRefresh && cached != null && (nowMs - this.cachedAtMs) < CACHE_TTL_MS) {
            return cached;
        }

        long startNs = System.nanoTime();
        Instant now = Instant.now();
        HealthStatus result;
        Future<Long> future = probeExecutor.submit(() -> {
            long innerStart = System.nanoTime();
            try (Connection conn = dataSource.getConnection()) {
                try {
                    conn.setNetworkTimeout(probeExecutor, QUERY_TIMEOUT_SECONDS * 1000);
                } catch (Throwable ignored) {
                    // H2 or minimal DataSource stubs may not implement setNetworkTimeout
                }
                try (Statement st = conn.createStatement()) {
                    st.setQueryTimeout(QUERY_TIMEOUT_SECONDS);
                    st.execute("SELECT 1");
                }
            }
            return Math.max(0L, (System.nanoTime() - innerStart) / 1_000_000L);
        });

        try {
            long latencyMs = future.get(PROBE_TIMEOUT_MS, TimeUnit.MILLISECONDS);
            if (latencyMs >= slowThresholdMs) {
                result = new HealthStatus(
                        ConnectionState.SLOW,
                        latencyMs,
                        now,
                        "Koneksi database sedang lambat (" + formatLatency(latencyMs) + "). Mohon tunggu saat menyimpan transaksi.",
                        null
                );
            } else {
                result = new HealthStatus(
                        ConnectionState.CONNECTED,
                        latencyMs,
                        now,
                        "Koneksi database terhubung (" + latencyMs + " ms).",
                        null
                );
            }
        } catch (TimeoutException te) {
            future.cancel(true);
            long latencyMs = Math.max(0L, (System.nanoTime() - startNs) / 1_000_000L);
            log.warn("Pemeriksaan koneksi database melebihi batas waktu ({} ms)", latencyMs);
            result = new HealthStatus(
                    ConnectionState.DISCONNECTED,
                    latencyMs,
                    now,
                    "Tidak dapat terhubung ke server database. Periksa koneksi Wi-Fi atau hotspot Anda, lalu klik Coba Lagi.",
                    "Probe timed out after " + PROBE_TIMEOUT_MS + " ms"
            );
        } catch (ExecutionException ee) {
            Throwable ex = ee.getCause() == null ? ee : ee.getCause();
            long latencyMs = Math.max(0L, (System.nanoTime() - startNs) / 1_000_000L);
            String detail = ex.getMessage() == null || ex.getMessage().isBlank()
                    ? ex.getClass().getSimpleName()
                    : ex.getMessage();
            log.warn("Pemeriksaan koneksi database gagal ({} ms): {}", latencyMs, detail);
            String userMsg = isConnectivityError(ex)
                    ? "Tidak dapat terhubung ke server database. Periksa koneksi Wi-Fi atau hotspot Anda, lalu klik Coba Lagi."
                    : "Koneksi ke database sedang terganggu. Periksa koneksi internet Anda, lalu klik Coba Lagi.";
            result = new HealthStatus(ConnectionState.DISCONNECTED, latencyMs, now, userMsg, detail);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            future.cancel(true);
            long latencyMs = Math.max(0L, (System.nanoTime() - startNs) / 1_000_000L);
            result = new HealthStatus(
                    ConnectionState.DISCONNECTED,
                    latencyMs,
                    now,
                    "Pemeriksaan koneksi database terhenti. Klik Coba Lagi.",
                    "Interrupted"
            );
        }

        ConnectionState prevState = cached == null ? null : cached.state();
        this.cachedStatus = result;
        this.cachedAtMs = System.currentTimeMillis();
        notifyTransition(prevState, result.state(), result);
        return result;
    }

    private void notifyTransition(ConnectionState prev, ConnectionState next, HealthStatus st) {
        if (prev == next) return;
        if (prev != null) {
            if (next == ConnectionState.DISCONNECTED) {
                log.warn("Transisi koneksi database: {} -> {} ({} ms) | {}", prev, next, st.latencyMs(), st.technicalDetail());
            } else if (next == ConnectionState.SLOW) {
                log.warn("Transisi koneksi database: {} -> {} ({} ms)", prev, next, st.latencyMs());
            } else {
                log.info("Transisi koneksi database: {} -> {} ({} ms)", prev, next, st.latencyMs());
            }
        }
        BiConsumer<ConnectionState, ConnectionState> l = this.transitionListener;
        if (l != null) {
            try {
                l.accept(prev, next);
            } catch (Exception ignored) {
                // never break health probe on listener error
            }
        }
    }

    public static String formatLatency(long latencyMs) {
        if (latencyMs >= 1000) {
            return String.format(Locale.US, "%.1f dtk", latencyMs / 1000.0);
        }
        return latencyMs + " ms";
    }

    public static boolean isConnectivityError(Throwable throwable) {
        Throwable cur = throwable;
        int depth = 0;
        while (cur != null && depth < 12) {
            if (cur instanceof DataAccessResourceFailureException
                    || cur instanceof CannotGetJdbcConnectionException
                    || cur instanceof SQLTransientConnectionException
                    || cur instanceof SQLNonTransientConnectionException
                    || cur instanceof SocketException
                    || cur instanceof SocketTimeoutException
                    || cur instanceof UnknownHostException
                    || cur instanceof ConnectException) {
                return true;
            }
            String msg = cur.getMessage();
            if (msg != null) {
                String lower = msg.toLowerCase(Locale.ROOT);
                if (lower.contains("connection is not available")
                        || lower.contains("connection refused")
                        || lower.contains("broken pipe")
                        || lower.contains("timed out")
                        || lower.contains("connection reset")
                        || lower.contains("network is unreachable")
                        || lower.contains("i/o error")
                        || lower.contains("db offline")) {
                    return true;
                }
            }
            cur = cur.getCause();
            depth++;
        }
        return false;
    }

    public record HealthStatus(
            ConnectionState state,
            long latencyMs,
            Instant checkedAt,
            String userMessage,
            String technicalDetail
    ) {
        public boolean connected() {
            return state != ConnectionState.DISCONNECTED;
        }
    }
}
