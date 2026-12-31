package id.kopds.kopkokobow.settings.infrastructure;

import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;

/**
 * In-memory brute-force throttling per username for desktop login.
 */
@Component
public class LoginAttemptGuard {

    public static final int DEFAULT_MAX_ATTEMPTS = 5;
    public static final Duration DEFAULT_LOCK_DURATION = Duration.ofMinutes(5);

    private final int maxAttempts;
    private final Duration lockDuration;
    private final ConcurrentHashMap<String, AttemptState> attempts = new ConcurrentHashMap<>();

    public LoginAttemptGuard() {
        this(DEFAULT_MAX_ATTEMPTS, DEFAULT_LOCK_DURATION);
    }

    public LoginAttemptGuard(int maxAttempts, Duration lockDuration) {
        this.maxAttempts = Math.max(1, maxAttempts);
        this.lockDuration = lockDuration == null ? DEFAULT_LOCK_DURATION : lockDuration;
    }

    public boolean isLocked(String username) {
        String key = normalize(username);
        if (key.isEmpty()) return false;
        AttemptState st = attempts.get(key);
        if (st == null || st.lockedUntil == null) return false;
        if (Instant.now().isAfter(st.lockedUntil)) {
            attempts.remove(key, st);
            return false;
        }
        return true;
    }

    public long remainingLockSeconds(String username) {
        String key = normalize(username);
        AttemptState st = attempts.get(key);
        if (st == null || st.lockedUntil == null) return 0L;
        long sec = Duration.between(Instant.now(), st.lockedUntil).getSeconds();
        return Math.max(0L, sec);
    }

    public int recordFailure(String username) {
        String key = normalize(username);
        if (key.isEmpty()) return 0;
        AttemptState updated = attempts.compute(key, (k, existing) -> {
            Instant now = Instant.now();
            if (existing != null && existing.lockedUntil != null && now.isBefore(existing.lockedUntil)) {
                return existing;
            }
            int nextCount = (existing == null || (existing.lockedUntil != null && now.isAfter(existing.lockedUntil)))
                    ? 1
                    : existing.failures + 1;
            Instant lockedUntil = nextCount >= maxAttempts ? now.plus(lockDuration) : null;
            return new AttemptState(nextCount, lockedUntil);
        });
        return updated.failures;
    }

    public void recordSuccess(String username) {
        String key = normalize(username);
        if (!key.isEmpty()) {
            attempts.remove(key);
        }
    }

    public void resetAll() {
        attempts.clear();
    }

    private static String normalize(String username) {
        return username == null ? "" : username.trim().toLowerCase(Locale.ROOT);
    }

    private record AttemptState(int failures, Instant lockedUntil) {}
}
