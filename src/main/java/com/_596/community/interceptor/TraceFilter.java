package com._596.community.interceptor;

import jakarta.servlet.*;
import jakarta.servlet.http.*;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerMapping;
import java.io.IOException;
import java.util.UUID;

@Component
@Slf4j
public class TraceFilter extends OncePerRequestFilter {
    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        String id = UUID.randomUUID().toString();
        long start = System.nanoTime();
        try (var ignored = MDC.putCloseable("traceId", id)) {
            response.setHeader("X-Trace-Id", id);
            try {
                chain.doFilter(request, response);
            } finally {
                long ms = (System.nanoTime() - start) / 1_000_000;
                var route = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
                var event = ms >= 1000 ? log.atWarn() : log.atInfo();
                event.log("{} {} status={} elapsedMs={}", request.getMethod(), route, response.getStatus(), ms);
            }
        }
    }
}
