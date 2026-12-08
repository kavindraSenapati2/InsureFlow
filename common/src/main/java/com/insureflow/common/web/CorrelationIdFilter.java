package com.insureflow.common.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.web.filter.OncePerRequestFilter;
import java.io.IOException;
import java.util.UUID;

/**
 * Ensures every HTTP request carries a correlation ID in SLF4J MDC and response headers.
 */
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class CorrelationIdFilter extends OncePerRequestFilter {

    private static final int MAX_CORRELATION_ID_LENGTH = 128;

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        String incoming = request.getHeader(InsureFlowHeaders.CORRELATION_ID_HEADER);
        String correlationId = sanitizeOrGenerate(incoming);

        MDC.put(InsureFlowHeaders.MDC_CORRELATION_ID, correlationId);
        response.setHeader(InsureFlowHeaders.CORRELATION_ID_HEADER, correlationId);
        try {
            filterChain.doFilter(request, response);
        } finally {
            MDC.remove(InsureFlowHeaders.MDC_CORRELATION_ID);
            MDC.remove(InsureFlowHeaders.MDC_USER_ID);
        }
    }

    private String sanitizeOrGenerate(String raw) {
        if (raw == null) {
            return UUID.randomUUID().toString();
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty() || trimmed.length() > MAX_CORRELATION_ID_LENGTH) {
            return UUID.randomUUID().toString();
        }
        // Strip control characters to prevent log injection
        String sanitized = trimmed.replaceAll("[\\r\\n\\t]", "");
        return sanitized.isEmpty() ? UUID.randomUUID().toString() : sanitized;
    }
}
