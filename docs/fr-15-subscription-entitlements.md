# FR-15 — Subscription entitlements

| Item | Value |
| --- | --- |
| Status | Implemented (plan resolution and enforcement); provider billing integration pending |
| Scope | `GET /api/v1/account/plan`, subscription persistence, plan-driven entitlements |
| Source | Statement of Work v1.0, FR-15 and proposed endpoint inventory §7.2 |
| Related code | `V6__subscriptions.sql`, `Subscription`, `SubscriptionPlanTierResolver`, `FeatureEntitlementService`, `PlanServiceImp` |

## Requirement

> The application shall identify the active plan of an account and enforce the associated feature entitlements.

## Plan source

`V6__subscriptions.sql` adds a `subscription` table: one row per plan
assignment with `plan_code` (`FREE`/`PAID`), `status` (`ACTIVE`/`CANCELED`/
`EXPIRED`), `started_at`, optional `ends_at`, and provider reference fields.
Rows are kept as history rather than overwritten. There is no billing provider
integration yet, so rows are seeded administratively (FR-16 will expose that).

`SubscriptionPlanTierResolver` returns the plan of the newest ACTIVE,
unexpired row, or `FREE` when there is none. It is called once per
authentication, when the access token and profile are built, replacing the
previous constant `FreePlanTierResolver`.

## Entitlements

`FeatureEntitlementService` is the single source of truth for the
`app.plans.free.*` / `app.plans.paid.*` flags:

| Feature | Flag | Used by |
| --- | --- | --- |
| Custom aliases | `customAliases` | Link create/update |
| Advanced analytics | `advancedAnalytics` | `GET /links/{id}/analytics/advanced` |
| Password protection | `passwordProtection` | Link create/update |
| Ad-free redirects | `adFreeRedirects` | `show_ad` captured at link creation (FR-14) |

Guests have no entitlements. The `ShortCodeGenerator` now validates only alias
*shape*; entitlement is checked once in `LinkServiceImp`, avoiding the previous
duplicated tier check. The generator's existing FR-08 unit tests were updated
accordingly.

## Plan endpoint

`GET /api/v1/account/plan` — bearer token required, `Cache-Control: no-store`.

```json
{
  "plan": "PAID",
  "active": true,
  "startedAt": "2026-11-20T10:00:00Z",
  "endsAt": null,
  "entitlements": {
    "maxLinks": -1,
    "customAliases": true,
    "advancedAnalytics": true,
    "passwordProtection": true,
    "adFreeRedirects": true
  }
}
```

This endpoint resolves the plan **live** from the database on every call.
The `tier` claim in an access token is snapshotted at sign-in and can lag by up
to 15 minutes (or until refresh); feature checks that rely on the claim use
the value from when the token was issued. `GET /auth/me` and `/account/plan`
always reflect the current subscription.

## Payment provider

**Decision: PayPal** will be used as the payment provider, accepting both
PayPal balance and card payments through PayPal.

No checkout, capture, refund or webhook logic is implemented in this FR: the
provider, price points, sandbox/live mode and webhook endpoint still need
confirmation before the `/api/v1/billing/*` routes can be built. Until then,
subscriptions are provisioned administratively and the config deliberately
has no provider credentials in source control. This section records the
decision so the billing work is not blocked on provider selection.

## Decisions

- **Database-backed resolution.** `PlanTierResolver` was an interface with a
  constant implementation; the subscription resolver replaces it without
  changing token issuance, profiles or entitlement checks.
- **One entitlement service.** The previously unread `app.plans.*` flags are
  now the single source of truth for paid features instead of scattered
  `tier == PAID` comparisons.
- **Active subscription only.** CANCELED/EXPIRED rows and past `ends_at` do not
  grant paid access; history remains for audit (FR-18).
- **Live plan endpoint vs signed claims.** Dashboard data is fresh; feature
  gates stay stateless for request-time performance, with the accepted 15-minute
  lag documented in FR-05.

## Out of scope

- **Billing integration** (PayPal checkout, webhooks, refunds, invoicing).
- **FR-16:** admin UI/endpoints for provisioning and canceling subscriptions.
- **FR-17 / FR-18:** reporting and audit history of plan changes.
- **FR-19:** quota enforcement (`maxLinks` is reported, not enforced).

## Test coverage

| Layer | Tests |
| --- | --- |
| Unit | `FeatureEntitlementServiceTest` — flags by tier, guest denial |
| Unit | `SubscriptionPlanTierResolverTest` — active/expired/free resolution |
| Full stack | `PlanEndpointIntegrationTest` — free default, paid upgrade, inactive subscriptions, stale token claim, feature enforcement, auth |
| Migration | `FlywayMigrationTest` — V6 applies |
| Regression | Full FR-03…FR-14 suites unchanged |
