-- V8: make PayPal provisioning idempotent at the database level (FR-15).
-- NULLs are allowed (multiple subscriptions without a provider reference),
-- but two rows cannot claim the same PayPal order.

ALTER TABLE subscription
    ADD CONSTRAINT ux_subscription_external_reference UNIQUE (external_reference);
