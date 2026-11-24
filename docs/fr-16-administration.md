# FR-16 — Administration

| Item | Value |
| --- | --- |
| Status | Implemented |
| Scope | `/api/v1/admin/users`, `/links`, `/reports`, `/metrics` |
| Source | Statement of Work v1.0, FR-16 and proposed endpoint inventory §7.2 |
| Related code | `V7__admin_moderation.sql`, `AdminController`, `AdminServiceImp`, `SecurityConfig` |

## Requirement

> Authorized administrators shall manage users, links and reports, review platform statistics and carry out approved moderation actions.

## Access control

Every route is under `/api/v1/admin/**` and requires `ROLE_ADMIN` in addition
to a valid bearer token. The filter chain applies `hasRole("ADMIN")` before the
controller is reached, so anonymous callers get `401` and ordinary users get
`403`. Registration always creates `USER`; there is no API to grant `ADMIN`.
Accounts must be promoted deliberately in the database (or by a future
bootstrap process) — that is the intended least-privilege posture.

## Endpoints

| Method | Path | Purpose |
| --- | --- | --- |
| `GET` | `/admin/users?page&size` | List accounts (safe projection, no password hashes) |
| `PATCH` | `/admin/users/{id}/status` | Set `ACTIVE` or `DISABLED` |
| `GET` | `/admin/links?page&size&status` | List all links, optionally filtered by status |
| `PATCH` | `/admin/links/{id}/status` | Block or restore a link |
| `GET` | `/admin/reports?page&size&status` | List abuse reports |
| `PATCH` | `/admin/reports/{id}/status` | Resolve or dismiss a report |
| `GET` | `/admin/metrics` | Platform-wide counters |

All responses are `Cache-Control: no-store`. Lists use the same offset paging
convention as the dashboard (`page >= 0`, `size` 1–100, capped server-side).
Unknown ids return `404` problem details with `instance`.

## Moderation rules

- An admin can set a link to `ACTIVE`, `DISABLED` or `BLOCKED`, with one
  exception: `DELETED` is an owner-driven lifecycle state and cannot be
  fabricated through the moderation endpoint (`400`).
- A blocked link still renders the FR-03 blocked status page for visitors and
  cannot be re-enabled by its owner (FR-07). Restoring is an admin decision.
  A soft-deleted link (`deletedAt != null`) cannot be moderated at all: the
  dashboard filters on status only, so "restoring" one would show it as live
  while FR-03 resolution still reports it deleted. Explicit restore support
  would have to clear `deletedAt` too.
- The `ADMIN` role is snapshotted into the signed token, so a demotion takes up
  to 15 minutes to take effect (the same accepted lag as FR-05 and FR-08).
  `GET /auth/me` still reads the account fresh.
- Disabling an account immediately affects `GET /auth/me`; an existing access
  token keeps its role claim until expiry, as documented in FR-05.
- Reports can be moved from `OPEN` to `RESOLVED` or `DISMISSED`. Reopening by
  setting `OPEN` is rejected (`400`). The resolving admin's id and timestamp
  are stored on the report.
- The reporter's address is stored as a salted hash only and is not exposed in
  the admin projection.

## Reports table

V7 adds `link_report` with `link_id` (cascade delete), `reason`, `details`,
`reporter_hash`, `status`, timestamps and `resolved_by` (set-null on user
delete). The public submission endpoint belongs to FR-17; this FR provides the
persistence and admin triage half of the feature.

## Metrics

`GET /admin/metrics` reports account counts (total/active/disabled), link counts
by status (including a derived expired count using the application clock),
click totals and a rolling 30-day click count, and the number of open reports.
No revenue figures are computed: PayPal captures are recorded as subscriptions,
not as an accounting ledger, and FR-18 will cover change history.

## Decisions

- **Role check in the filter chain.** Authorization is enforced before body
  binding or service calls, not as an afterthought in the controller.
- **No admin self-service promotion.** Privilege assignment is deliberately
  out of band until FR-18 defines audited account changes.
- **Soft moderation, not deletion.** Blocking a link preserves history and is
  reversible; the short code stays reserved.
- **Shared paging envelope.** Admin lists mirror the dashboard convention so
  the frontend can reuse its table logic.

## Out of scope

- **FR-17:** public report submission (the table and triage already exist).
- **FR-18:** audit log of admin actions and plan changes. The report stores the
  acting admin id, but moderation/user changes are not yet audited.
- **Bulk operations, scheduled moderation, and admin UI.**

## Test coverage

| Layer | Tests |
| --- | --- |
| Full stack | `AdminEndpointsIntegrationTest` — role/401/403, user status, link moderation + redirect effect, protected DELETED status, report triage, metrics, 404 contract |
| Migration | `FlywayMigrationTest` — V7 applies, report cascade |
| Regression | Full FR-03…FR-15 suites unchanged |
