# FR-19 — Plan and usage limits

| Item | Value |
| --- | --- |
| Status | Implemented (defaults; exact thresholds still a product decision) |
| Scope | Per-plan link quotas, per-plan creation rates, usage endpoint, indexed dedupe |
| Source | Statement of Work v1.0, FR-19 |
| Related code | `PlanQuotaServiceImp`, `RateLimitPolicyResolver`, `PlanController`, `V10__quota_indexes.sql` |

## Requirement

> The system shall support configurable free and paid quotas/rate limits. Exact thresholds will be set after product and capacity decisions.

All thresholds are configuration values with conservative defaults; changing a
deployment's limits does not require a code change or migration.

## Link quotas

`app.plans.*.max-links` is now enforced at creation, not merely reported:

| Tier | Default | Behaviour |
| --- | --- | --- |
| Guest | n/a | No account quota; controlled by guest rate limits |
| Free | `100` | Creation is refused with `403` at the limit |
| Paid | `-1` | Unlimited |

`PlanQuotaService.checkLinkCreation` runs before validation or persistence and
counts non-deleted links owned by the caller. The `403` problem detail includes
`limit`, `instance` and `Cache-Control: no-store`. Deleted links do not consume
quota.

`GET /api/v1/account/usage` (bearer token required) returns:

```json
{ "used": 12, "limit": 100, "unlimited": false, "remaining": 88 }
```

Paid accounts report `limit: -1`, `unlimited: true`, `remaining: -1`.

The count-then-insert check is not a hard concurrency guarantee: simultaneous
requests can slightly overshoot a quota. Tightening it would need a DB-level
counter or advisory lock; that is a scaling decision, not an MVP regression.

## Creation rate limits

Authenticated link creation now uses separate buckets per plan:

| Scope | Config | Default |
| --- | --- | --- |
| Free | `app.security.rate-limit.user-link-creation` | 30 / window |
| Paid | `app.security.rate-limit.paid-link-creation` | 120 / window |
| Guest | `guest-link-creation` + 24h cap | 5 / min, 50 / day |

The per-user bucket policy name is `user-link-creation` or
`paid-link-creation`; all other auth/report limits are unchanged.
`RATE_LIMIT_ENABLED=false` still disables every policy.

## Indexed lookups

Earlier FRs used `findAll()` with in-memory filtering for two checks. V10 adds
indexes so FR-19 can use bounded queries instead:

- `idx_link_owner_status` → `countByOwnerIdAndStatusNot` for quotas and the
  dashboard summary.
- `idx_link_report_dupe` → `existsByLinkIdAndReporterHashAndCreatedAtAfter`
  for FR-17's 24-hour dedupe.

FR-15's order-id lookup already uses `findByExternalReference` with the V8
unique constraint, so it needed no further change.

## Configuration reference

| Variable | Default | Purpose |
| --- | --- | --- |
| `PLAN_FREE_MAX_LINKS` | `100` | Free account link quota (`-1` = unlimited) |
| `PLAN_PAID_MAX_LINKS` | `-1` | Paid account link quota |
| `RATE_LIMIT_USER_CREATE` | `30` | Free creation rate per user |
| `RATE_LIMIT_PAID_CREATE` | `120` | Paid creation rate per user |
| `RATE_LIMIT_GUEST_CREATE` | `5` | Guest burst per address |
| `RATE_LIMIT_GUEST_CREATE_DAILY` | `50` | Guest 24-hour cap |
| `RATE_LIMIT_WINDOW` | `1m` | Rate-limit window |

## Decisions

- **Config-driven, not code-driven.** The SoW leaves exact thresholds open;
  defaults are deliberately conservative and overridable per environment.
- **Quota and rate are different controls.** A quota limits the total number
  of live links; the token bucket limits how quickly they can be created.
  Both apply to the same request.
- **Quota counts live links only.** Soft-deleted links free capacity, matching
  the dashboard's definition of an owned link.
- **No per-plan override API yet.** Changing a plan's limits is an operator
  action (environment config); FR-16 has no plan-editing endpoint.

## Out of scope

- **Redis-backed shared rate limiting** for multi-node deployments. The
  `ClientIpResolver` salt is also per process, so both rate buckets and FR-17's
  reporter dedupe reset on restart and are not shared across nodes. Moving the
  salt to a configured secret is the prerequisite for consistent dedupe.
- **Hard quota enforcement under concurrent inserts** and billing-based
  quota upgrades beyond `max-links`.
- **User-facing quota purchase/upgrade flows** (FR-15 handles checkout).

## Test coverage

| Layer | Tests |
| --- | --- |
| Unit | `PlanQuotaServiceTest` — free limit, paid/guest unlimited, deleted exclusion |
| Full stack | `PlanQuotaIntegrationTest` — `403` at limit, usage endpoint, paid/guest behaviour |
| Config | `AppPropertiesTest`, `RateLimitPolicyResolverTest` — defaults and paid bucket |
| Migration | `FlywayMigrationTest` — V10 applies |
| Regression | Full FR-03…FR-18 suites unchanged |
