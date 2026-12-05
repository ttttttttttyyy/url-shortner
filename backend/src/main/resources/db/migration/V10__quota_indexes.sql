-- V10: indexes for quota and dedupe checks (FR-19).
-- Both checks previously scanned with findAll(); they now use bounded queries.

CREATE INDEX idx_link_owner_status ON link (owner_id, status);
CREATE INDEX idx_link_report_dupe ON link_report (link_id, reporter_hash, created_at);
