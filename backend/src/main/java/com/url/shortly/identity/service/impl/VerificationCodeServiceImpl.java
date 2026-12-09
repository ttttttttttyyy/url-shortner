package com.url.shortly.identity.service.impl;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.url.shortly.identity.entity.EmailVerificationToken;
import com.url.shortly.identity.repository.EmailVerificationTokenRepository;
import com.url.shortly.identity.service.EmailSender;
import com.url.shortly.identity.service.VerificationCodeService;
import com.url.shortly.identity.support.EmailMessage;
import com.url.shortly.identity.support.VerificationPurpose;
import com.url.shortly.shared.config.MailProperties;
import com.url.shortly.shared.error.exceptions.InvalidVerificationCodeException;
import com.url.shortly.shared.security.TokenHasher;

/**
 * One-time code lifecycle shared by verification, email change and password
 * reset. Codes are six digits by default, expire after five minutes, allow
 * five wrong attempts and can be resent once per 60 seconds.
 *
 * <p>Only a SHA-256 hash is persisted. A wrong attempt increments the counter
 * even though the request fails, so the attempt limit cannot be bypassed by
 * retrying; the transaction is deliberately configured to commit that state.
 */
@Service
public class VerificationCodeServiceImpl implements VerificationCodeService {

    private final EmailVerificationTokenRepository tokens;
    private final EmailSender emailSender;
    private final MailProperties properties;
    private final Clock clock;
    private final SecureRandom secureRandom = new SecureRandom();

    public VerificationCodeServiceImpl(EmailVerificationTokenRepository tokens,
                                        EmailSender emailSender,
                                        MailProperties properties,
                                        Clock clock) {
        this.tokens = tokens;
        this.emailSender = emailSender;
        this.properties = properties;
        this.clock = clock;
    }

    @Override
    @Transactional
    public void issueAndSend(Long userId, String email, VerificationPurpose purpose) {
        MailProperties.Verification policy = requirePolicy();
        Instant now = clock.instant();
        tokens.consumeActiveForUser(userId, purpose, now);

        String code = newCode(policy.codeLength());
        EmailVerificationToken token = new EmailVerificationToken();
        token.setUserId(userId);
        token.setPurpose(purpose);
        token.setEmail(email);
        token.setCodeHash(TokenHasher.sha256Hex(code));
        token.setExpiresAt(now.plus(policy.codeTtl()));
        token.setAttempts(0);
        token.setCreatedAt(now);
        tokens.saveAndFlush(token);

        emailSender.send(EmailMessage.verificationCode(
                email, properties.resend().templateId(), code));
    }

    @Override
    @Transactional(noRollbackFor = InvalidVerificationCodeException.class)
    public void verify(Long userId, VerificationPurpose purpose, String code) {
        MailProperties.Verification policy = requirePolicy();
        Instant now = clock.instant();
        List<EmailVerificationToken> active = tokens.findActiveForUpdate(userId, purpose);
        if (active.isEmpty()) {
            throw new InvalidVerificationCodeException();
        }

        EmailVerificationToken token = active.get(0);
        if (!token.isActive(now) || token.isExhausted(policy.maxAttempts())) {
            token.setConsumedAt(now);
            tokens.save(token);
            throw new InvalidVerificationCodeException();
        }

        if (!TokenHasher.sha256Hex(code).equals(token.getCodeHash())) {
            token.setAttempts(token.getAttempts() + 1);
            if (token.isExhausted(policy.maxAttempts())) {
                token.setConsumedAt(now);
            }
            tokens.save(token);
            throw new InvalidVerificationCodeException();
        }

        token.setConsumedAt(now);
        tokens.save(token);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean withinCooldown(Long userId, VerificationPurpose purpose) {
        Duration cooldown = requirePolicy().resendCooldown();
        if (cooldown.isZero() || cooldown.isNegative()) {
            return false;
        }
        return tokens.findLatestByUser(userId, purpose).stream()
                .findFirst()
                .map(token -> token.getCreatedAt().plus(cooldown).isAfter(clock.instant()))
                .orElse(false);
    }

    private MailProperties.Verification requirePolicy() {
        MailProperties.Verification policy = properties.verification();
        if (policy == null || policy.codeTtl() == null || policy.codeTtl().isZero()
                || policy.codeTtl().isNegative() || policy.maxAttempts() <= 0
                || policy.codeLength() < 4 || policy.codeLength() > 9) {
            throw new IllegalStateException("Invalid verification-code policy configuration");
        }
        return policy;
    }

    private String newCode(int length) {
        long bound = 1;
        for (int i = 0; i < length; i++) {
            bound *= 10;
        }
        return String.format(Locale.ROOT, "%0" + length + "d", secureRandom.nextLong(bound));
    }
}
