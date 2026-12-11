# FR-10 — Advanced analytics

| Item | Value |
| --- | --- |
| Status | Implemented |
| Scope | `GET /api/v1/links/{linkId}/analytics/advanced` |
| Source | Statement of Work v1.0, FR-10 |
| Related code | `V4__advanced_analytics.sql`, `UserAgentClassifier`, `GeoResolver`, `MmdbGeoResolver`, `GeoDatabaseManager`, `GeoDatabaseUpdater`, `RestClientGeoDatabaseDownloader`, `CountryLookup`, `AdvancedAnalyticsServiceImp`, `LinkApiController` |

## Requirement

> The system shall display geographic region/country, device, operating system, browser and referrer breakdowns when data is available and the user is entitled to view them.

## Entitlement

The endpoint requires `PlanTier.PAID` in the signed access token, plus ownership
of the link (the same `404` rule as details and basic analytics). Free callers
get `403 Advanced analytics requires the paid plan`.

As with FR-08, production accounts are `FREE` until FR-15 supplies a real
subscription source; integration tests stub `PlanTierResolver` to `PAID`. A
downgrade therefore leaves the old paid claim valid until the token expires
(up to 15 minutes), the same accepted lag documented in FR-05.

## Endpoint

`GET /api/v1/links/{linkId}/analytics/advanced?days=7` — bearer token required,
`days` between 1 and `app.analytics.retention-days` (365 by default, default
range 7 days), `Cache-Control: no-store`.

```json
{
  "linkId": 12,
  "rangeDays": 7,
  "countries": [{ "value": "US", "clicks": 8 }],
  "devices": [
    { "value": "Desktop", "clicks": 6 },
    { "value": "Mobile", "clicks": 2 }
  ],
  "operatingSystems": [{ "value": "Windows", "clicks": 6 }],
  "browsers": [{ "value": "Chrome", "clicks": 7 }],
  "referrers": [
    { "value": "google.com", "clicks": 5 },
    { "value": "Direct", "clicks": 3 }
  ]
}
```

Each breakdown is sorted by clicks descending, then value ascending — including
the `Other` bucket. Missing dimensions are omitted (an empty list) — notably
`countries` while no geo database is loaded (for example on a fresh deploy
before the first download finishes, or after a failed refresh with no prior
database). Lists are capped at 20 entries with
the remainder grouped as `Other`. Counts across a dimension reconcile with
FR-09's `totalClicks`: rows recorded before V4 are classified from their stored
user agent at read time, so upgrading does not lose them from the breakdowns.

## Data capture

`V4__advanced_analytics.sql` adds nullable `country`, `device_type`,
`operating_system` and `browser` columns to `click_event`.

- **Device / OS / browser** — `UserAgentClassifier` performs coarse,
  dependency-free matching at record time. Unknown or non-browser agents
  (e.g. `curl`) are reported as `Unknown`, not guessed.
- **Referrer** — only the host is stored (`https://www.x/...?q=secret` → `x`),
  with a leading `www.` stripped, so query-string secrets are never persisted
  or exposed. The same normalization is applied at read time to rows written by
  FR-09 before host-only storage; a missing/unparseable referrer is `Direct`.
- **Country** — `GeoResolver` is a provider seam whose contract is ISO-3166
  alpha-2. Recording uppercases valid two-letter codes and drops anything
  else, so `us` and `US` do not fragment the breakdown. The default
  implementation, `MmdbGeoResolver`, resolves the client address (via
  `getRemoteAddr()`, already rewritten by the trusted-proxy support) against
  a locally installed **DB-IP IP-to-Country Lite MMDB**. Only
  `country.iso_code` is deserialized (low-level MaxMind DB reader,
  `CountryLookup`), so provider schema extras cannot break lookups.
  Private/loopback addresses, missing databases, and every lookup failure
  return `null`, which is exactly the SoW's "when data is available"
  condition. The raw address is used only for the in-process lookup and is
  never stored; no visitor IP is sent to a third party.
- **Geo database lifecycle** — `GeoDatabaseManager` owns the dated
  `dbip-country-lite-YYYY-MM.mmdb` files in `app.analytics.geo-db-dir`
  (default `./data/geo`, `ANALYTICS_GEO_DB_DIR`). `GeoDatabaseUpdater` runs
  `ensureInstalled()` shortly after boot and weekly thereafter (Mondays
  04:15 UTC): a missing, stale (older release month), or unreadable database
  is downloaded from DB-IP, verified by opening it and probing a known IP,
  atomically renamed into place, and swapped in as the live reader. Any
  failure keeps the previously installed database serving. The newest two
  releases are retained. Set `ANALYTICS_GEO_AUTO_UPDATE=false` to load a
  pre-seeded database without downloading. Each instance manages its own
  directory — do not share one directory between instances.

## Decisions

- **Separate paid endpoint.** Basic analytics stays available to all owners;
  a distinct route makes the entitlement explicit and lets FR-15 gate only
  advanced data.
- **Capture at redirect time, aggregate at read time.** The dimensions are
  stored with each click, so a later provider or classifier change does not
  rewrite history. Aggregation reuses FR-09's range query.
- **GeoIP provider: DB-IP Lite, locally.** Chosen over HTTP lookup APIs
  (per-click latency on the redirect path, per-IP quotas, several free tiers
  prohibit commercial/production use, and visitor IPs would leave the
  process) and over free MaxMind GeoLite (its EULA sits alongside a paid
  Commercial GeoLite license explicitly covering web analytics and
  displaying aggregate geolocation to third parties — this endpoint's exact
  use — so the free terms are ambiguous for a commercial product). DB-IP
  Lite is CC BY 4.0 with commercial use explicitly allowed, needs no
  account or key, and updates monthly; its MMDB schema matches MaxMind's,
  so swapping files later (paid DB-IP or GeoLite) needs no code change.
  CC BY 4.0 attribution is still owed: the frontend must carry an
  "IP Geolocation by DB-IP" link (https://db-ip.com) on pages displaying
  country data — tracked as a frontend task, as this repo has no frontend
  source yet.
- **Atomic, verified installs.** A download is trusted only after it opens
  as an MMDB and a probe lookup resolves; it reaches its dated filename by
  atomic rename and becomes live by reader swap. A failed refresh therefore
  degrades freshness, never correctness, and never the redirect.
- **Bounded responses.** A cap plus an `Other` bucket prevents a long tail of
  referrer hosts from producing an unbounded payload; `Other` obeys the same
  ordering rule as every other entry.
- **Coarse UA caveat.** A bot that sends browser-like tokens can be classified
  as `Desktop`/a named browser. That is accepted for this MVP; a dedicated bot
  filter is a later concern.

## Out of scope

- **FR-11:** QR code generation.
- **FR-12:** expiration configuration/enforcement (expired links already do
  not redirect and therefore record no clicks).
- Historical backfill of country for clicks recorded before the geo
  database was installed (they remain `null` and are omitted).
- **FR-19:** high-volume rollups and shared analytics storage.

## Test coverage

| Layer | Tests |
| --- | --- |
| Unit | `UserAgentClassifierTest` — common agents, Edge, unknown/CLI |
| Unit | `AdvancedAnalyticsServiceImpTest` — sorting, missing dimensions, `Direct`, `Other` cap |
| Unit | `GeoDatabaseManagerTest` — missing/stale/current/future/corrupt installs, failed-download fallback, retention cleanup (fixture MMDB, stubbed downloader) |
| Unit | `MmdbGeoResolverTest` — fixture resolution, loopback/private/malformed addresses, `XX`/`T1` normalization, no-database degradation |
| Full stack | `AdvancedAnalyticsIntegrationTest` — paid breakdowns, referrer privacy, free/anonymous/non-owner refusal, range validation |
| Migration | `FlywayMigrationTest` — V4 columns apply and click rows cascade |
| Regression | Full FR-03…FR-09 suites unchanged |
