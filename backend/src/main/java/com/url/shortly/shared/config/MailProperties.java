package com.url.shortly.shared.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Resend delivery and verification-code policy (FR-05).
 *
 * <p>The API key has no default: it must be supplied through
 * {@code RESEND_API_KEY}. The template id is a published, non-secret identifier
 * and is kept here for reference; the template variable expected by it is
 * {@code verfication_number} (case-sensitive, including the spelling). The
 * published template supplies the sender and subject, so neither is sent by
 * the application.
 */
@ConfigurationProperties(prefix = "app.mail")
public record MailProperties(
        Resend resend,
        Verification verification) {

    public record Resend(
            @DefaultValue("") String apiKey,
            @DefaultValue("63b6de78-0442-4aa1-826c-999d7e6aa5d0") String templateId) {

        public boolean configured() {
            return apiKey != null && !apiKey.isBlank();
        }
    }

    /** One-time code policy: six digits, five minutes, five tries, 60s cooldown. */
    public record Verification(
            @DefaultValue("6") int codeLength,
            @DefaultValue("5m") Duration codeTtl,
            @DefaultValue("5") int maxAttempts,
            @DefaultValue("60s") Duration resendCooldown) {
    }
}
