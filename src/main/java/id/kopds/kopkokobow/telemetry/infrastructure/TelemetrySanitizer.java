package id.kopds.kopkokobow.telemetry.infrastructure;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.regex.Pattern;

/**
 * Strips credentials, passwords, and tokens from telemetry messages, attributes, and stack traces.
 */
public final class TelemetrySanitizer {

    public static final int MAX_MESSAGE_LEN = 2_000;
    public static final int MAX_STACK_LEN = 4_000;

    private static final Pattern KV_SECRET = Pattern.compile(
            "(?i)\\b(password|passwd|pwd|secret|token|api[_-]?key|authorization)\\s*([=:])\\s*(?!Bearer\\s+\\*\\*\\*)(?!\\*\\*\\*)([^&;\\s\"',}]+)"
    );
    private static final Pattern BEARER = Pattern.compile("(?i)Bearer\\s+[A-Za-z0-9._~+/=-]+");

    private TelemetrySanitizer() {}

    public static String sanitize(String input) {
        return sanitize(input, MAX_MESSAGE_LEN);
    }

    public static String sanitize(String input, int maxLen) {
        if (input == null) return "";
        String s = BEARER.matcher(input).replaceAll("Bearer ****");
        s = KV_SECRET.matcher(s).replaceAll("$1$2****");
        if (maxLen > 0 && s.length() > maxLen) {
            return s.substring(0, maxLen) + "...(truncated)";
        }
        return s;
    }

    public static String sanitizeStackTrace(Throwable throwable) {
        if (throwable == null) return "";
        StringWriter sw = new StringWriter(1024);
        throwable.printStackTrace(new PrintWriter(sw));
        return sanitize(sw.toString(), MAX_STACK_LEN);
    }
}
