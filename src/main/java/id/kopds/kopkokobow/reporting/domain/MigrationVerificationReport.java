package id.kopds.kopkokobow.reporting.domain;

import java.nio.charset.StandardCharsets;
import java.util.List;

public record MigrationVerificationReport(
        int fiscalYear,
        int cutoverMonth,
        MigrationMode mode,
        String executedAt,
        String actor,
        List<CheckResult> checks,
        int lockedMonthsCount,
        List<MigrationAnomaly> anomalies
) {
    public record CheckResult(
            int checkNo,
            String title,
            boolean passed,
            boolean skipped,
            String summary,
            List<String> discrepancies
    ) {
        public String statusLabel() {
            if (skipped) return "SKIP";
            return passed ? "PASS" : "FAIL";
        }
    }

    public long passedCount() {
        return checks.stream().filter(c -> !c.skipped() && c.passed()).count();
    }

    public long applicableCount() {
        return checks.stream().filter(c -> !c.skipped()).count();
    }

    public boolean allPassed() {
        return checks.stream().allMatch(c -> c.skipped() || c.passed());
    }

    public MigrationVerificationReport withLockedMonthsCount(int count) {
        return new MigrationVerificationReport(fiscalYear, cutoverMonth, mode, executedAt, actor, checks, count, anomalies);
    }

    public String toHtmlReport() {
        StringBuilder sb = new StringBuilder();
        sb.append("<!DOCTYPE html><html lang=\"id\"><head><meta charset=\"UTF-8\">");
        sb.append("<title>Laporan Verifikasi Migrasi Excel KSP DHS ").append(fiscalYear).append("</title>");
        sb.append("<style>");
        sb.append("body{font-family:-apple-system,Segoe UI,Roboto,Arial,sans-serif;margin:24px;color:#0f172a;background:#f8fafc;}");
        sb.append(".card{background:#fff;border:1px solid #cbd5e1;border-radius:10px;padding:20px;margin-bottom:18px;}");
        sb.append("h1{font-size:20px;margin:0 0 6px;}h2{font-size:15px;margin:0 0 12px;}");
        sb.append(".meta{font-size:13px;color:#475569;margin-bottom:12px;}");
        sb.append(".banner{padding:12px 16px;border-radius:8px;font-weight:700;font-size:14px;}");
        sb.append(".pass-bg{background:#dcfce7;color:#166534;border:1px solid #86efac;}");
        sb.append(".fail-bg{background:#fee2e2;color:#991b1b;border:1px solid #fca5a5;}");
        sb.append("table{width:100%;border-collapse:collapse;font-size:13px;}");
        sb.append("th,td{border:1px solid #e2e8f0;padding:8px 10px;text-align:left;vertical-align:top;}");
        sb.append("th{background:#1e3a5f;color:#fff;}");
        sb.append(".badge{display:inline-block;padding:2px 8px;border-radius:999px;font-size:11px;font-weight:700;}");
        sb.append(".b-pass{background:#dcfce7;color:#166534;}.b-fail{background:#fee2e2;color:#991b1b;}.b-skip{background:#e2e8f0;color:#334155;}");
        sb.append(".b-warn{background:#fef3c7;color:#92400e;}");
        sb.append("ul{margin:4px 0 0 18px;padding:0;font-size:12px;color:#7f1d1d;}");
        sb.append("</style></head><body>");

        sb.append("<div class=\"card\">");
        sb.append("<h1>Laporan Verifikasi Ground-Truth Migrasi Excel — KSP Dana Hidup Sejahtera</h1>");
        sb.append("<div class=\"meta\">Tahun Buku: <b>").append(fiscalYear)
                .append("</b> • Bulan Cutover: <b>s/d Bulan ").append(cutoverMonth)
                .append("</b> • Mode: <b>").append(esc(mode.label()))
                .append("</b> • Waktu: <b>").append(esc(executedAt))
                .append("</b> • Persona: <b>").append(esc(actor)).append("</b></div>");
        sb.append("<div class=\"banner ").append(allPassed() ? "pass-bg" : "fail-bg").append("\">");
        if (allPassed()) {
            sb.append("HASIL AKHIR: PASS (").append(passedCount()).append("/").append(applicableCount())
                    .append(" pemeriksaan lolos — Selisih Rp 0)");
            if (lockedMonthsCount > 0) {
                sb.append(" • ").append(lockedMonthsCount).append(" bulan dikunci sebagai snapshot v1");
            }
        } else {
            sb.append("HASIL AKHIR: FAIL (").append(passedCount()).append("/").append(applicableCount())
                    .append(" lolos) — Transaksi database dibatalkan otomatis (rollback aman).");
        }
        sb.append("</div></div>");

        sb.append("<div class=\"card\"><h2>Hasil 7 Pemeriksaan Rekonsiliasi Ground-Truth</h2><table>");
        sb.append("<thead><tr><th>No</th><th>Pemeriksaan</th><th>Status</th><th>Ringkasan</th><th>Selisih / Catatan</th></tr></thead><tbody>");
        for (CheckResult c : checks) {
            String cls = c.skipped() ? "b-skip" : (c.passed() ? "b-pass" : "b-fail");
            sb.append("<tr><td>").append(c.checkNo()).append("</td><td><b>").append(esc(c.title())).append("</b></td>");
            sb.append("<td><span class=\"badge ").append(cls).append("\">").append(c.statusLabel()).append("</span></td>");
            sb.append("<td>").append(esc(c.summary())).append("</td><td>");
            if (c.discrepancies().isEmpty()) {
                sb.append("-");
            } else {
                sb.append("<ul>");
                for (String d : c.discrepancies()) {
                    sb.append("<li>").append(esc(d)).append("</li>");
                }
                sb.append("</ul>");
            }
            sb.append("</td></tr>");
        }
        sb.append("</tbody></table></div>");

        sb.append("<div class=\"card\"><h2>Daftar Anomali & Koreksi Otomatis (").append(anomalies.size()).append(")</h2>");
        if (anomalies.isEmpty()) {
            sb.append("<p style=\"font-size:13px;color:#475569;\">Tidak ada anomali terdeteksi.</p>");
        } else {
            sb.append("<table><thead><tr><th>Tingkat</th><th>File / Sheet</th><th>Baris</th><th>Kode</th><th>Penjelasan</th><th>Saran</th></tr></thead><tbody>");
            for (MigrationAnomaly a : anomalies) {
                String cls = switch (a.severity()) {
                    case BLOCKING_ERROR -> "b-fail";
                    case EXCEL_FORMULA_DRIFT -> "b-warn";
                    case AUTO_FIXED -> "b-pass";
                };
                sb.append("<tr><td><span class=\"badge ").append(cls).append("\">").append(esc(a.severity().label())).append("</span></td>");
                sb.append("<td>").append(esc(a.fileName())).append("<br><small>").append(esc(a.sheetName())).append("</small></td>");
                sb.append("<td>").append(a.rowNumber() > 0 ? a.rowNumber() : "-").append("</td>");
                sb.append("<td><code>").append(esc(a.code())).append("</code></td>");
                sb.append("<td>").append(esc(a.message())).append("</td>");
                sb.append("<td>").append(esc(a.suggestedFix())).append("</td></tr>");
            }
            sb.append("</tbody></table>");
        }
        sb.append("</div></body></html>");
        return sb.toString();
    }

    public byte[] toHtmlBytes() {
        return toHtmlReport().getBytes(StandardCharsets.UTF_8);
    }

    public String toCsvReport() {
        StringBuilder sb = new StringBuilder();
        sb.append("CATEGORY,NO_OR_SEVERITY,CODE_OR_TITLE,STATUS,LOCATION,MESSAGE,DETAIL\n");
        for (CheckResult c : checks) {
            sb.append("CHECK,").append(c.checkNo()).append(',')
                    .append(csv(c.title())).append(',')
                    .append(c.statusLabel()).append(',')
                    .append(csv(fiscalYear + "-M" + cutoverMonth)).append(',')
                    .append(csv(c.summary())).append(',')
                    .append(csv(String.join(" | ", c.discrepancies()))).append('\n');
        }
        for (MigrationAnomaly a : anomalies) {
            sb.append("ANOMALY,").append(a.severity().name()).append(',')
                    .append(csv(a.code())).append(',')
                    .append(csv(a.severity().label())).append(',')
                    .append(csv(a.fileName() + " [" + a.sheetName() + "] R" + a.rowNumber())).append(',')
                    .append(csv(a.message())).append(',')
                    .append(csv(a.suggestedFix())).append('\n');
        }
        return sb.toString();
    }

    public byte[] toCsvBytes() {
        return toCsvReport().getBytes(StandardCharsets.UTF_8);
    }

    private static String esc(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;");
    }

    private static String csv(String s) {
        if (s == null) return "\"\"";
        return "\"" + s.replace("\"", "\"\"") + "\"";
    }
}
