package com.orbitaldeck.exception;

import com.orbitaldeck.client.NasaApiClientInterceptor;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.ratelimiter.RequestNotPermitted;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.net.URI;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final long DEFAULT_RETRY_AFTER_SECONDS = 60L;

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ProblemDetail> handleMethodArgumentNotValid(
            MethodArgumentNotValidException ex,
            HttpServletRequest request
    ) {
        Map<String, String> fieldErrors = new LinkedHashMap<>();
        for (FieldError error : ex.getBindingResult().getFieldErrors()) {
            fieldErrors.putIfAbsent(
                    error.getField(),
                    Optional.ofNullable(error.getDefaultMessage()).orElse("Invalid value")
            );
        }

        ProblemDetail problem = buildProblemDetail(
                HttpStatus.BAD_REQUEST,
                "urn:orbitaldeck:problem:validation-error",
                "Validation Failed",
                "One or more request fields failed validation.",
                request
        );
        problem.setProperty("errors", fieldErrors);
        return ResponseEntity.badRequest().body(problem);
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ProblemDetail> handleConstraintViolation(
            ConstraintViolationException ex,
            HttpServletRequest request
    ) {
        Map<String, String> violations = new LinkedHashMap<>();
        for (ConstraintViolation<?> violation : ex.getConstraintViolations()) {
            violations.putIfAbsent(
                    violation.getPropertyPath().toString(),
                    violation.getMessage()
            );
        }

        ProblemDetail problem = buildProblemDetail(
                HttpStatus.BAD_REQUEST,
                "urn:orbitaldeck:problem:constraint-violation",
                "Constraint Violation",
                "One or more request parameters failed validation.",
                request
        );
        problem.setProperty("errors", violations);
        return ResponseEntity.badRequest().body(problem);
    }

    @ExceptionHandler(BadRequestException.class)
    public ResponseEntity<ProblemDetail> handleBadRequest(
            BadRequestException ex,
            HttpServletRequest request
    ) {
        ProblemDetail problem = buildProblemDetail(
                HttpStatus.BAD_REQUEST,
                "urn:orbitaldeck:problem:bad-request",
                "Bad Request",
                ex.getMessage(),
                request
        );
        return ResponseEntity.badRequest().body(problem);
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ProblemDetail> handleTypeMismatch(
            MethodArgumentTypeMismatchException ex,
            HttpServletRequest request
    ) {
        ProblemDetail problem = buildProblemDetail(
                HttpStatus.BAD_REQUEST,
                "urn:orbitaldeck:problem:invalid-parameter",
                "Invalid Request Parameter",
                "Parameter '" + ex.getName() + "' has invalid value '" + ex.getValue() + "'.",
                request
        );
        return ResponseEntity.badRequest().body(problem);
    }

    @ExceptionHandler({ResourceNotFoundException.class, HttpClientErrorException.NotFound.class})
    public ResponseEntity<ProblemDetail> handleNotFound(
            RuntimeException ex,
            HttpServletRequest request
    ) {
        String detail = ex instanceof ResourceNotFoundException
                ? ex.getMessage()
                : "Requested upstream resource was not found.";
        ProblemDetail problem = buildProblemDetail(
                HttpStatus.NOT_FOUND,
                "urn:orbitaldeck:problem:not-found",
                "Resource Not Found",
                detail,
                request
        );
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(problem);
    }

    @ExceptionHandler(DuplicateWatchlistItemException.class)
    public ResponseEntity<ProblemDetail> handleDuplicateWatchlistItem(
            DuplicateWatchlistItemException ex,
            HttpServletRequest request
    ) {
        ProblemDetail problem = buildProblemDetail(
                HttpStatus.CONFLICT,
                "urn:orbitaldeck:problem:duplicate-watchlist-item",
                "Watchlist Item Already Exists",
                ex.getMessage(),
                request
        );
        return ResponseEntity.status(HttpStatus.CONFLICT).body(problem);
    }

    @ExceptionHandler(DuplicateEmailException.class)
    public ResponseEntity<ProblemDetail> handleDuplicateEmail(
            DuplicateEmailException ex,
            HttpServletRequest request
    ) {
        ProblemDetail problem = buildProblemDetail(
                HttpStatus.CONFLICT,
                "urn:orbitaldeck:problem:duplicate-email",
                "Email Already Registered",
                ex.getMessage(),
                request
        );
        return ResponseEntity.status(HttpStatus.CONFLICT).body(problem);
    }

    @ExceptionHandler({
            InvalidCredentialsException.class,
            BadCredentialsException.class,
            AuthenticationException.class
    })
    public ResponseEntity<ProblemDetail> handleAuthenticationFailure(
            RuntimeException ex,
            HttpServletRequest request
    ) {
        ProblemDetail problem = buildProblemDetail(
                HttpStatus.UNAUTHORIZED,
                "urn:orbitaldeck:problem:authentication-failed",
                "Authentication Failed",
                ex.getMessage() != null ? ex.getMessage() : "Authentication failed.",
                request
        );
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(problem);
    }

    @ExceptionHandler(AuthRateLimitException.class)
    public ResponseEntity<ProblemDetail> handleAuthRateLimit(
            AuthRateLimitException ex,
            HttpServletRequest request
    ) {
        long retryAfter = ex.getRetryAfterSeconds();
        ProblemDetail problem = buildProblemDetail(
                HttpStatus.TOO_MANY_REQUESTS,
                "urn:orbitaldeck:problem:auth-rate-limited",
                "Too Many Authentication Attempts",
                ex.getMessage(),
                request
        );
        problem.setProperty("retryAfter", retryAfter);
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                .header(HttpHeaders.RETRY_AFTER, String.valueOf(retryAfter))
                .body(problem);
    }

    @ExceptionHandler(UpstreamRateLimitException.class)
    public ResponseEntity<ProblemDetail> handleUpstreamRateLimit(
            UpstreamRateLimitException ex,
            HttpServletRequest request
    ) {
        long retryAfter = ex.getRetryAfterSeconds();
        String formatted = NasaApiClientInterceptor.formatRetryDuration(retryAfter);
        String detail = (ex.getMessage() != null && ex.getMessage().contains("Try again in"))
                ? ex.getMessage()
                : "NASA API quota reached. Try again in " + formatted + ".";
        ProblemDetail problem = buildProblemDetail(
                HttpStatus.SERVICE_UNAVAILABLE,
                "urn:orbitaldeck:problem:upstream-rate-limited",
                "Upstream Rate Limit Exceeded",
                detail,
                request
        );
        problem.setProperty("retryAfter", retryAfter);
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .header(HttpHeaders.RETRY_AFTER, String.valueOf(retryAfter))
                .body(problem);
    }

    @ExceptionHandler(HttpClientErrorException.TooManyRequests.class)
    public ResponseEntity<ProblemDetail> handleHttpTooManyRequests(
            HttpClientErrorException.TooManyRequests ex,
            HttpServletRequest request
    ) {
        long retrySeconds = DEFAULT_RETRY_AFTER_SECONDS;
        String rawRetryAfter = Optional.ofNullable(ex.getResponseHeaders())
                .map(headers -> headers.getFirst(HttpHeaders.RETRY_AFTER))
                .filter(value -> !value.isBlank())
                .orElse(null);
        if (rawRetryAfter != null) {
            try {
                long parsed = Long.parseLong(rawRetryAfter.trim());
                if (parsed > 0) {
                    retrySeconds = parsed;
                }
            } catch (NumberFormatException ignored) {
                retrySeconds = DEFAULT_RETRY_AFTER_SECONDS;
            }
        }
        String retryAfterHeader = String.valueOf(retrySeconds);

        ProblemDetail problem = buildProblemDetail(
                HttpStatus.SERVICE_UNAVAILABLE,
                "urn:orbitaldeck:problem:upstream-rate-limited",
                "Upstream Rate Limit Exceeded",
                "NASA API quota reached. Try again in "
                        + NasaApiClientInterceptor.formatRetryDuration(retrySeconds) + ".",
                request
        );
        problem.setProperty("retryAfter", retryAfterHeader);
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .header(HttpHeaders.RETRY_AFTER, retryAfterHeader)
                .body(problem);
    }

    @ExceptionHandler(CallNotPermittedException.class)
    public ResponseEntity<ProblemDetail> handleCircuitBreakerOpen(
            CallNotPermittedException ex,
            HttpServletRequest request
    ) {
        ProblemDetail problem = buildProblemDetail(
                HttpStatus.SERVICE_UNAVAILABLE,
                "urn:orbitaldeck:problem:circuit-breaker-open",
                "Upstream Telemetry Temporarily Unavailable",
                "Upstream telemetry circuit breaker is open. Please retry shortly.",
                request
        );
        problem.setProperty("circuitBreaker", ex.getCausingCircuitBreakerName());
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(problem);
    }

    @ExceptionHandler(RequestNotPermitted.class)
    public ResponseEntity<ProblemDetail> handleRateLimiterExhausted(
            RequestNotPermitted ex,
            HttpServletRequest request
    ) {
        ProblemDetail problem = buildProblemDetail(
                HttpStatus.SERVICE_UNAVAILABLE,
                "urn:orbitaldeck:problem:rate-limiter-exhausted",
                "Upstream Rate Limiter Exhausted",
                "NASA API quota reached. Try again in "
                        + NasaApiClientInterceptor.formatRetryDuration(DEFAULT_RETRY_AFTER_SECONDS) + ".",
                request
        );
        problem.setProperty("retryAfter", DEFAULT_RETRY_AFTER_SECONDS);
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .header(HttpHeaders.RETRY_AFTER, String.valueOf(DEFAULT_RETRY_AFTER_SECONDS))
                .body(problem);
    }

    @ExceptionHandler({
            HttpServerErrorException.class,
            ResourceAccessException.class,
            UpstreamServiceException.class,
            RestClientException.class
    })
    public ResponseEntity<ProblemDetail> handleUpstreamFailure(
            Exception ex,
            HttpServletRequest request
    ) {
        ProblemDetail problem = buildProblemDetail(
                HttpStatus.SERVICE_UNAVAILABLE,
                "urn:orbitaldeck:problem:upstream-unavailable",
                "Upstream Service Unavailable",
                "Upstream telemetry service is temporarily unavailable.",
                request
        );
        if (ex instanceof UpstreamServiceException upstreamEx && upstreamEx.getUpstreamStatus() != null) {
            problem.setProperty("upstreamStatus", upstreamEx.getUpstreamStatus().value());
        } else if (ex instanceof HttpServerErrorException serverEx) {
            problem.setProperty("upstreamStatus", serverEx.getStatusCode().value());
        }
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(problem);
    }

    private static ProblemDetail buildProblemDetail(
            HttpStatus status,
            String type,
            String title,
            String detail,
            HttpServletRequest request
    ) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setType(URI.create(type));
        problem.setTitle(title);
        problem.setInstance(URI.create(request.getRequestURI()));
        problem.setProperty("timestamp", Instant.now());
        return problem;
    }
}
