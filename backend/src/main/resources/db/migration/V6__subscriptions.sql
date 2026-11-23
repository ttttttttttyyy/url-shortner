-- V6: account subscriptions (FR-15).
--
-- No billing provider is selected yet, so rows are seeded administratively
-- (FR-16 will expose that). The resolver uses the latest ACTIVE, unexpired row
-- and falls back to FREE. History is kept rather than overwritten.

CREATE TABLE subscription (
    id                BIGSERIAL PRIMARY KEY,
    user_id           BIGINT NOT NULL,
    plan_code         VARCHAR(16) NOT NULL,
    status            VARCHAR(16) NOT NULL,
    started_at        TIMESTAMP WITH TIME ZONE NOT NULL,
    ends_at           TIMESTAMP WITH TIME ZONE,
    provider          VARCHAR(32),
    external_reference VARCHAR(128),
    created_at        TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at        TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT fk_subscription_user FOREIGN KEY (user_id)
        REFERENCES app_user (id) ON DELETE CASCADE,
    CONSTRAINT ck_subscription_plan CHECK (plan_code IN ('FREE', 'PAID')),
    CONSTRAINT ck_subscription_status CHECK (status IN ('ACTIVE', 'CANCELED', 'EXPIRED'))
);

CREATE INDEX idx_subscription_user_status ON subscription (user_id, status, started_at DESC);
