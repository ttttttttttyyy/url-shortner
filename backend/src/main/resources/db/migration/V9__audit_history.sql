-- V9: append-only audit history (FR-18).
--
-- Records who did what, to which target, and when. Rows are never updated or
-- deleted by the API. The actor may be null for system-initiated changes
-- (e.g. a PayPal webhook). No raw addresses or credentials are stored.

CREATE TABLE audit_event (
    id          BIGSERIAL PRIMARY KEY,
    actor_id    BIGINT,
    action      VARCHAR(64) NOT NULL,
    target_type VARCHAR(32) NOT NULL,
    target_id   BIGINT,
    details     VARCHAR(1000),
    occurred_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT fk_audit_event_actor FOREIGN KEY (actor_id)
        REFERENCES app_user (id) ON DELETE SET NULL
);

CREATE INDEX idx_audit_event_time ON audit_event (occurred_at DESC);
CREATE INDEX idx_audit_event_action ON audit_event (action, occurred_at DESC);
CREATE INDEX idx_audit_event_target ON audit_event (target_type, target_id, occurred_at DESC);
CREATE INDEX idx_audit_event_actor ON audit_event (actor_id, occurred_at DESC);
