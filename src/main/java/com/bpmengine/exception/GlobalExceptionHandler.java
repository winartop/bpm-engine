package com.bpmengine.exception;

import com.bpmengine.config.CorrelationIdFilter;
import com.bpmengine.entity.Application;
import com.fasterxml.jackson.databind.JsonMappingException;
import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.beans.TypeMismatchException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.ServletRequestBindingException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * RFC 7807 for every error (TRD §6.6). Extending ResponseEntityExceptionHandler keeps Spring's own
 * mapping of framework exceptions (missing header, bad JSON, type mismatch...) and funnels them
 * through {@link #createResponseEntity} so all problems carry correlationId and timestamp.
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

  private static final String TYPE_PREFIX = "urn:problem:bpm-engine:";
  private static final URI VALIDATION_ERROR = URI.create(TYPE_PREFIX + "validation-error");
  private static final URI BLANK = URI.create("about:blank");

  record FieldViolation(String field, String message) {}

  @ExceptionHandler(ApplicationNotFoundException.class)
  ResponseEntity<Object> handleNotFound(ApplicationNotFoundException ex, WebRequest request) {
    return problem(ex, HttpStatus.NOT_FOUND, "not-found", "Application not found", ex.getMessage(), request);
  }

  @ExceptionHandler(IllegalStateTransitionException.class)
  ResponseEntity<Object> handleInvalidState(IllegalStateTransitionException ex, WebRequest request) {
    return problem(ex, HttpStatus.CONFLICT, "invalid-state", "Invalid application state", ex.getMessage(), request);
  }

  @ExceptionHandler(IdempotencyKeyReuseException.class)
  ResponseEntity<Object> handleKeyReuse(IdempotencyKeyReuseException ex, WebRequest request) {
    return problem(
      ex,
      HttpStatus.UNPROCESSABLE_ENTITY,
      "idempotency-key-reuse",
      "Idempotency key reused",
      ex.getMessage(),
      request
    );
  }

  @ExceptionHandler(ObjectOptimisticLockingFailureException.class)
  ResponseEntity<Object> handleOptimisticLock(ObjectOptimisticLockingFailureException ex, WebRequest request) {
    return problem(
      ex,
      HttpStatus.CONFLICT,
      "concurrent-modification",
      "Concurrent modification",
      "The application was modified by another process; reload and retry",
      request
    );
  }

  @ExceptionHandler(Exception.class)
  ResponseEntity<Object> handleUnexpected(Exception ex, WebRequest request) {
    log.error("Unhandled exception", ex);
    ProblemDetail body = ProblemDetail.forStatusAndDetail(
      HttpStatus.INTERNAL_SERVER_ERROR,
      "An unexpected error occurred"
    );
    return handleExceptionInternal(ex, body, new HttpHeaders(), HttpStatus.INTERNAL_SERVER_ERROR, request);
  }

  @Override
  protected ResponseEntity<Object> handleMethodArgumentNotValid(
    MethodArgumentNotValidException ex,
    HttpHeaders headers,
    HttpStatusCode status,
    WebRequest request
  ) {
    ProblemDetail body = ex.getBody();
    body.setProperty(
      "errors",
      ex.getFieldErrors().stream().map(e -> new FieldViolation(e.getField(), e.getDefaultMessage())).toList()
    );
    return handleExceptionInternal(ex, body, headers, status, request);
  }

  @Override
  protected ResponseEntity<Object> handleHandlerMethodValidationException(
    HandlerMethodValidationException ex,
    HttpHeaders headers,
    HttpStatusCode status,
    WebRequest request
  ) {
    ProblemDetail body = ex.getBody();
    body.setProperty(
      "errors",
      ex
        .getParameterValidationResults()
        .stream()
        .flatMap(result ->
          result
            .getResolvableErrors()
            .stream()
            .map(e -> new FieldViolation(result.getMethodParameter().getParameterName(), e.getDefaultMessage()))
        )
        .toList()
    );
    return handleExceptionInternal(ex, body, headers, status, request);
  }

  @Override
  protected ResponseEntity<Object> handleServletRequestBindingException(
    ServletRequestBindingException ex,
    HttpHeaders headers,
    HttpStatusCode status,
    WebRequest request
  ) {
    if (ex instanceof MissingRequestHeaderException missing && ex instanceof ErrorResponse response) {
      addError(response.getBody(), missing.getHeaderName(), "is required");
    }
    return super.handleServletRequestBindingException(ex, headers, status, request);
  }

  @Override
  protected ResponseEntity<Object> handleTypeMismatch(
    TypeMismatchException ex,
    HttpHeaders headers,
    HttpStatusCode status,
    WebRequest request
  ) {
    if (ex instanceof MethodArgumentTypeMismatchException mismatch) {
      ProblemDetail body = ProblemDetail.forStatusAndDetail(status, "Invalid request parameter");
      addError(
        body,
        mismatch.getName().equals("idempotencyKey") ? "X-Idempotency-Key" : mismatch.getName(),
        "has an invalid format"
      );
      return handleExceptionInternal(ex, body, headers, status, request);
    }
    return super.handleTypeMismatch(ex, headers, status, request);
  }

  @Override
  protected ResponseEntity<Object> handleHttpMessageNotReadable(
    HttpMessageNotReadableException ex,
    HttpHeaders headers,
    HttpStatusCode status,
    WebRequest request
  ) {
    if (ex.getCause() instanceof JsonMappingException mapping && !mapping.getPath().isEmpty()) {
      ProblemDetail body = ProblemDetail.forStatusAndDetail(status, "Failed to read request");
      // Generic message on purpose: Jackson's own one quotes the input, which may be a national id.
      addError(
        body,
        mapping
          .getPath()
          .stream()
          .map(JsonMappingException.Reference::getFieldName)
          .filter(Objects::nonNull)
          .collect(Collectors.joining(".")),
        "has an invalid value"
      );
      return handleExceptionInternal(ex, body, headers, status, request);
    }
    return super.handleHttpMessageNotReadable(ex, headers, status, request);
  }

  private static void addError(ProblemDetail body, String field, String message) {
    body.setProperty("errors", List.of(new FieldViolation(field, message)));
  }

  @Override
  protected ResponseEntity<Object> createResponseEntity(
    Object body,
    HttpHeaders headers,
    HttpStatusCode status,
    WebRequest request
  ) {
    if (body instanceof ProblemDetail problem) {
      if (status.value() == HttpStatus.BAD_REQUEST.value() && BLANK.equals(problem.getType())) {
        problem.setType(VALIDATION_ERROR);
      }
      if (problem.getInstance() == null && request instanceof ServletWebRequest servlet) {
        problem.setInstance(URI.create(servlet.getRequest().getRequestURI()));
      }
      problem.setProperty("correlationId", MDC.get(CorrelationIdFilter.MDC_KEY));
      problem.setProperty("timestamp", Instant.now());
    }
    return super.createResponseEntity(body, headers, status, request);
  }

  private ResponseEntity<Object> problem(
    Exception ex,
    HttpStatus status,
    String type,
    String title,
    String detail,
    WebRequest request
  ) {
    ProblemDetail body = ProblemDetail.forStatusAndDetail(status, detail);
    body.setType(URI.create(TYPE_PREFIX + type));
    body.setTitle(title);
    return handleExceptionInternal(ex, body, new HttpHeaders(), status, request);
  }
}
