-- V7: reports for moderation and admin triage (FR-16/FR-17).
--
-- The public submission endpoint arrives in FR-17; the table and admin triage
-- are part of FR-16. Reporter identity is a salted hash, never a raw address.

CREATE TABLE link_report (
    id           BIGSERIAL PRIMARY KEY,
    link_id      BIGINT NOT NULL,
    reason       VARCHAR(32) NOT NULL,
    details      VARCHAR(1000),
    reporter_hash VARCHAR(64) NOT NULL,
    status       VARCHAR(16) NOT NULL,
    created_at   TIMESTAMP WITH TIME ZONE NOT NULL,
    resolved_at  TIMESTAMP WITH TIME ZONE,
    resolved_by  BIGINT,
    CONSTRAINT fk_link_report_link FOREIGN KEY (link_id)
        REFERENCES link (id) ON DELETE CASCADE,
    CONSTRAINT fk_link_report_admin FOREIGN KEY (resolved_by)
        REFERENCES app_user (id) ON DELETE SET NULL,
    CONSTRAINT ck_link_report_status CHECK (status IN ('OPEN', 'RESOLVED', 'DISMISSED'))
);

CREATE INDEX idx_link_report_status ON link_report (status, created_at);
CREATE INDEX idx_link_report_link ON link_report (link_id);
