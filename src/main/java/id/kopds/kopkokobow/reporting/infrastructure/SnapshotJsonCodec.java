package id.kopds.kopkokobow.reporting.infrastructure;

import id.kopds.kopkokobow.reporting.domain.TabelarisRow;
import id.kopds.kopkokobow.reporting.domain.TabelarisRow.RowKind;
import id.kopds.kopkokobow.shared.domain.Money;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Pure-JDK deterministic serialization & SHA-256 hashing for immutable period snapshots.
 * Uses a simple line-delimited base64 format so there are zero external JSON library dependencies
 * and round-trips preserve every Indonesian character, account column, and RowKind verbatim.
 */
public final class SnapshotJsonCodec {

    private SnapshotJsonCodec() {}

    public static String encode(List<TabelarisRow> masukRows, List<TabelarisRow> keluarRows) {
        StringBuilder sb = new StringBuilder(2048);
        sb.append("V1\n");
        appendSection(sb, "M", masukRows);
        appendSection(sb, "K", keluarRows);
        return sb.toString();
    }

    public static DecodedSnapshot decode(String payload) {
        List<TabelarisRow> masuk = new ArrayList<>();
        List<TabelarisRow> keluar = new ArrayList<>();
        if (payload == null || payload.isBlank()) {
            return new DecodedSnapshot(masuk, keluar);
        }
        String[] lines = payload.split("\n");
        for (String line : lines) {
            if (line.isBlank() || "V1".equals(line)) continue;
            String[] p = line.split("\t", -1);
            if (p.length < 10) continue;
            String section = p[0];
            RowKind kind = RowKind.valueOf(p[1]);
            Integer noUrut = p[2].isEmpty() ? null : Integer.parseInt(p[2]);
            Long journalId = p[3].isEmpty() ? null : Long.parseLong(p[3]);
            String voucherNo = b64Dec(p[4]);
            LocalDate entryDate = p[5].isEmpty() ? null : LocalDate.parse(p[5]);
            String journalType = b64Dec(p[6]);
            String description = b64Dec(p[7]);
            Money cashAmount = Money.of(Long.parseLong(p[8]));
            Map<String, Money> cols = new LinkedHashMap<>();
            if (!p[9].isEmpty()) {
                for (String pair : p[9].split(",")) {
                    int eq = pair.indexOf('=');
                    if (eq > 0) {
                        cols.put(pair.substring(0, eq), Money.of(Long.parseLong(pair.substring(eq + 1))));
                    }
                }
            }
            TabelarisRow row = new TabelarisRow(
                    kind, noUrut, journalId, voucherNo, entryDate, journalType, description, "POSTED", cashAmount, cols
            );
            if ("M".equals(section)) masuk.add(row);
            else if ("K".equals(section)) keluar.add(row);
        }
        return new DecodedSnapshot(masuk, keluar);
    }

    public static String sha256Hex(String content) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest((content == null ? "" : content).getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                hex.append(String.format("%02x", b));
            }
            return hex.toString();
        } catch (Exception e) {
            throw new IllegalStateException("Gagal menghitung checksum SHA-256: " + e.getMessage(), e);
        }
    }

    private static void appendSection(StringBuilder sb, String tag, List<TabelarisRow> rows) {
        if (rows == null) return;
        for (TabelarisRow r : rows) {
            sb.append(tag).append('\t')
                    .append(r.rowKind().name()).append('\t')
                    .append(r.noUrut() == null ? "" : r.noUrut()).append('\t')
                    .append(r.journalId() == null ? "" : r.journalId()).append('\t')
                    .append(b64Enc(r.voucherNo())).append('\t')
                    .append(r.entryDate() == null ? "" : r.entryDate().toString()).append('\t')
                    .append(b64Enc(r.journalType())).append('\t')
                    .append(b64Enc(r.description())).append('\t')
                    .append(r.cashAmount().rupiah()).append('\t');
            if (r.columnsByAccount() != null && !r.columnsByAccount().isEmpty()) {
                boolean first = true;
                for (var e : r.columnsByAccount().entrySet()) {
                    if (!first) sb.append(',');
                    sb.append(e.getKey()).append('=').append(e.getValue().rupiah());
                    first = false;
                }
            }
            sb.append('\n');
        }
    }

    private static String b64Enc(String s) {
        if (s == null || s.isEmpty()) return "";
        return Base64.getEncoder().encodeToString(s.getBytes(StandardCharsets.UTF_8));
    }

    private static String b64Dec(String s) {
        if (s == null || s.isEmpty()) return "";
        return new String(Base64.getDecoder().decode(s), StandardCharsets.UTF_8);
    }

    public record DecodedSnapshot(List<TabelarisRow> masukRows, List<TabelarisRow> keluarRows) {}
}
