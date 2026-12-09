package com.url.shortly.identity.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

import com.url.shortly.identity.entity.EmailVerificationToken;
import com.url.shortly.identity.repository.EmailVerificationTokenRepository;
import com.url.shortly.identity.service.EmailSender;
import com.url.shortly.identity.support.EmailMessage;
import com.url.shortly.identity.support.VerificationPurpose;
import com.url.shortly.shared.config.MailProperties;
import com.url.shortly.shared.error.exceptions.InvalidVerificationCodeException;
import com.url.shortly.shared.security.TokenHasher;

/** Unit coverage for the one-time code policy (six digits, 5m, 5 tries, 60s). */
class VerificationCodeServiceImplTest {

    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");

    private EmailVerificationTokenRepository tokens;
    private EmailSender emailSender;
    private VerificationCodeServiceImpl service;

    @BeforeEach
    void setUp() {
        tokens = Mockito.mock(EmailVerificationTokenRepository.class);
        emailSender = Mockito.mock(EmailSender.class);
        MailProperties properties = new MailProperties(
                new MailProperties.Resend("test-key", "template-1"),
                new MailProperties.Verification(6, Duration.ofMinutes(5), 5,
                        Duration.ofSeconds(60)));
        service = new VerificationCodeServiceImpl(
                tokens, emailSender, properties, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    @DisplayName("Issuing a code stores only its hash and sends verfication_number")
    void issueSendsHashedCode() {
        service.issueAndSend(7L, "new@example.com", VerificationPurpose.EMAIL_CHANGE);

        ArgumentCaptor<EmailMessage> mail = ArgumentCaptor.forClass(EmailMessage.class);
        verify(emailSender).send(mail.capture());
        assertThat(mail.getValue().to()).isEqualTo("new@example.com");
        assertThat(mail.getValue().templateId()).isEqualTo("template-1");
        String code = mail.getValue().variables().get("verfication_number");
        assertThat(code).matches("\\d{6}");

        ArgumentCaptor<EmailVerificationToken> saved =
                ArgumentCaptor.forClass(EmailVerificationToken.class);
        verify(tokens).saveAndFlush(saved.capture());
        assertThat(saved.getValue().getCodeHash()).isEqualTo(TokenHasher.sha256Hex(code));
        assertThat(saved.getValue().getCodeHash()).isNotEqualTo(code);
        assertThat(saved.getValue().getPurpose()).isEqualTo(VerificationPurpose.EMAIL_CHANGE);
        assertThat(saved.getValue().getEmail()).isEqualTo("new@example.com");
        assertThat(saved.getValue().getExpiresAt()).isEqualTo(NOW.plus(Duration.ofMinutes(5)));
        assertThat(saved.getValue().getCreatedAt()).isEqualTo(NOW);
        assertThat(saved.getValue().getAttempts()).isZero();
        verify(tokens).consumeActiveForUser(7L, VerificationPurpose.EMAIL_CHANGE, NOW);
    }

    @Test
    @DisplayName("A correct code is consumed once")
    void correctCodeIsConsumed() {
        EmailVerificationToken token = activeToken("123456", 0);
        when(tokens.findActiveForUpdate(7L, VerificationPurpose.EMAIL_VERIFY))
                .thenReturn(List.of(token));

        service.verify(7L, VerificationPurpose.EMAIL_VERIFY, "123456");

        assertThat(token.getConsumedAt()).isEqualTo(NOW);
        assertThat(token.getAttempts()).isZero();
    }

    @Test
    @DisplayName("Five wrong attempts burn the code")
    void wrongAttemptsBurnCode() {
        EmailVerificationToken token = activeToken("123456", 0);
        when(tokens.findActiveForUpdate(7L, VerificationPurpose.EMAIL_VERIFY))
                .thenReturn(List.of(token));

        String wrong = "654321";
        for (int i = 0; i < 5; i++) {
            assertThatThrownBy(() -> service.verify(7L, VerificationPurpose.EMAIL_VERIFY, wrong))
                    .isInstanceOf(InvalidVerificationCodeException.class);
        }

        assertThat(token.getAttempts()).isEqualTo(5);
        assertThat(token.getConsumedAt()).isEqualTo(NOW);
        assertThatThrownBy(() -> service.verify(7L, VerificationPurpose.EMAIL_VERIFY, "123456"))
                .isInstanceOf(InvalidVerificationCodeException.class);
    }

    @Test
    @DisplayName("An expired code is rejected")
    void expiredCodeIsRejected() {
        EmailVerificationToken token = activeToken("123456", 0);
        token.setExpiresAt(NOW.minusSeconds(1));
        when(tokens.findActiveForUpdate(7L, VerificationPurpose.PASSWORD_RESET))
                .thenReturn(List.of(token));

        assertThatThrownBy(() -> service.verify(7L, VerificationPurpose.PASSWORD_RESET, "123456"))
                .isInstanceOf(InvalidVerificationCodeException.class);
        assertThat(token.getConsumedAt()).isEqualTo(NOW);
    }

    @Test
    @DisplayName("Resend cooldown uses the most recent code for the account and flow")
    void cooldownIsEnforced() {
        EmailVerificationToken recent = activeToken("123456", 0);
        recent.setCreatedAt(NOW.minusSeconds(30));
        when(tokens.findLatestByUser(7L, VerificationPurpose.EMAIL_VERIFY))
                .thenReturn(List.of(recent));
        assertThat(service.withinCooldown(7L, VerificationPurpose.EMAIL_VERIFY)).isTrue();

        recent.setCreatedAt(NOW.minusSeconds(61));
        assertThat(service.withinCooldown(7L, VerificationPurpose.EMAIL_VERIFY)).isFalse();
        verify(tokens, times(2)).findLatestByUser(eq(7L), any());
    }

    private static EmailVerificationToken activeToken(String code, int attempts) {
        EmailVerificationToken token = new EmailVerificationToken();
        token.setUserId(7L);
        token.setPurpose(VerificationPurpose.EMAIL_VERIFY);
        token.setEmail("new@example.com");
        token.setCodeHash(TokenHasher.sha256Hex(code));
        token.setExpiresAt(NOW.plus(Duration.ofMinutes(5)));
        token.setAttempts(attempts);
        token.setCreatedAt(NOW);
        return token;
    }
}
