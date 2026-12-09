package com.url.shortly.identity.entity;

import java.time.Instant;

import com.url.shortly.identity.support.VerificationPurpose;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * A single-use, short-lived verification code for one account and flow.
 *
 * <p>The plaintext code is never persisted: only its SHA-256 hash is stored.
 * {@code consumedAt} is set on success, on resend replacement and when the
 * attempt limit is reached.
 */
@Entity
@Table(name = "email_verification_token", indexes = {
        @Index(name = "idx_email_verification_user",
                columnList = "user_id, purpose, consumed_at"),
        @Index(name = "idx_email_verification_lookup",
                columnList = "email, purpose, consumed_at, expires_at")
})
@Getter
@Setter
@NoArgsConstructor
public class EmailVerificationToken {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Enumerated(EnumType.STRING)
    @Column(name = "purpose", nullable = false, length = 24)
    private VerificationPurpose purpose;

    @Column(name = "email", nullable = false, length = 320)
    private String email;

    @Column(name = "code_hash", nullable = false, length = 64)
    private String codeHash;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "consumed_at")
    private Instant consumedAt;

    @Column(name = "attempts", nullable = false)
    private int attempts;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @PrePersist
    void onCreate() {
        if (createdAt == null) {
            createdAt = Instant.now();
        }
    }

    public boolean isActive(Instant now) {
        return consumedAt == null && expiresAt.isAfter(now);
    }

    public boolean isExhausted(int maxAttempts) {
        return attempts >= maxAttempts;
    }
}
