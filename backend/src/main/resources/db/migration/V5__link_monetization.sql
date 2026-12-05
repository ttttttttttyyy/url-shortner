-- V5: ad-interstitial eligibility (FR-14).
--
-- Eligibility is captured at creation from the caller's tier (guest/free get
-- ads, paid links are ad-free) so public redirects need no user lookup. The
-- global app.ads switches can still disable every interstitial at runtime.
-- Existing links default to showing ads, matching the pre-FR-14 behaviour.

ALTER TABLE link ADD COLUMN show_ad BOOLEAN NOT NULL DEFAULT TRUE;
