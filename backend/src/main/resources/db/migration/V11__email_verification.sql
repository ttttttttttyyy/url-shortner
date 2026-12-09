-- V11: email verification codes and pending email changes (FR-05).
--
-- A new address is held in app_user.pending_email until its code is confirmed;
-- app_user.email remains the login identity in the meantime. Verification,
-- email-change and password-reset codes share this table but are isolated by
-- purpose, so a code issued for one flow cannot be used for another. Only a
-- SHA-256 hash of a code is stored and every code is single-use.

ALTER TABLE app_user
    ADD COLUMN pending_email VARCHAR(320);

CREATE TABLE email_verification_token (
    id          BIGSERIAL PRIMARY KEY,
    user_id     BIGINT NOT NULL,
    purpose     VARCHAR(24) NOT NULL,
    email       VARCHAR(320) NOT NULL,
    code_hash   VARCHAR(64) NOT NULL,
    expires_at  TIMESTAMP WITH TIME ZONE NOT NULL,
    consumed_at TIMESTAMP WITH TIME ZONE,
    attempts    INT NOT NULL DEFAULT 0,
    created_at  TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT fk_email_verification_user FOREIGN KEY (user_id)
        REFERENCES app_user (id) ON DELETE CASCADE
);

CREATE INDEX idx_email_verification_user
    ON email_verification_token (user_id, purpose, consumed_at);
CREATE INDEX idx_email_verification_lookup
    ON email_verification_token (email, purpose, consumed_at, expires_at);
