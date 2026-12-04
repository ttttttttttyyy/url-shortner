# FR-17 — Reporting

| Item | Value |
| --- | --- |
| Status | Implemented |
| Scope | `POST /api/v1/links/{shortCode}/reports` |
| Source | Statement of Work v1.0, FR-17 and proposed endpoint inventory §7.2 |
| Related code | `ReportController`, `ReportServiceImp`, `V7__admin_moderation.sql`, `RateLimitScope.LINK_REPORT` |

## Requirement

> Visitors or users shall be able to submit a report for a suspicious or abusive short link. Reports shall be visible to administrators.

## Endpoint

`POST /api/v1/links/{shortCode}/reports` — public; no bearer token is required.

```json
{ "reason": "phishing", "details": "This page asks for account credentials" }
```

- `201 Created` with `{"reportId": 12, "status": "OPEN"}` on first submission.
- `200 OK` with `{"reportId": null, "status": "ALREADY_REPORTED"}` when the
  same reporter has reported this link in the last 24 hours. This is
  idempotent: no second row is stored.
- `400` malformed body, `404` unknown short code, `422` invalid reason or
  details, `429` rate limited, `502` never applies here.

All responses carry `Cache-Control: no-store`.

## Reasons

The accepted values are `spam`, `phishing`, `malware`, `abuse`,
`inappropriate` and `other`. Values are trimmed and lowercased. `details` is
optional and capped at 1000 characters (the DTO rejects longer values with
`400`; the service repeats the check defensively).

Deleted, blocked or expired links can still be reported by short code: the
report is about an observable link, and administrators triage it.

## Privacy and abuse

- The reporter is identified by the salted hash from `ClientIpResolver`. No raw
  address, user id or cookie is stored with the report, and the hash is not
  returned in any API response (including the admin projection).
- Submissions are throttled per client address through the existing
  `RateLimited` interceptor using `app.security.rate-limit.report-attempts`
  (10 per window). `429` responses include `Retry-After` and
  `policy=link-report`.
- A 24-hour per-(link, reporter-hash) dedupe keeps repeated clicks on the
  submit button from flooding the queue. Because the salt is per instance and
  the hash is not persisted elsewhere, this dedupe is best-effort across
  restarts, like the other rate limits. V10 already replaced the original
  `findAll()` dedupe scan with the indexed
  `existsByLinkIdAndReporterHashAndCreatedAtAfter` query; FR-19 covers the
  remaining scale work (shared salt/state across nodes).

## Admin visibility

The public intake writes into the same `link_report` table introduced in FR-16.
Reports appear immediately in `GET /api/v1/admin/reports` (filterable by
`status=OPEN`) and can be resolved or dismissed through the admin endpoint,
which records the acting admin and timestamp. Deleting a link cascades its
reports.

## Decisions

- **Public route, rate limited.** Visitors cannot create an account just to
  report; throttling and dedupe replace authentication as the abuse control.
- **Fixed reason vocabulary.** A small enum-like set keeps triage consistent;
  free-form details carry the nuance.
- **Idempotent response instead of an error.** A repeat reporter gets a calm
  `200` rather than a `409`, so a double-click does not look like a failure.
- **No notifications yet.** Moderators poll the admin list; alerting can be
  added without changing the submission contract.

## Out of scope

- **FR-18:** audit history for report resolution.
- **Email/SMS notifications and moderator assignment.**
- **Reporter appeals and two-way messaging.**

## Test coverage

| Layer | Tests |
| --- | --- |
| Full stack | `ReportSubmissionIntegrationTest` — anonymous intake, privacy, dedupe, validation, admin visibility |
| Full stack | `ReportRateLimitIntegrationTest` — `429` with `Retry-After` |
| Config | `AppPropertiesTest`, `RateLimitPolicyResolverTest` — report defaults and per-address policy |
| Regression | Full FR-03…FR-16 suites unchanged |
