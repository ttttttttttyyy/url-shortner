# FR-14 — Advertisement interstitial

| Item | Value |
| --- | --- |
| Status | Implemented |
| Scope | Ad gate on public redirects, interstitial page and continue token |
| Source | Statement of Work v1.0, FR-14 and feature matrix §3 |
| Related code | `V5__link_monetization.sql`, `Link`, `AdInterstitialServiceImp`, `AdInterstitialPage`, `LinkController` |

## Requirement

> Eligible free links shall show a page containing a clearly labelled advertisement and a continue action before redirecting to the destination.

## Eligibility

Eligibility is captured at creation from the caller's tier and stored on the
link as `show_ad` (V5): guest and free links get ads, paid links are ad-free.
The public redirect therefore needs no user lookup. Existing links default to
`show_ad = true`.

Two global switches can disable every interstitial at runtime:
`app.ads.enabled` and `app.ads.interstitial.enabled`. The test profile disables
ads by default.

The ad gate runs **after** FR-03 status evaluation and the FR-13 password gate,
and **before** the redirect. A token only proves the interstitial was served;
it cannot override deleted, blocked, disabled or expired status.

## Flow

1. `GET /{shortCode}` resolves the link. If it may redirect and an ad is due,
   the service renders a small HTML page labelled **Advertisement**, with a
   "Continue to your destination" action. The destination URL is not included
   in the page.
2. Rendering issues a short-lived signed token (default 10 minutes,
   `ADS_CONTINUE_TTL`) bound to the link id and short code, with a distinct
   `ad-continue` audience. It is returned as a `continue` query parameter on
   the action and also set as an HttpOnly cookie scoped to `/{shortCode}`.
3. `GET /{shortCode}?continue=<token>` (or the cookie) skips the ad and follows
   the redirect. A token for another link is rejected.
4. A click is recorded **only** on the final redirect, never for viewing the
   interstitial.

## Configuration

| Variable | Default | Purpose |
| --- | --- | --- |
| `ADS_ENABLED` | `true` | Master switch for advertising |
| `ADS_INTERSTITIAL_ENABLED` | `true` | Interstitial-specific switch |
| `ADS_PROVIDER` | `none` | Provider label; `none` renders a placeholder |
| `ADS_SCRIPT_URL` | empty | Optional provider script URL (escaped in the page) |
| `ADS_CONTINUE_DELAY_SECONDS` | `0` | Optional meta-refresh delay when no user action is required |
| `ADS_CONTINUE_TTL` | `10m` | Continue-token lifetime |

No ad network is integrated yet: provider selection is still open. The page
uses a clearly labelled placeholder when no script URL is configured.

## Decisions

- **Capture eligibility at write time.** Paid status lives in the signed token
  at creation, so a public visitor cannot influence the decision and the
  redirect path performs no account query. This freezes the rule for each
  link: after an upgrade, links created while free keep showing ads; after a
  downgrade, links created while paid remain ad-free. The plan/upgrade UX must
  say so explicitly. Recomputing `show_ad` on plan change is a product decision
  for a later pass, not a hidden side effect of billing.
- **Signed continue token, not a session table.** It is stateless, link-bound
  and short-lived; a distinct audience prevents reuse as an API or password
  token.
- **Backend renders the page.** The project has no template engine; a single
  escaped HTML page keeps the interstitial self-contained and avoids shipping
  the destination or user-controlled values into a page.
- **Paid links are ad-free.** Because password protection is also paid-only, a
  password-protected link is currently ad-free by construction; the gate order
  is still defined for imported/legacy rows where the two could overlap.

## Out of scope

- **FR-15/FR-16:** dynamic plan resolution and admin overrides of ad eligibility.
- **Ad network integration**, tracking pixels and revenue reporting.
- **FR-17:** reporting/abuse workflow for ad pages.

## Test coverage

| Layer | Tests |
| --- | --- |
| Unit | `AdInterstitialServiceImpTest` — tier eligibility, continue-token scoping |
| Full stack | `AdInterstitialIntegrationTest` — ad page, continue token, click timing, paid bypass, link scoping |
| Full stack | `AdsDisabledIntegrationTest` — global switch bypasses the interstitial |
| Migration | `FlywayMigrationTest` — V5 applies and `show_ad` defaults to true |
| Regression | Full FR-03…FR-13 suites unchanged |
