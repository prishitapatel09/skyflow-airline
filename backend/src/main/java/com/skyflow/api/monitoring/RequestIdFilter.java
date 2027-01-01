package com.skyflow.api.monitoring;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Gives every request a tracking number, like a parcel (Phase 13). It appears:
 *   - on every log line written while working on this request (see logging.pattern.correlation)
 *   - in nginx's log, because nginx makes the number and passes it on
 *   - in the answer, as the header X-Request-Id
 * So "it failed, the number was abc..." is enough to find everything that happened.
 *
 * Runs before all other filters, so their log lines have the number too.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RequestIdFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-Request-Id";
    static final String MDC_KEY = "requestId";

    private static final Logger log = LoggerFactory.getLogger(RequestIdFilter.class);
    // Anyone can send this header, so only accept a harmless one (no line breaks that fake log lines)
    private static final Pattern SAFE = Pattern.compile("[A-Za-z0-9-]{8,64}");
    private static final long SLOW_MS = 1_000;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String given = request.getHeader(HEADER);
        String id = given != null && SAFE.matcher(given).matches()
                ? given
                : UUID.randomUUID().toString().replace("-", "");
        long start = System.nanoTime();
        MDC.put(MDC_KEY, id); // this thread's log lines carry it from now on
        response.setHeader(HEADER, id);
        try {
            chain.doFilter(request, response);
        } finally {
            long ms = (System.nanoTime() - start) / 1_000_000;
            if (response.getStatus() >= 500 || ms >= SLOW_MS) {
                // The path only: what follows the "?" can be a customer's last name
                log.warn("{} {} -> {} in {} ms", request.getMethod(), request.getRequestURI(), response.getStatus(), ms);
            }
            MDC.remove(MDC_KEY); // the thread is reused for the next customer
        }
    }
}
