package id.kopds.kopkokobow.telemetry.instrumentation;

import id.kopds.kopkokobow.telemetry.infrastructure.TelemetrySanitizer;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.SpanKind;
import io.opentelemetry.api.trace.StatusCode;
import io.opentelemetry.api.trace.Tracer;
import io.opentelemetry.context.Scope;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;

/**
 * Wraps every Vaadin UIDL RPC action and page load in a named OpenTelemetry parent span
 * (e.g. "ui.click [meja-kerja] Simpan & Cetak Struk") so downstream service and SQL spans
 * form a complete hierarchical trace tree per user invocation.
 */
@Component
@Order(Ordered.LOWEST_PRECEDENCE - 20)
public class VaadinUiTelemetryFilter extends OncePerRequestFilter {

    private final ObjectProvider<Tracer> tracerProvider;

    public VaadinUiTelemetryFilter(ObjectProvider<Tracer> tracerProvider) {
        this.tracerProvider = tracerProvider;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String uri = request.getRequestURI();
        if (uri == null) return true;
        return uri.startsWith("/VAADIN/")
                || uri.startsWith("/images/")
                || uri.startsWith("/icons/")
                || uri.startsWith("/webjars/")
                || uri.startsWith("/actuator/")
                || uri.equals("/favicon.ico")
                || uri.equals("/sw.js")
                || uri.equals("/manifest.webmanifest")
                || "heartbeat".equals(request.getParameter("v-r"));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        Tracer tracer = tracerProvider.getIfAvailable();
        if (tracer == null) {
            filterChain.doFilter(request, response);
            return;
        }

        boolean isUidl = "uidl".equals(request.getParameter("v-r"));
        String actionHeader = decode(request.getHeader("X-Kopds-Ui-Action"));
        String routeHeader = decode(request.getHeader("X-Kopds-Ui-Route"));
        String route = (routeHeader != null && !routeHeader.isBlank()) ? routeHeader : request.getRequestURI();
        if (route == null || route.isBlank()) route = "/";

        String event = isUidl ? "rpc" : "page";
        String label = "";
        if (actionHeader != null && !actionHeader.isBlank()) {
            int sep = actionHeader.indexOf('|');
            if (sep > 0) {
                event = actionHeader.substring(0, sep).trim();
                label = actionHeader.substring(sep + 1).trim();
            } else {
                label = actionHeader.trim();
            }
        }
        String sanitizedLabel = TelemetrySanitizer.sanitize(label, 80);
        String cleanRoute = route.startsWith("/") ? route.substring(1) : route;
        if (cleanRoute.isBlank()) cleanRoute = "beranda";

        String spanName = !sanitizedLabel.isBlank()
                ? "ui." + event + " [" + cleanRoute + "] " + sanitizedLabel
                : (isUidl ? "ui.rpc [" + cleanRoute + "]" : "ui.page /" + (cleanRoute.equals("beranda") ? "" : cleanRoute));

        Span span = tracer.spanBuilder(spanName)
                .setSpanKind(SpanKind.SERVER)
                .startSpan();

        try (Scope ignored = span.makeCurrent()) {
            span.setAttribute("ui.event", event);
            span.setAttribute("ui.route", route);
            if (!sanitizedLabel.isBlank()) {
                span.setAttribute("ui.label", sanitizedLabel);
            }
            span.setAttribute("http.request.method", request.getMethod());
            attachAuthAttributes(span);

            filterChain.doFilter(request, response);

            span.setAttribute("http.response.status_code", response.getStatus());
            if (response.getStatus() >= 500) {
                span.setStatus(StatusCode.ERROR, "HTTP " + response.getStatus());
            }
        } catch (Throwable ex) {
            span.setStatus(StatusCode.ERROR, TelemetrySanitizer.sanitize(ex.getMessage()));
            span.recordException(ex);
            throw ex;
        } finally {
            span.end();
        }
    }

    private void attachAuthAttributes(Span span) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || "anonymousUser".equals(auth.getPrincipal())) {
            return;
        }
        String user = auth.getName();
        if (user != null && !user.isBlank()) {
            span.setAttribute("enduser.id", user);
        }
        String role = auth.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .findFirst()
                .orElse("");
        if (!role.isBlank()) {
            span.setAttribute("enduser.role", role);
        }
    }

    private String decode(String raw) {
        if (raw == null || raw.isBlank()) return "";
        try {
            return URLDecoder.decode(raw, StandardCharsets.UTF_8);
        } catch (IllegalArgumentException ignored) {
            return raw;
        }
    }
}
