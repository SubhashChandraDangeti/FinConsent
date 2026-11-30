package com.finconsent.exception;

import jakarta.servlet.http.HttpServletRequest;
import java.time.Instant;
import java.util.Map;
import org.slf4j.*;
import org.springframework.http.*;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;

@RestControllerAdvice
public class ApiErrors {
  private static final Logger log = LoggerFactory.getLogger(ApiErrors.class);

  public static Map<String, Object> body(int status, String message) {
    return Map.of(
        "timestamp",
        Instant.now().toString(),
        "status",
        status,
        "message",
        message,
        "correlationId",
        java.util.Objects.toString(MDC.get("correlationId"), "unknown"));
  }

  @ExceptionHandler(ApiException.class)
  public ResponseEntity<?> business(ApiException ex) {
    return ResponseEntity.status(ex.status).body(body(ex.status.value(), ex.getMessage()));
  }

  @ExceptionHandler({
    MethodArgumentNotValidException.class,
    org.springframework.http.converter.HttpMessageNotReadableException.class,
    org.springframework.web.method.annotation.MethodArgumentTypeMismatchException.class,
    org.springframework.web.bind.MissingRequestHeaderException.class,
    jakarta.validation.ConstraintViolationException.class
  })
  public ResponseEntity<?> input(Exception ex) {
    return ResponseEntity.badRequest()
        .body(body(400, "Invalid input; check required fields, values and date ranges"));
  }

  @ExceptionHandler(org.springframework.security.access.AccessDeniedException.class)
  public ResponseEntity<?> denied(Exception ex) {
    return ResponseEntity.status(403).body(body(403, "Access denied"));
  }

  @ExceptionHandler(org.springframework.dao.DataIntegrityViolationException.class)
  public ResponseEntity<?> duplicate(Exception ex) {
    return ResponseEntity.status(409).body(body(409, "Conflicting or duplicate resource"));
  }

  @ExceptionHandler(org.springframework.web.HttpRequestMethodNotSupportedException.class)
  public ResponseEntity<?> wrongMethod(org.springframework.web.HttpRequestMethodNotSupportedException ex) {
    return ResponseEntity.status(HttpStatus.METHOD_NOT_ALLOWED).headers(ex.getHeaders())
        .body(body(405, "HTTP method not allowed"));
  }

  @ExceptionHandler(org.springframework.web.HttpMediaTypeNotSupportedException.class)
  public ResponseEntity<?> wrongMediaType(org.springframework.web.HttpMediaTypeNotSupportedException ex) {
    return ResponseEntity.status(HttpStatus.UNSUPPORTED_MEDIA_TYPE).headers(ex.getHeaders())
        .body(body(415, "Unsupported content type"));
  }

  @ExceptionHandler(Exception.class)
  public ResponseEntity<?> unexpected(Exception ex, HttpServletRequest request) {
    log.error(
        "event=unexpected_error path={} type={}",
        request.getRequestURI(),
        ex.getClass().getSimpleName());
    return ResponseEntity.internalServerError().body(body(500, "Unexpected server error"));
  }
}
