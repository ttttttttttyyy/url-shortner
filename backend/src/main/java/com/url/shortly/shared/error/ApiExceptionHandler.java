package com.url.shortly.shared.error;


import java.net.URI;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import com.url.shortly.shared.error.exceptions.AccountUnavailableException;
import com.url.shortly.shared.error.exceptions.AdminResourceNotFoundException;
import com.url.shortly.shared.error.exceptions.AliasNotAllowedException;
import com.url.shortly.shared.error.exceptions.EmailAlreadyRegisteredException;
import com.url.shortly.shared.error.exceptions.EmailDeliveryException;
import com.url.shortly.shared.error.exceptions.IncorrectLinkPasswordException;
import com.url.shortly.shared.error.exceptions.InvalidAdminActionException;
import com.url.shortly.shared.error.exceptions.InvalidAliasException;
import com.url.shortly.shared.error.exceptions.IncorrectCurrentPasswordException;
import com.url.shortly.shared.error.exceptions.InvalidCredentialsException;
import com.url.shortly.shared.error.exceptions.InvalidExpiryException;
import com.url.shortly.shared.error.exceptions.InvalidLinkPasswordException;
import com.url.shortly.shared.error.exceptions.InvalidLinkUpdateException;
import com.url.shortly.shared.error.exceptions.InvalidPasswordException;
import com.url.shortly.shared.error.exceptions.InvalidProfileException;
import com.url.shortly.shared.error.exceptions.InvalidReportException;
import com.url.shortly.shared.error.exceptions.InvalidVerificationCodeException;
import com.url.shortly.shared.error.exceptions.InvalidUrlException;
import com.url.shortly.shared.error.exceptions.LinkNotProtectedException;
import com.url.shortly.shared.error.exceptions.LinkNotFoundException;
import com.url.shortly.shared.error.exceptions.LinkNotVerifiableException;
import com.url.shortly.shared.error.exceptions.PlanQuotaExceededException;
import com.url.shortly.shared.error.exceptions.PayPalException;
import com.url.shortly.shared.error.exceptions.PasswordNotAllowedException;
import com.url.shortly.shared.error.exceptions.RateLimitExceededException;
import com.url.shortly.shared.error.exceptions.ShortCodeConflictException;
import com.url.shortly.shared.error.exceptions.ShortCodeGenerationException;
import com.url.shortly.shared.error.exceptions.StatusChangeNotAllowedException;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Single RFC 9457 error contract for the whole API (FR-20).
 *
 * <p>Every handler funnels through {@link #problem} and {@link #response}, so
 * all failures carry {@code type}, {@code title}, {@code status},
 * {@code detail}, {@code instance} and {@code Cache-Control: no-store}.
 * Endpoint-specific headers (WWW-Authenticate, Retry-After, Set-Cookie,
 * Allow) and properties (policy, limit, incidentId) are added on top of that
 * common shape. Unexpected failures are logged with an incident id and never
 * expose internal messages or stack traces to the client.
 */
@RestControllerAdvice
public class ApiExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);
    private static final URI PROBLEM_TYPE = URI.create("about:blank");

    // 400 — validation and malformed input
    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<ProblemDetail> invalidBody(MethodArgumentNotValidException ex,
                                               HttpServletRequest request) {
        String detail = ex.getBindingResult().getFieldErrors().stream()
                .map(error -> error.getField() + " " + error.getDefaultMessage())
                .findFirst()
                .orElse("Request body failed validation");
        return problemResponse(HttpStatus.BAD_REQUEST, "Invalid request", detail, request);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<ProblemDetail> unreadableBody(HttpMessageNotReadableException ex,
                                                  HttpServletRequest request) {
        return problemResponse(HttpStatus.BAD_REQUEST, "Invalid request",
                "Malformed request body", request);
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    ResponseEntity<ProblemDetail> typeMismatch(MethodArgumentTypeMismatchException ex,
                                               HttpServletRequest request) {
        return problemResponse(HttpStatus.BAD_REQUEST, "Invalid request parameter",
                "Invalid value for " + ex.getName(), request);
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    ResponseEntity<ProblemDetail> missingParameter(
            MissingServletRequestParameterException ex, HttpServletRequest request) {
        return problemResponse(HttpStatus.BAD_REQUEST, "Invalid request",
                "Required request parameter '" + ex.getParameterName() + "' is missing", request);
    }

    @ExceptionHandler(MissingRequestHeaderException.class)
    ResponseEntity<ProblemDetail> missingHeader(
            MissingRequestHeaderException ex, HttpServletRequest request) {
        return problemResponse(HttpStatus.BAD_REQUEST, "Invalid request",
                "Required header '" + ex.getHeaderName() + "' is missing", request);
    }

    @ExceptionHandler(InvalidAdminActionException.class)
    ResponseEntity<ProblemDetail> invalidAdminAction(
            InvalidAdminActionException ex, HttpServletRequest request) {
        return problemResponse(HttpStatus.BAD_REQUEST, "Invalid request", ex.getMessage(), request);
    }

    @ExceptionHandler(InvalidLinkPasswordException.class)
    ResponseEntity<ProblemDetail> invalidLinkPassword(
            InvalidLinkPasswordException ex, HttpServletRequest request) {
        return problemResponse(HttpStatus.BAD_REQUEST, "Invalid link password",
                ex.getMessage(), request);
    }

    @ExceptionHandler(InvalidPasswordException.class)
    ResponseEntity<ProblemDetail> invalidPassword(InvalidPasswordException ex,
                                                  HttpServletRequest request) {
        return problemResponse(HttpStatus.BAD_REQUEST, "Invalid password",
                ex.getMessage(), request);
    }

    @ExceptionHandler(InvalidProfileException.class)
    ResponseEntity<ProblemDetail> invalidProfile(InvalidProfileException ex,
                                                 HttpServletRequest request) {
        return problemResponse(HttpStatus.BAD_REQUEST, "Invalid request",
                ex.getMessage(), request);
    }

    @ExceptionHandler(InvalidVerificationCodeException.class)
    ResponseEntity<ProblemDetail> invalidVerificationCode(
            InvalidVerificationCodeException ex, HttpServletRequest request) {
        return problemResponse(HttpStatus.BAD_REQUEST, "Invalid verification code",
                ex.getMessage(), request);
    }

    @ExceptionHandler(LinkNotProtectedException.class)
    ResponseEntity<ProblemDetail> linkNotProtected(LinkNotProtectedException ex,
                                                   HttpServletRequest request) {
        return problemResponse(HttpStatus.BAD_REQUEST, "Link not protected",
                ex.getMessage(), request);
    }

    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<ProblemDetail> responseStatus(ResponseStatusException ex,
                                                 HttpServletRequest request) {
        HttpStatusCode code = ex.getStatusCode();
        HttpStatus resolved = HttpStatus.resolve(code.value());
        ProblemDetail detail = problem(code,
                resolved == null ? "Request failed" : resolved.getReasonPhrase(),
                ex.getReason(), request);
        return response(code, detail);
    }

    // 401 — authentication
    @ExceptionHandler(InvalidCredentialsException.class)
    ResponseEntity<ProblemDetail> invalidCredentials(
            InvalidCredentialsException ex, HttpServletRequest request) {
        ProblemDetail detail = problem(HttpStatus.UNAUTHORIZED, "Invalid credentials",
                ex.getMessage(), request);
        return builder(HttpStatus.UNAUTHORIZED)
                .headers(headers -> headers.set(
                        HttpHeaders.WWW_AUTHENTICATE, "Bearer realm=\"shortly\""))
                .body(detail);
    }

    @ExceptionHandler(AccountUnavailableException.class)
    ResponseEntity<ProblemDetail> accountUnavailable(
            AccountUnavailableException ex, HttpServletRequest request) {
        ProblemDetail detail = problem(HttpStatus.UNAUTHORIZED, "Authentication required",
                ex.getMessage(), request);
        return builder(HttpStatus.UNAUTHORIZED)
                .headers(headers -> headers.set(
                        HttpHeaders.WWW_AUTHENTICATE, "Bearer realm=\"shortly\""))
                .body(detail);
    }

    @ExceptionHandler(IncorrectLinkPasswordException.class)
    ResponseEntity<ProblemDetail> incorrectLinkPassword(
            IncorrectLinkPasswordException ex, HttpServletRequest request) {
        return problemResponse(HttpStatus.UNAUTHORIZED, "Incorrect password",
                ex.getMessage(), request);
    }

    // 403 — authorization / entitlement
    @ExceptionHandler(PasswordNotAllowedException.class)
    ResponseEntity<ProblemDetail> passwordNotAllowed(
            PasswordNotAllowedException ex, HttpServletRequest request) {
        return problemResponse(HttpStatus.FORBIDDEN, "Password protection not available",
                ex.getMessage(), request);
    }

    @ExceptionHandler(AliasNotAllowedException.class)
    ResponseEntity<ProblemDetail> aliasNotAllowed(AliasNotAllowedException ex,
                                                  HttpServletRequest request) {
        return problemResponse(HttpStatus.FORBIDDEN, "Custom aliases require the paid plan",
                ex.getMessage(), request);
    }

    @ExceptionHandler(IncorrectCurrentPasswordException.class)
    ResponseEntity<ProblemDetail> incorrectCurrentPassword(
            IncorrectCurrentPasswordException ex, HttpServletRequest request) {
        return problemResponse(HttpStatus.FORBIDDEN, "Incorrect password",
                ex.getMessage(), request);
    }

    @ExceptionHandler(StatusChangeNotAllowedException.class)
    ResponseEntity<ProblemDetail> statusChangeNotAllowed(
            StatusChangeNotAllowedException ex, HttpServletRequest request) {
        return problemResponse(HttpStatus.FORBIDDEN, "Status change not allowed",
                ex.getMessage(), request);
    }

    @ExceptionHandler(PlanQuotaExceededException.class)
    ResponseEntity<ProblemDetail> planQuotaExceeded(
            PlanQuotaExceededException ex, HttpServletRequest request) {
        ProblemDetail detail = problem(HttpStatus.FORBIDDEN, "Plan limit reached",
                ex.getMessage(), request);
        detail.setProperty("limit", ex.limit());
        return response(HttpStatus.FORBIDDEN, detail);
    }

    // 404 — missing resources
    @ExceptionHandler(LinkNotFoundException.class)
    ResponseEntity<ProblemDetail> linkNotFound(LinkNotFoundException ex,
                                               HttpServletRequest request) {
        return problemResponse(HttpStatus.NOT_FOUND, "Link not found", ex.getMessage(), request);
    }

    @ExceptionHandler(AdminResourceNotFoundException.class)
    ResponseEntity<ProblemDetail> adminResourceNotFound(
            AdminResourceNotFoundException ex, HttpServletRequest request) {
        return problemResponse(HttpStatus.NOT_FOUND, "Resource not found",
                ex.getMessage(), request);
    }

    /** Static/unmapped paths are framework 404s, never internal failures. */
    @ExceptionHandler(NoResourceFoundException.class)
    ResponseEntity<ProblemDetail> noResource(NoResourceFoundException ex,
                                             HttpServletRequest request) {
        return problemResponse(HttpStatus.NOT_FOUND, "Resource not found",
                "The requested resource does not exist.", request);
    }

    // 409 — conflicts
    @ExceptionHandler(ShortCodeConflictException.class)
    ResponseEntity<ProblemDetail> conflict(ShortCodeConflictException ex,
                                           HttpServletRequest request) {
        return problemResponse(HttpStatus.CONFLICT, "Short code already taken",
                ex.getMessage(), request);
    }

    @ExceptionHandler(EmailAlreadyRegisteredException.class)
    ResponseEntity<ProblemDetail> emailAlreadyRegistered(
            EmailAlreadyRegisteredException ex, HttpServletRequest request) {
        return problemResponse(HttpStatus.CONFLICT, "Email already registered",
                ex.getMessage(), request);
    }

    @ExceptionHandler(OptimisticLockingFailureException.class)
    ResponseEntity<ProblemDetail> concurrentModification(
            OptimisticLockingFailureException ex, HttpServletRequest request) {
        return problemResponse(HttpStatus.CONFLICT, "Concurrent modification",
                "The link was changed by another request. Reload it and retry.", request);
    }

    // 405 / 415 — framework method and media type errors
    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    ResponseEntity<ProblemDetail> methodNotSupported(
            HttpRequestMethodNotSupportedException ex, HttpServletRequest request) {
        String detail = ex.getMethod() + " is not supported for this resource";
        ResponseEntity.BodyBuilder responseBuilder = builder(HttpStatus.METHOD_NOT_ALLOWED);
        if (ex.getSupportedHttpMethods() != null) {
            responseBuilder.headers(headers -> headers.setAllow(ex.getSupportedHttpMethods()));
        }
        return responseBuilder.body(
                problem(HttpStatus.METHOD_NOT_ALLOWED, "Method not allowed", detail, request));
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    ResponseEntity<ProblemDetail> mediaTypeNotSupported(
            HttpMediaTypeNotSupportedException ex, HttpServletRequest request) {
        String detail = "Content-Type '" + ex.getContentType() + "' is not supported";
        return problemResponse(HttpStatus.UNSUPPORTED_MEDIA_TYPE,
                "Unsupported media type", detail, request);
    }

    // 422 — semantically invalid but well-formed input
    @ExceptionHandler(InvalidUrlException.class)
    ResponseEntity<ProblemDetail> invalidUrl(InvalidUrlException ex,
                                             HttpServletRequest request) {
        return problemResponse(HttpStatus.UNPROCESSABLE_CONTENT, "Invalid destination URL",
                ex.getMessage(), request);
    }

    @ExceptionHandler(InvalidExpiryException.class)
    ResponseEntity<ProblemDetail> invalidExpiry(InvalidExpiryException ex,
                                                HttpServletRequest request) {
        return problemResponse(HttpStatus.UNPROCESSABLE_CONTENT, "Invalid expiration",
                ex.getMessage(), request);
    }

    @ExceptionHandler(InvalidAliasException.class)
    ResponseEntity<ProblemDetail> invalidAlias(InvalidAliasException ex,
                                               HttpServletRequest request) {
        return problemResponse(HttpStatus.UNPROCESSABLE_CONTENT, "Invalid alias",
                ex.getMessage(), request);
    }

    @ExceptionHandler(InvalidLinkUpdateException.class)
    ResponseEntity<ProblemDetail> invalidLinkUpdate(
            InvalidLinkUpdateException ex, HttpServletRequest request) {
        return problemResponse(HttpStatus.UNPROCESSABLE_CONTENT, "Invalid link update",
                ex.getMessage(), request);
    }

    @ExceptionHandler(InvalidReportException.class)
    ResponseEntity<ProblemDetail> invalidReport(InvalidReportException ex,
                                                HttpServletRequest request) {
        return problemResponse(HttpStatus.UNPROCESSABLE_CONTENT, "Invalid report",
                ex.getMessage(), request);
    }

    @ExceptionHandler(LinkNotVerifiableException.class)
    ResponseEntity<ProblemDetail> linkNotVerifiable(
            LinkNotVerifiableException ex, HttpServletRequest request) {
        return problemResponse(HttpStatus.UNPROCESSABLE_CONTENT, "Link not verifiable",
                ex.getMessage(), request);
    }

    // 429 — throttling
    @ExceptionHandler(RateLimitExceededException.class)
    ResponseEntity<ProblemDetail> rateLimited(RateLimitExceededException ex,
                                              HttpServletRequest request) {
        ProblemDetail detail = problem(HttpStatus.TOO_MANY_REQUESTS, "Too many requests",
                ex.getMessage(), request);
        detail.setProperty("policy", ex.policy());
        return builder(HttpStatus.TOO_MANY_REQUESTS)
                .header(HttpHeaders.RETRY_AFTER, Long.toString(ex.retryAfterSeconds()))
                .body(detail);
    }

    // 502 / 503 — upstream or resource exhaustion
    @ExceptionHandler(PayPalException.class)
    ResponseEntity<ProblemDetail> paypalFailure(PayPalException ex,
                                                HttpServletRequest request) {
        return problemResponse(HttpStatus.BAD_GATEWAY, "Payment provider unavailable",
                ex.getMessage(), request);
    }

    @ExceptionHandler(EmailDeliveryException.class)
    ResponseEntity<ProblemDetail> emailDeliveryFailed(EmailDeliveryException ex,
                                                      HttpServletRequest request) {
        return problemResponse(HttpStatus.BAD_GATEWAY, "Email delivery unavailable",
                ex.getMessage(), request);
    }

    @ExceptionHandler(ShortCodeGenerationException.class)
    ResponseEntity<ProblemDetail> exhausted(ShortCodeGenerationException ex,
                                            HttpServletRequest request) {
        return problemResponse(HttpStatus.SERVICE_UNAVAILABLE,
                "Could not allocate a short code", ex.getMessage(), request);
    }

    /** Last resort: safe client message, correlated server-side log. */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ProblemDetail> unexpected(Exception ex, HttpServletRequest request) {
        // Security failures must reach the filter-chain handlers, not become a
        // 500 when method security is added to a controller later.
        if (ex instanceof AccessDeniedException || ex instanceof AuthenticationException) {
            throw (RuntimeException) ex;
        }

        String incidentId = UUID.randomUUID().toString();
        log.error("Unhandled exception [incidentId={}] {} {}",
                incidentId, request.getMethod(), request.getRequestURI(), ex);

        ProblemDetail detail = problem(HttpStatus.INTERNAL_SERVER_ERROR,
                "Internal server error",
                "An unexpected error occurred. Quote the incident id when reporting this.",
                request);
        detail.setProperty("incidentId", incidentId);
        return response(HttpStatus.INTERNAL_SERVER_ERROR, detail);
    }

    private ProblemDetail problem(HttpStatusCode status, String title, String detail,
                                  HttpServletRequest request) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setTitle(title);
        problem.setType(PROBLEM_TYPE);
        problem.setInstance(instanceOf(request));
        return problem;
    }

    /** Never let a malformed request URI turn an error response into a new error. */
    private static URI instanceOf(HttpServletRequest request) {
        try {
            return URI.create(request.getRequestURI());
        } catch (IllegalArgumentException ex) {
            return URI.create("/");
        }
    }

    private ResponseEntity.BodyBuilder builder(HttpStatusCode status) {
        return ResponseEntity.status(status).cacheControl(CacheControl.noStore());
    }

    private ResponseEntity<ProblemDetail> response(HttpStatusCode status, ProblemDetail detail) {
        return builder(status).body(detail);
    }

    private ResponseEntity<ProblemDetail> problemResponse(
            HttpStatus status, String title, String detail, HttpServletRequest request) {
        return response(status, problem(status, title, detail, request));
    }
}
