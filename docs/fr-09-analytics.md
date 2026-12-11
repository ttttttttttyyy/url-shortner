# FR-09 — Basic analytics

| Item | Value |
| --- | --- |
| Status | Implemented |
| Scope | Click recording on eligible redirects, `GET /api/v1/links/{linkId}/analytics` |
| Source | Statement of Work v1.0, FR-09 and proposed endpoint inventory §7.2 |
| Related code | `V3__click_analytics.sql`, `V4__advanced_analytics.sql`, `ClickEvent`, `ClickAnalyticsServiceImp`, `LinkController`, `LinkApiController` |

## Requirement

> The system shall record eligible link visits and display click totals, unique-click estimates and time-based trends.

## What is recorded

A click is recorded only when a public short link actually redirects: stored
status `ACTIVE`, not expired, and no password gate (FR-13), and the request is
a `GET`. `HEAD` probes are mapped to the same handler by Spring but are not
visits and are not counted. Disabled, blocked, deleted, expired and unknown
codes render their status page instead and record nothing. A malformed stored
destination returns the FR-03 internal-error page and is not counted.

Recording is best effort: if analytics persistence fails, the redirect still
succeeds and the failure is logged. The visitor is identified by the salted
hash from `ClientIpResolver` — raw IP addresses are never stored. The referrer
is reduced to its host (query strings may contain secrets), and the user-agent
is stored truncated to 512 chars; both feed FR-10 breakdowns but are not
exposed by this endpoint. FR-10's V4 migration adds the derived country,
device, OS and browser columns.

`V3__click_analytics.sql` adds `click_event` with an `ON DELETE CASCADE`
foreign key to `link`, plus indexes on `(link_id, occurred_at)` and
`(link_id, visitor_hash, occurred_at)`. Deleting a link removes its history.
Those indexes are declared by Flyway only; the JPA entity does not repeat them,
because `ddl-auto: update` would otherwise compete with the migration.

## Endpoint

`GET /api/v1/links/{linkId}/analytics?days=7` — requires a bearer token and
ownership of the link (the same `404` rule as details/updates). `days` must be
between 1 and `app.analytics.retention-days` (365 by default) and defaults to 7.
Successful responses carry `Cache-Control: no-store`.

```json
{
  "linkId": 12,
  "totalClicks": 8,
  "uniqueClicks": 5,
  "rangeDays": 7,
  "uniqueWindowSeconds": 86400,
  "series": [
    { "day": "2026-11-14T00:00:00Z", "clicks": 0, "uniqueClicks": 0 },
    { "day": "2026-11-20T00:00:00Z", "clicks": 8, "uniqueClicks": 5 }
  ]
}
```

### Metric definitions

- **`totalClicks`** — all eligible visits whose `occurred_at` is within the
  rolling `days` window.
- **`uniqueClicks`** — an *estimate*: a visitor hash is counted once, and again
  only after `app.analytics.unique-click-window` (24h) has elapsed since the
  last counted visit from that hash. The estimate is per link.
- **`series`** — UTC daily buckets from the first calendar day touched by the
  window through today, including zero days. Bucket `uniqueClicks` uses the
  same rule as the total, so the buckets sum to `totalClicks` and
  `uniqueClicks`.

## Decisions

- **Basic analytics for every owner.** The SoW feature matrix gives click
  totals and trends to free and paid accounts alike; geography/device/browser
  breakdowns (FR-10) are the paid part.
- **Java aggregation.** The reporting window is small (≤365 days) and the
  query stays portable between PostgreSQL and H2. FR-19 can replace it with
  SQL rollups if volume grows.
- **Rolling window, calendar buckets.** `days=7` means "last 7×24 hours";
  because today and the boundary day are only partly covered, the series can
  contain 8 calendar buckets. This is documented rather than silently
  truncating to whole days.
- **Salted visitor hashes.** Privacy-friendly by construction, but the salt is
  per instance, so unique counts can drift upward after a restart. A stable
  anonymous visitor id would need a cookie and a privacy decision.
- **No bot filtering or async queue yet.** Every eligible request is counted
  synchronously; abuse filtering and buffering are later concerns.
- **`anonymize-ip` is always enforced.** Raw addresses are never stored or
  returned regardless of the flag; it is retained as descriptive plan/config
  metadata, not a switch that can weaken privacy.
- **Retention purge.** `ClickEventRetentionCleanup` runs nightly and deletes
  click rows older than `app.analytics.retention-days` (365 by default); a
  non-positive window disables purging. Reporting reads were already bounded
  by the same window, so purged rows never change a result.

## Out of scope

- **FR-10:** geography, device, OS, browser and referrer breakdowns.
- **FR-13:** implemented — a protected link records a click only after password verification and redirect.
- **FR-19:** high-volume aggregation and shared analytics storage.

## Test coverage

| Layer | Tests |
| --- | --- |
| Unit | `ClickAnalyticsServiceImpTest` — unique-window dedupe, empty-day buckets, visitor hashing on record |
| Full stack | `ClickAnalyticsIntegrationTest` — real redirects recorded, disabled links ignored, ownership, auth, range validation |
| Full stack | `ClickEventRetentionCleanupTest` — expired events purged, recent kept, non-positive window disables |
| Controller slice | `LinkApiControllerTest` — analytics response mapping |
| Migration | `FlywayMigrationTest` — V3/V4 apply and click rows cascade with their link |
| Regression | Full FR-03…FR-08 suites unchanged |
