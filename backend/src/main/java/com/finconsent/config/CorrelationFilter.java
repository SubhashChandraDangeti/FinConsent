package com.finconsent.config;

import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.util.UUID;
import org.slf4j.*;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class CorrelationFilter extends OncePerRequestFilter {
  protected void doFilterInternal(
      HttpServletRequest req, HttpServletResponse res, FilterChain chain)
      throws ServletException, IOException {
    String id = req.getHeader("X-Correlation-ID");
    if (id == null || !id.matches("[a-zA-Z0-9-]{1,64}")) id = UUID.randomUUID().toString();
    MDC.put("correlationId", id);
    res.setHeader("X-Correlation-ID", id);
    try {
      chain.doFilter(req, res);
    } finally {
      LoggerFactory.getLogger(getClass())
          .info(
              "correlationId={} method={} path={} status={}",
              id,
              req.getMethod(),
              req.getRequestURI(),
              res.getStatus());
      MDC.clear();
    }
  }
}
