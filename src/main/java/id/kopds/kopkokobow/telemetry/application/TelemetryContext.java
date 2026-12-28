package id.kopds.kopkokobow.telemetry.application;

import id.kopds.kopkokobow.telemetry.infrastructure.TelemetrySanitizer;
import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.api.common.Attributes;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.StatusCode;

import java.time.LocalDate;

/**
 * Helper for attaching high-cardinality cooperative domain context (member name,
 * report date/period, voucher, loan PK, printer target) onto the active OpenTelemetry Span.
 * Never attaches secrets or metric-exploding labels.
 */
public final class TelemetryContext {

    private TelemetryContext() {}

    public static void tag(String key, String value) {
        if (key == null || value == null || value.isBlank()) return;
        Span span = Span.current();
        if (span.isRecording()) {
            span.setAttribute(key, TelemetrySanitizer.sanitize(value, 256));
        }
    }

    public static void tag(String key, long value) {
        if (key == null) return;
        Span span = Span.current();
        if (span.isRecording()) {
            span.setAttribute(key, value);
        }
    }

    public static void tag(String key, int value) {
        tag(key, (long) value);
    }

    public static void tagMember(Integer noAnggota, String nama) {
        if (noAnggota != null && noAnggota > 0) {
            tag("kopds.member.no", noAnggota.longValue());
        }
        if (nama != null && !nama.isBlank()) {
            tag("kopds.member.name", nama.trim());
        }
    }

    public static void tagReport(String reportType, Integer fiscalYear, Integer month, LocalDate reportDate) {
        if (reportType != null && !reportType.isBlank()) {
            tag("kopds.report.type", reportType.trim());
        }
        if (fiscalYear != null && fiscalYear > 0) {
            tag("kopds.fiscal_year", fiscalYear.longValue());
        }
        if (month != null && month >= 1 && month <= 12) {
            tag("kopds.period.month", month.longValue());
        }
        if (reportDate != null) {
            tag("kopds.report.date", reportDate.toString());
        }
    }

    public static void tagTransaction(LocalDate txDate, String voucherNo, String journalType) {
        if (txDate != null) {
            tag("kopds.tx.date", txDate.toString());
        }
        if (voucherNo != null && !voucherNo.isBlank()) {
            tag("kopds.voucher.no", voucherNo.trim());
        }
        if (journalType != null && !journalType.isBlank()) {
            tag("kopds.journal.type", journalType.trim());
        }
    }

    public static void tagLoan(String noPk) {
        if (noPk != null && !noPk.isBlank()) {
            tag("kopds.loan.pk", noPk.trim());
        }
    }

    public static void tagKomparador(String lenderName, String kodeTranche) {
        if (lenderName != null && !lenderName.isBlank()) {
            tag("kopds.komparador.lender", lenderName.trim());
        }
        if (kodeTranche != null && !kodeTranche.isBlank()) {
            tag("kopds.komparador.tranche", kodeTranche.trim());
        }
    }

    public static void tagPrinter(String mode, String target) {
        if (mode != null && !mode.isBlank()) {
            tag("kopds.printer.mode", mode.trim());
        }
        if (target != null && !target.isBlank()) {
            tag("kopds.printer.target", target.trim());
        }
    }

    public static void recordError(Throwable throwable, String category) {
        Span span = Span.current();
        if (!span.isRecording()) return;
        if (category != null && !category.isBlank()) {
            span.setAttribute("kopds.error.category", category);
        }
        if (throwable != null) {
            String msg = TelemetrySanitizer.sanitize(throwable.getMessage());
            span.setStatus(StatusCode.ERROR, msg);
            span.addEvent("exception", Attributes.of(
                    AttributeKey.stringKey("exception.type"), throwable.getClass().getName(),
                    AttributeKey.stringKey("exception.message"), msg,
                    AttributeKey.stringKey("exception.stacktrace"), TelemetrySanitizer.sanitizeStackTrace(throwable)
            ));
        }
    }

    public static String currentTraceId() {
        String id = Span.current().getSpanContext().getTraceId();
        return id == null || "00000000000000000000000000000000".equals(id) ? "" : id;
    }
}
