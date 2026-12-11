# FR-14 — Advertisement interstitial

| Item | Value |
| --- | --- |
| Status | Implemented |
| Scope | Ad gate on public redirects, interstitial page and continue token |
| Source | Statement of Work v1.0, FR-14 and feature matrix §3 |
| Related code | `V5__link_monetization.sql`, `Link`, `AdInterstitialServiceImpl`, `AdInterstitialPage`, `AdProviderPolicyResolver`, `AdContinueCookie`, `LinkController` |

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
   the service renders a full-viewport HTML page labelled **Advertisement**
   (frontend-matched theme, two ad slots per side and one under the action).
   A "Continue available in Ns" countdown is shown; the destination URL is
   not included in the page.
2. Rendering issues a short-lived signed token (default 90 seconds,
   `ADS_CONTINUE_TTL`) bound to the link id and short code, with a distinct
   `ad-continue` audience. It travels in a `data-continue-url` attribute; no
   continue anchor exists in the served HTML. After `wait-seconds`
   (default 15) inline JavaScript creates the "Continue to your destination"
   link, so deleting the countdown markup leaves nothing to click. A
   `<noscript>` link covers JS-disabled browsers. **No cookie is set yet.**
3. `GET /{shortCode}?continue=<token>` (or the cookie from a previous
   continue) skips the ad and follows the redirect. Only then — on the
   redirect itself — the HttpOnly continue cookie scoped to `/{shortCode}`
   is written, so reloading the ad page without continuing shows the ad
   again. A token for another link is rejected.
4. A click is recorded **only** on the final redirect, never for viewing the
   interstitial. Ad impressions are not tracked.

## Configuration

| Variable | Default | Purpose |
| --- | --- | --- |
| `ADS_ENABLED` | `true` (prod) / `false` (dev) | Master switch for advertising |
| `ADS_INTERSTITIAL_ENABLED` | `true` | Interstitial-specific switch |
| `ADS_PROVIDER` | `none` | Provider label; `none` renders a placeholder, `gpt-test` renders Google's public test slots |
| `ADS_SCRIPT_URL` | empty | Optional provider script URL (escaped in the page) |
| `ADS_AD_SLOT` | `/6355419/Travel/Europe/France/Paris` | GPT test ad-unit path (`gpt-test` only) |
| `ADS_GPT_SCRIPT_URL` | `https://securepubads.g.doubleclick.net/tag/js/gpt.js` | GPT library URL (`gpt-test` only) |
| `ADS_AD_COUNT` | `5` | Number of ad slots, clamped to 1–10 (`gpt-test` only) |
| `ADS_WAIT_SECONDS` | `15` (falls back to `ADS_CONTINUE_DELAY_SECONDS`) | Countdown before JS creates Continue |
| `ADS_CONTINUE_TTL` | `90s` | Continue-token and cookie lifetime |

Timing is per-provider: `app.ads.interstitial.providers.<name>.wait-seconds`
and `.continue-token-ttl` override the globals, because networks differ on
what view time and suppression window they pay for
(`AdProviderPolicyResolver`).

No real ad network is integrated yet: the app is not hosted, so no
publisher account or approved domain exists. `ADS_PROVIDER=gpt-test`
(GPT public test unit) exists so the gate can be exercised locally; a real
provider needs a deployed domain first.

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
  the destination or user-controlled values into a page. Its styling copies
  the frontend's design tokens (dark ink background, purple brand gradient,
  Inter/system font stack) inline, since the backend page is served
  standalone.
- **Cookie on continue, not on render.** The continue cookie is written by
  the redirect that consumes a valid token (`AdContinueCookie`), never when
  the ad page renders. Reloading the interstitial without continuing shows
  the ad again — the usual shortener behaviour — while a continued visit
  skips the ad for the token TTL (90s by default).
- **JS-created Continue.** The anchor is created by inline JavaScript only
  after the wait elapses, which stops casual DOM tampering. This is UX-level
  enforcement only: the token itself is accepted immediately if extracted,
  so a determined visitor with devtools can still bypass the wait. A
  `<noscript>` link keeps JS-disabled browsers working.
- **Paid links are ad-free.** Because password protection is also paid-only, a
  password-protected link is currently ad-free by construction; the gate order
  is still defined for imported/legacy rows where the two could overlap.

## Out of scope

- **FR-15/FR-16:** dynamic plan resolution and admin overrides of ad eligibility.
- **Real ad network integration** (Ad Manager/AdSense/Adsterra/…), tracking
  pixels, impression counting and revenue reporting — all blocked on hosting
  the app on a public domain.
- **FR-17:** reporting/abuse workflow for ad pages.

## Test coverage

| Layer | Tests |
| --- | --- |
| Unit | `AdInterstitialServiceImpTest` — tier eligibility, continue-token scoping |
| Unit | `AdProviderPolicyResolverTest` — per-provider wait/TTL overrides |
| Full stack | `AdInterstitialIntegrationTest` — ad page, countdown/JS-continue contract, cookie only on continue, reload-without-continue, click timing, paid bypass, link scoping |
| Full stack | `GptTestAdInterstitialIntegrationTest` — five GPT test slots render; continue still redirects and sets the cookie |
| Full stack | `AdsDisabledIntegrationTest` — global switch bypasses the interstitial |
| Migration | `FlywayMigrationTest` — V5 applies and `show_ad` defaults to true |
| Regression | Full FR-03…FR-13 suites unchanged |
