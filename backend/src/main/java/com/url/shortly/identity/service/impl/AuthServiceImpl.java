package com.url.shortly.identity.service.impl;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.url.shortly.audit.enums.AuditAction;
import com.url.shortly.audit.service.AuditService;
import com.url.shortly.identity.dto.ChangePasswordRequest;
import com.url.shortly.identity.dto.ConfirmEmailChangeRequest;
import com.url.shortly.identity.dto.LoginRequest;
import com.url.shortly.identity.dto.PasswordResetConfirmRequest;
import com.url.shortly.identity.dto.RegisterRequest;
import com.url.shortly.identity.dto.UpdateProfileRequest;
import com.url.shortly.identity.dto.UserProfile;
import com.url.shortly.identity.dto.VerifyEmailRequest;
import com.url.shortly.identity.entity.AppUser;
import com.url.shortly.identity.entity.AuthSession;
import com.url.shortly.identity.repository.AppUserRepository;
import com.url.shortly.identity.repository.AuthSessionRepository;
import com.url.shortly.identity.service.AuthService;
import com.url.shortly.identity.service.VerificationCodeService;
import com.url.shortly.identity.support.AuthRateLimitGuard;
import com.url.shortly.identity.support.AuthResult;
import com.url.shortly.identity.support.ClientMetadata;
import com.url.shortly.identity.support.EmailNormalizer;
import com.url.shortly.identity.support.JwtService;
import com.url.shortly.identity.support.VerificationPurpose;
import com.url.shortly.shared.config.AppProperties;
import com.url.shortly.shared.domain.PlanTier;
import com.url.shortly.shared.domain.UserRole;
import com.url.shortly.shared.domain.UserStatus;
import com.url.shortly.shared.error.exceptions.AccountUnavailableException;
import com.url.shortly.shared.error.exceptions.EmailAlreadyRegisteredException;
import com.url.shortly.shared.error.exceptions.IncorrectCurrentPasswordException;
import com.url.shortly.shared.error.exceptions.InvalidCredentialsException;
import com.url.shortly.shared.error.exceptions.InvalidPasswordException;
import com.url.shortly.shared.error.exceptions.InvalidProfileException;
import com.url.shortly.shared.error.exceptions.InvalidRefreshTokenException;
import com.url.shortly.shared.error.exceptions.InvalidVerificationCodeException;
import com.url.shortly.shared.security.TokenHasher;
import com.url.shortly.subscriptions.service.PlanTierResolver;

/**
 * FR-05 authentication, account settings and refresh-session lifecycle.
 *
 * <p>Passwords use the configured bcrypt encoder. Access tokens are
 * short-lived HMAC JWTs; refresh tokens are 256-bit random values stored only
 * as SHA-256 hashes. Each refresh rotates the token. Presenting a token that
 * was already rotated revokes its whole family, which is the standard
 * detection response for a stolen refresh token.
 *
 * <p>Email addresses and password resets use one-time codes supplied by
 * {@link VerificationCodeService}; no code is ever stored in plaintext.
 */
@Service
public class AuthServiceImpl implements AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthServiceImpl.class);

    private static final int REFRESH_TOKEN_BYTES = 32;
    private static final int MAX_REFRESH_TOKEN_LENGTH = 512;
    private static final int BCRYPT_MAX_BYTES = 72;
    private static final int MAX_USER_AGENT_LENGTH = 512;

    private final AppUserRepository users;
    private final AuthSessionRepository sessions;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final AppProperties properties;
    private final Clock clock;
    private final AuthRateLimitGuard rateLimitGuard;
    private final PlanTierResolver tierResolver;
    private final AuditService audit;
    private final VerificationCodeService verificationCodes;
    private final SecureRandom secureRandom = new SecureRandom();
    private final String dummyPasswordHash;

    public AuthServiceImpl(AppUserRepository users,
                           AuthSessionRepository sessions,
                           PasswordEncoder passwordEncoder,
                           JwtService jwtService,
                           AppProperties properties,
                           Clock clock,
                           AuthRateLimitGuard rateLimitGuard,
                           PlanTierResolver tierResolver,
                           AuditService audit,
                           VerificationCodeService verificationCodes) {
        this.users = users;
        this.sessions = sessions;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.properties = properties;
        this.clock = clock;
        this.rateLimitGuard = rateLimitGuard;
        this.tierResolver = tierResolver;
        this.audit = audit;
        this.verificationCodes = verificationCodes;
        // Equalizes the expensive verification path for unknown emails so the
        // login endpoint does not leak account existence through timing.
        this.dummyPasswordHash = passwordEncoder.encode("shortly-invalid-password-placeholder");
    }

    @Override
    @Transactional
    public UserProfile register(RegisterRequest request, ClientMetadata metadata) {
        validatePassword(request.password());
        String email = EmailNormalizer.normalize(request.email());

        if (users.existsByEmail(email)) {
            throw new EmailAlreadyRegisteredException();
        }

        AppUser user = new AppUser();
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setDisplayName(normalizeDisplayName(request.displayName()));
        user.setRole(UserRole.USER);
        user.setStatus(UserStatus.ACTIVE);

        try {
            user = users.saveAndFlush(user);
        } catch (DataIntegrityViolationException ex) {
            // Lost a race against a concurrent registration for the same email.
            throw new EmailAlreadyRegisteredException();
        }

        log.info("Registered user {}", user.getId());
        audit.record(AuditAction.ACCOUNT_REGISTERED, user.getId(), "USER", user.getId(), null);
        sendCode(user, email, VerificationPurpose.EMAIL_VERIFY);
        return UserProfile.from(user, tierResolver.tierFor(user.getId()));
    }

    @Override
    @Transactional
    public AuthResult login(LoginRequest request, ClientMetadata metadata) {
        String email = EmailNormalizer.normalize(request.email());

        // Per-account bucket, checked before the user lookup. The per-address
        // bucket is enforced by RateLimitInterceptor before body binding.
        rateLimitGuard.checkLoginAccount(email);

        if (request.password() == null
                || request.password().getBytes(StandardCharsets.UTF_8).length > BCRYPT_MAX_BYTES) {
            passwordEncoder.matches("invalid", dummyPasswordHash);
            throw new InvalidCredentialsException();
        }

        AppUser user = users.findByEmail(email).orElse(null);
        boolean passwordMatches = passwordEncoder.matches(
                request.password(),
                user == null ? dummyPasswordHash : user.getPasswordHash());

        if (user == null || !passwordMatches || !user.isActive()
                || user.getEmailVerifiedAt() == null) {
            throw new InvalidCredentialsException();
        }

        user.setLastLoginAt(clock.instant());
        users.save(user);

        log.info("User {} signed in", user.getId());
        return createSession(user, metadata, UUID.randomUUID().toString());
    }

    /**
     * Rotation commits even when the token is rejected, so reuse detection and
     * expiry bookkeeping are not rolled back by the thrown exception.
     */
    @Override
    @Transactional(noRollbackFor = InvalidRefreshTokenException.class)
    public AuthResult refresh(String rawRefreshToken, ClientMetadata metadata) {
        String tokenHash = hashRefreshToken(rawRefreshToken);
        Instant now = clock.instant();

        AuthSession session = sessions.findByRefreshTokenHashForUpdate(tokenHash)
                .orElseThrow(InvalidRefreshTokenException::new);

        if (session.isRevoked()) {
            sessions.revokeFamily(session.getFamilyId(), now);
            log.warn("Refresh token reuse detected for user {}", session.getUserId());
            throw new InvalidRefreshTokenException();
        }

        if (!session.getExpiresAt().isAfter(now)) {
            session.setRevokedAt(now);
            session.setLastUsedAt(now);
            throw new InvalidRefreshTokenException();
        }

        AppUser user = users.findById(session.getUserId()).orElse(null);
        if (user == null || !user.isActive()) {
            session.setRevokedAt(now);
            session.setLastUsedAt(now);
            throw new InvalidRefreshTokenException();
        }

        AuthResult result = createSession(user, metadata, session.getFamilyId());

        session.setRevokedAt(now);
        session.setLastUsedAt(now);
        return result;
    }

    @Override
    @Transactional
    public void logout(String rawRefreshToken) {
        if (rawRefreshToken == null || rawRefreshToken.isBlank()
                || rawRefreshToken.length() > MAX_REFRESH_TOKEN_LENGTH) {
            return;
        }

        String tokenHash = hashRefreshToken(rawRefreshToken);
        Instant now = clock.instant();
        sessions.findByRefreshTokenHashForUpdate(tokenHash).ifPresent(session -> {
            if (!session.isRevoked()) {
                session.setRevokedAt(now);
                session.setLastUsedAt(now);
            }
        });
    }

    @Override
    @Transactional(readOnly = true)
    public UserProfile profile(Long userId) {
        AppUser user = activeUser(userId);
        return UserProfile.from(user, tierResolver.tierFor(userId));
    }

    @Override
    @Transactional
    public UserProfile updateProfile(Long userId, UpdateProfileRequest request) {
        AppUser user = activeUser(userId);
        user.setDisplayName(normalizeDisplayName(request.displayName()));

        String requested = requestedEmail(request.email());
        if (requested != null && !requested.equals(user.getEmail())) {
            if (users.existsByEmail(requested) || users.existsByPendingEmail(requested)) {
                throw new EmailAlreadyRegisteredException();
            }
            user.setPendingEmail(requested);
            users.saveAndFlush(user);
            sendCode(user, requested, VerificationPurpose.EMAIL_CHANGE);
            audit.record(AuditAction.EMAIL_CHANGE_REQUESTED, user.getId(),
                    "USER", user.getId(), null);
        } else {
            // Re-submitting the current email cancels a pending change.
            if (requested != null) {
                user.setPendingEmail(null);
            }
            users.saveAndFlush(user);
        }

        log.info("User {} updated their profile", user.getId());
        audit.record(AuditAction.PROFILE_UPDATED, user.getId(), "USER", user.getId(), null);
        return UserProfile.from(user, tierResolver.tierFor(user.getId()));
    }

    @Override
    @Transactional(noRollbackFor = InvalidVerificationCodeException.class)
    public AuthResult verifyEmail(VerifyEmailRequest request, ClientMetadata metadata) {
        String email = EmailNormalizer.normalize(request.email());
        AppUser user = users.findByEmail(email)
                .filter(AppUser::isActive)
                .orElseThrow(InvalidVerificationCodeException::new);

        verificationCodes.verify(user.getId(), VerificationPurpose.EMAIL_VERIFY, request.code());
        user.setEmailVerifiedAt(clock.instant());
        users.saveAndFlush(user);

        log.info("User {} verified their email", user.getId());
        audit.record(AuditAction.EMAIL_VERIFIED, user.getId(), "USER", user.getId(), null);
        return createSession(user, metadata, UUID.randomUUID().toString());
    }

    @Override
    @Transactional
    public void resendVerificationCode(String email) {
        String normalized = EmailNormalizer.normalize(email);
        AppUser user = users.findByEmail(normalized).orElse(null);
        VerificationPurpose purpose = VerificationPurpose.EMAIL_VERIFY;
        if (user == null) {
            user = users.findByPendingEmail(normalized).orElse(null);
            purpose = VerificationPurpose.EMAIL_CHANGE;
        }
        if (user == null || !user.isActive()) {
            return;
        }
        if (purpose == VerificationPurpose.EMAIL_VERIFY && user.getEmailVerifiedAt() != null) {
            return;
        }
        if (verificationCodes.withinCooldown(user.getId(), purpose)) {
            return;
        }
        sendCode(user, normalized, purpose);
    }

    @Override
    @Transactional(noRollbackFor = InvalidVerificationCodeException.class)
    public UserProfile confirmEmailChange(Long userId, ConfirmEmailChangeRequest request) {
        AppUser user = activeUser(userId);
        String newEmail = user.getPendingEmail();
        if (newEmail == null || newEmail.isBlank()) {
            throw new InvalidProfileException("No email change is pending");
        }

        verificationCodes.verify(userId, VerificationPurpose.EMAIL_CHANGE, request.code());
        if (users.existsByEmail(newEmail)) {
            throw new EmailAlreadyRegisteredException();
        }

        user.setEmail(newEmail);
        user.setPendingEmail(null);
        try {
            users.saveAndFlush(user);
        } catch (DataIntegrityViolationException ex) {
            throw new EmailAlreadyRegisteredException();
        }

        log.info("User {} confirmed a new email", user.getId());
        audit.record(AuditAction.EMAIL_CHANGED, user.getId(), "USER", user.getId(), null);
        return UserProfile.from(user, tierResolver.tierFor(user.getId()));
    }

    @Override
    @Transactional
    public void changePassword(Long userId, ChangePasswordRequest request, String rawRefreshToken) {
        AppUser user = activeUser(userId);

        if (request.newPassword() == null) {
            throw new InvalidPasswordException("New password is required");
        }
        if (request.newPassword().getBytes(StandardCharsets.UTF_8).length > BCRYPT_MAX_BYTES) {
            throw new InvalidPasswordException("Password must be at most 72 bytes");
        }
        if (request.currentPassword() == null
                || !passwordEncoder.matches(request.currentPassword(), user.getPasswordHash())) {
            throw new IncorrectCurrentPasswordException();
        }
        if (passwordEncoder.matches(request.newPassword(), user.getPasswordHash())) {
            throw new InvalidPasswordException(
                    "Choose a password that is different from your current one.");
        }

        user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        users.saveAndFlush(user);

        // The current session stays signed in; every other device is logged out.
        String familyId = null;
        if (rawRefreshToken != null && !rawRefreshToken.isBlank()
                && rawRefreshToken.length() <= MAX_REFRESH_TOKEN_LENGTH) {
            familyId = sessions.findByRefreshTokenHash(TokenHasher.sha256Hex(rawRefreshToken))
                    .map(AuthSession::getFamilyId)
                    .orElse(null);
        }
        sessions.revokeOtherSessions(userId, familyId, clock.instant());

        log.info("User {} changed their password", user.getId());
        audit.record(AuditAction.PASSWORD_CHANGED, user.getId(), "USER", user.getId(), null);
    }

    @Override
    @Transactional
    public void requestPasswordReset(String email) {
        String normalized = EmailNormalizer.normalize(email);
        AppUser user = users.findByEmail(normalized)
                .filter(AppUser::isActive)
                .orElse(null);
        // The response is generic, so unknown accounts and cooldowns are silent.
        if (user == null
                || verificationCodes.withinCooldown(user.getId(), VerificationPurpose.PASSWORD_RESET)) {
            return;
        }
        sendCode(user, normalized, VerificationPurpose.PASSWORD_RESET);
        audit.record(AuditAction.PASSWORD_RESET_REQUESTED, null, "USER", user.getId(), null);
    }

    @Override
    @Transactional(noRollbackFor = InvalidVerificationCodeException.class)
    public void confirmPasswordReset(PasswordResetConfirmRequest request) {
        validatePassword(request.newPassword());
        String email = EmailNormalizer.normalize(request.email());
        AppUser user = users.findByEmail(email)
                .filter(AppUser::isActive)
                .orElseThrow(InvalidVerificationCodeException::new);

        verificationCodes.verify(user.getId(), VerificationPurpose.PASSWORD_RESET, request.code());
        user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        users.saveAndFlush(user);
        sessions.revokeOtherSessions(user.getId(), null, clock.instant());

        log.info("User {} completed a password reset", user.getId());
        audit.record(AuditAction.PASSWORD_RESET_COMPLETED, null, "USER", user.getId(), null);
    }

    @Override
    @Transactional
    public void resendPasswordReset(String email) {
        requestPasswordReset(email);
    }

    private void sendCode(AppUser user, String destination, VerificationPurpose purpose) {
        verificationCodes.issueAndSend(user.getId(), destination, purpose);
        audit.record(AuditAction.EMAIL_VERIFICATION_SENT, null, "USER", user.getId(), null);
    }

    private AppUser activeUser(Long userId) {
        return users.findById(userId)
                .filter(AppUser::isActive)
                .orElseThrow(AccountUnavailableException::new);
    }

    private AuthResult createSession(AppUser user, ClientMetadata metadata, String familyId) {
        Instant now = clock.instant();
        String rawRefreshToken = newRefreshToken();

        AuthSession session = new AuthSession();
        session.setUserId(user.getId());
        session.setRefreshTokenHash(TokenHasher.sha256Hex(rawRefreshToken));
        session.setFamilyId(familyId);
        session.setUserAgent(truncate(metadata.userAgent(), MAX_USER_AGENT_LENGTH));
        session.setIpHash(truncate(metadata.ipHash(), 64));
        session.setLastUsedAt(now);
        session.setExpiresAt(now.plus(refreshTokenTtl()));
        sessions.save(session);

        // One resolution per session: the token claim and the profile must
        // agree, and FR-15's subscription lookup should not run twice here.
        PlanTier tier = tierResolver.tierFor(user.getId());
        JwtService.IssuedAccessToken accessToken = jwtService.issue(user, tier);
        return new AuthResult(
                accessToken.token(),
                rawRefreshToken,
                accessToken.expiresInSeconds(),
                UserProfile.from(user, tier));
    }

    private String newRefreshToken() {
        byte[] bytes = new byte[REFRESH_TOKEN_BYTES];
        secureRandom.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private String hashRefreshToken(String rawRefreshToken) {
        if (rawRefreshToken == null || rawRefreshToken.isBlank()
                || rawRefreshToken.length() > MAX_REFRESH_TOKEN_LENGTH) {
            throw new InvalidRefreshTokenException();
        }
        return TokenHasher.sha256Hex(rawRefreshToken);
    }

    private Duration refreshTokenTtl() {
        Duration ttl = properties.security().jwt().refreshTokenTtl();
        if (ttl == null || ttl.isZero() || ttl.isNegative()) {
            throw new IllegalStateException(
                    "app.security.jwt.refresh-token-ttl must be positive");
        }
        return ttl;
    }

    private static void validatePassword(String password) {
        if (password == null) {
            throw new InvalidPasswordException("Password is required");
        }
        if (password.getBytes(StandardCharsets.UTF_8).length > BCRYPT_MAX_BYTES) {
            throw new InvalidPasswordException("Password must be at most 72 bytes");
        }
    }

    private static String normalizeDisplayName(String displayName) {
        if (displayName == null) {
            return null;
        }
        String trimmed = displayName.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static String requestedEmail(String raw) {
        String normalized = EmailNormalizer.normalize(raw);
        return normalized == null || normalized.isBlank() ? null : normalized;
    }

    private static String truncate(String value, int maxLength) {
        if (value == null) {
            return null;
        }
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }
}
