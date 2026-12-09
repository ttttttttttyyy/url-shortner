package com.url.shortly.identity.controller;

import java.net.URI;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.url.shortly.identity.dto.AuthResponse;
import com.url.shortly.identity.dto.ChangePasswordRequest;
import com.url.shortly.identity.dto.ConfirmEmailChangeRequest;
import com.url.shortly.identity.dto.LoginRequest;
import com.url.shortly.identity.dto.PasswordResetConfirmRequest;
import com.url.shortly.identity.dto.PasswordResetRequest;
import com.url.shortly.identity.dto.RegisterRequest;
import com.url.shortly.identity.dto.ResendCodeRequest;
import com.url.shortly.identity.dto.UpdateProfileRequest;
import com.url.shortly.identity.dto.UserProfile;
import com.url.shortly.identity.dto.VerifyEmailRequest;
import com.url.shortly.identity.service.AuthService;
import com.url.shortly.identity.support.AuthResult;
import com.url.shortly.identity.support.ClientMetadata;
import com.url.shortly.identity.support.RefreshCookieFactory;
import com.url.shortly.shared.error.exceptions.AccountUnavailableException;
import com.url.shortly.shared.error.exceptions.InvalidRefreshTokenException;
import com.url.shortly.shared.ratelimit.ClientIpResolver;
import com.url.shortly.shared.ratelimit.RateLimitScope;
import com.url.shortly.shared.ratelimit.RateLimited;
import com.url.shortly.shared.security.AuthenticatedUser;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

/**
 * FR-05 authentication, account settings and recovery endpoints.
 *
 * <p>Register and login return an access token in the body and set the opaque
 * refresh token as an {@code HttpOnly} cookie. Registration itself returns a
 * profile and a mailed code; the first session is created when that code is
 * verified. Refresh rotates the cookie; logout revokes the presented session.
 * Every auth response is marked {@code no-store}.
 */
@RestController
@RequestMapping("/api/v1/auth")
@Tag(name = "Authentication")
public class AuthController {

    private final AuthService authService;
    private final RefreshCookieFactory refreshCookies;
    private final ClientIpResolver clientIpResolver;

    public AuthController(AuthService authService,
                          RefreshCookieFactory refreshCookies,
                          ClientIpResolver clientIpResolver) {
        this.authService = authService;
        this.refreshCookies = refreshCookies;
        this.clientIpResolver = clientIpResolver;
    }

    @Operation(summary = "Register an account",
            description = "Creates an unverified account and mails a six-digit code. No session is issued yet.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Account created; verify the email to sign in"),
            @ApiResponse(responseCode = "400", description = "Malformed body or invalid password"),
            @ApiResponse(responseCode = "409", description = "Email already registered"),
            @ApiResponse(responseCode = "429", description = "Registration rate limit exceeded")
    })
    @RateLimited(RateLimitScope.AUTH_REGISTRATION)
    @PostMapping("/register")
    public ResponseEntity<UserProfile> register(
            @Valid @RequestBody RegisterRequest request,
            HttpServletRequest httpRequest) {

        return ResponseEntity.status(HttpStatus.CREATED)
                .cacheControl(CacheControl.noStore())
                .body(authService.register(request, metadata(httpRequest)));
    }

    @Operation(summary = "Verify a newly registered email",
            description = "Consumes the mailed code and returns a fresh session.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Email verified and signed in"),
            @ApiResponse(responseCode = "400", description = "Invalid or expired code"),
            @ApiResponse(responseCode = "401", description = "Account is unavailable")
    })
    @PostMapping("/verify-email")
    public ResponseEntity<AuthResponse> verifyEmail(
            @Valid @RequestBody VerifyEmailRequest request,
            HttpServletRequest httpRequest) {

        AuthResult result = authService.verifyEmail(request, metadata(httpRequest));
        return authResponse(HttpStatus.OK, result);
    }

    @Operation(summary = "Resend a verification code",
            description = "Always returns 202. Codes are throttled to one per 60 seconds.")
    @ApiResponses({@ApiResponse(responseCode = "202", description = "Request accepted")})
    @PostMapping("/verify-email/resend")
    public ResponseEntity<Void> resendVerification(@Valid @RequestBody ResendCodeRequest request) {
        authService.resendVerificationCode(request.email());
        return accepted();
    }

    @Operation(summary = "Sign in",
            description = "Only verified accounts can sign in.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Signed in"),
            @ApiResponse(responseCode = "400", description = "Malformed body"),
            @ApiResponse(responseCode = "401", description = "Invalid email, password or unverified account"),
            @ApiResponse(responseCode = "429", description = "Login rate limit exceeded")
    })
    @RateLimited(RateLimitScope.AUTH_LOGIN)
    @PostMapping("/login")
    public ResponseEntity<AuthResponse> login(
            @Valid @RequestBody LoginRequest request,
            HttpServletRequest httpRequest) {

        AuthResult result = authService.login(request, metadata(httpRequest));
        return authResponse(HttpStatus.OK, result);
    }

    @Operation(summary = "Rotate the refresh session",
            description = "Reads the refresh cookie, rotates it and returns a new access token.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Session rotated"),
            @ApiResponse(responseCode = "401", description = "Missing, expired or reused refresh cookie")
    })
    @PostMapping("/refresh")
    public ResponseEntity<AuthResponse> refresh(HttpServletRequest httpRequest) {
        AuthResult result = authService.refresh(readRefreshToken(httpRequest), metadata(httpRequest));
        return authResponse(HttpStatus.OK, result);
    }

    @Operation(summary = "Sign out",
            description = "Revokes the presented refresh session and clears the cookie.")
    @ApiResponses({@ApiResponse(responseCode = "204", description = "Signed out (idempotent)")})
    @PostMapping("/logout")
    public ResponseEntity<Void> logout(HttpServletRequest httpRequest) {
        authService.logout(readRefreshToken(httpRequest));

        return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, refreshCookies.clear().toString())
                .cacheControl(CacheControl.noStore())
                .build();
    }

    @Operation(summary = "Get the current profile")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Authenticated profile"),
            @ApiResponse(responseCode = "401", description = "Missing or invalid access token")
    })
    @SecurityRequirement(name = "bearerAuth")
    @GetMapping("/me")
    public ResponseEntity<UserProfile> me(
            @AuthenticationPrincipal AuthenticatedUser principal) {

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(authService.profile(requireUser(principal)));
    }

    @Operation(summary = "Update account details",
            description = "Blank email leaves it unchanged; a filled email starts a verified change.")
    @SecurityRequirement(name = "bearerAuth")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Updated profile"),
            @ApiResponse(responseCode = "400", description = "Invalid profile change"),
            @ApiResponse(responseCode = "401", description = "Authentication required"),
            @ApiResponse(responseCode = "409", description = "Email is already in use")
    })
    @PatchMapping("/me")
    public ResponseEntity<UserProfile> updateProfile(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @Valid @RequestBody UpdateProfileRequest request) {

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(authService.updateProfile(requireUser(principal), request));
    }

    @Operation(summary = "Confirm a pending email change",
            description = "Applies the pending address after its mailed code is confirmed.")
    @SecurityRequirement(name = "bearerAuth")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Email changed"),
            @ApiResponse(responseCode = "400", description = "No pending change or invalid code"),
            @ApiResponse(responseCode = "401", description = "Authentication required"),
            @ApiResponse(responseCode = "409", description = "Email is already in use")
    })
    @PostMapping("/verify-email/confirm-change")
    public ResponseEntity<UserProfile> confirmEmailChange(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @Valid @RequestBody ConfirmEmailChangeRequest request) {

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(authService.confirmEmailChange(requireUser(principal), request));
    }

    @Operation(summary = "Change the account password",
            description = "No code is needed while signed in. Other refresh sessions are revoked.")
    @SecurityRequirement(name = "bearerAuth")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "Password changed"),
            @ApiResponse(responseCode = "400", description = "Invalid password"),
            @ApiResponse(responseCode = "401", description = "Authentication required"),
            @ApiResponse(responseCode = "403", description = "Current password is incorrect")
    })
    @PostMapping("/change-password")
    public ResponseEntity<Void> changePassword(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @Valid @RequestBody ChangePasswordRequest request,
            HttpServletRequest httpRequest) {

        authService.changePassword(requireUser(principal), request, readRefreshToken(httpRequest));
        return ResponseEntity.noContent()
                .cacheControl(CacheControl.noStore())
                .build();
    }

    @Operation(summary = "Request a password-reset code",
            description = "Always returns 202, so account existence is not revealed.")
    @ApiResponses({@ApiResponse(responseCode = "202", description = "Request accepted")})
    @PostMapping("/password-reset/request")
    public ResponseEntity<Void> requestPasswordReset(
            @Valid @RequestBody PasswordResetRequest request) {
        authService.requestPasswordReset(request.email());
        return accepted();
    }

    @Operation(summary = "Resend a password-reset code",
            description = "Always returns 202; codes are throttled to one per 60 seconds.")
    @ApiResponses({@ApiResponse(responseCode = "202", description = "Request accepted")})
    @PostMapping("/password-reset/resend")
    public ResponseEntity<Void> resendPasswordReset(
            @Valid @RequestBody ResendCodeRequest request) {
        authService.resendPasswordReset(request.email());
        return accepted();
    }

    @Operation(summary = "Reset a password with the mailed code",
            description = "Revokes every refresh session for the account.")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "Password reset"),
            @ApiResponse(responseCode = "400", description = "Invalid code or password")
    })
    @PostMapping("/password-reset/confirm")
    public ResponseEntity<Void> confirmPasswordReset(
            @Valid @RequestBody PasswordResetConfirmRequest request) {
        authService.confirmPasswordReset(request);
        return ResponseEntity.noContent()
                .cacheControl(CacheControl.noStore())
                .build();
    }

    /**
     * Refresh failures must also clear the cookie. This handler lives on the
     * controller so the general API advice stays free of auth-cookie concerns.
     */
    @ExceptionHandler(InvalidRefreshTokenException.class)
    ResponseEntity<ProblemDetail> invalidRefresh(
            InvalidRefreshTokenException ex, HttpServletRequest request) {

        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.UNAUTHORIZED, ex.getMessage());
        problem.setTitle("Invalid session");
        problem.setInstance(URI.create(request.getRequestURI()));

        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .header(HttpHeaders.SET_COOKIE, refreshCookies.clear().toString())
                .cacheControl(CacheControl.noStore())
                .body(problem);
    }

    private static Long requireUser(AuthenticatedUser principal) {
        if (principal == null) {
            throw new AccountUnavailableException();
        }
        return principal.id();
    }

    private ResponseEntity<Void> accepted() {
        return ResponseEntity.status(HttpStatus.ACCEPTED)
                .cacheControl(CacheControl.noStore())
                .build();
    }

    private ResponseEntity<AuthResponse> authResponse(HttpStatus status, AuthResult result) {
        return ResponseEntity.status(status)
                .header(HttpHeaders.SET_COOKIE, refreshCookies.create(result.refreshToken()).toString())
                .cacheControl(CacheControl.noStore())
                .body(AuthResponse.from(result));
    }

    private String readRefreshToken(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return null;
        }
        String name = refreshCookies.cookieName();
        for (Cookie cookie : cookies) {
            if (name.equals(cookie.getName())) {
                return cookie.getValue();
            }
        }
        return null;
    }

    private ClientMetadata metadata(HttpServletRequest request) {
        String userAgent = request.getHeader(HttpHeaders.USER_AGENT);
        if (userAgent != null) {
            userAgent = userAgent.trim();
            if (userAgent.isEmpty()) {
                userAgent = null;
            } else if (userAgent.length() > 512) {
                userAgent = userAgent.substring(0, 512);
            }
        }
        return new ClientMetadata(userAgent, clientIpResolver.key(request));
    }
}
