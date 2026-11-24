# FR-15 — Subscription entitlements

| Item | Value |
| --- | --- |
| Status | Implemented |
| Scope | `GET /api/v1/account/plan`, `/api/v1/billing/*`, subscription persistence, plan-driven entitlements |
| Source | Statement of Work v1.0, FR-15 and proposed endpoint inventory §7.2 |
| Related code | `V6__subscriptions.sql`, `Subscription`, `SubscriptionPlanTierResolver`, `FeatureEntitlementService`, `PlanServiceImp`, `PayPalRestClient`, `BillingServiceImp` |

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

**Decision: PayPal** is the payment provider, accepting both PayPal balance and
card payments through PayPal. The PayPal REST API (v2 orders) is used directly
through a `PayPalClient` seam; no SDK is required.

| Route | Access | Purpose |
| --- | --- | --- |
| `GET /api/v1/billing/plans` | public | Plan catalogue and configured price |
| `POST /api/v1/billing/checkout` | bearer | Create a CAPTURE order; returns approval URL |
| `POST /api/v1/billing/capture` | bearer | Capture an approved order and activate PAID |
| `POST /api/v1/billing/webhook` | public | Verify signature and provision from PayPal events |

The buyer's user id is passed as the order's `custom_id`. A capture is
provisioned only when that id matches the authenticated caller, or after a
webhook message has been verified through PayPal's
`/v1/notifications/verify-webhook-signature` service. **Only
`PAYMENT.CAPTURE.COMPLETED` provisions** — `CHECKOUT.ORDER.APPROVED` means the
buyer clicked "pay" but no money has moved, so it is treated as informational.
Provider failures map to `502 Bad Gateway`; the error does not include the
provider response body.

Provisioning runs in its own transaction. V8 adds a unique constraint on
`subscription.external_reference`, so a lost race between two captures/webhooks
cannot create two paid subscriptions for one order: the losing insert is
translated into an idempotent no-op. Any previous ACTIVE paid subscription is
CANCELED when a new one starts.

| Variable | Default | Purpose |
| --- | --- | --- |
| `PAYPAL_MODE` | `sandbox` | `sandbox` or `live`; selects the API base URL |
| `PAYPAL_CLIENT_ID` | empty | OAuth client id (required at call time) |
| `PAYPAL_CLIENT_SECRET` | empty | OAuth secret (required at call time) |
| `PAYPAL_WEBHOOK_ID` | empty | Webhook id used for signature verification |
| `PAID_PRICE_AMOUNT` | `9.99` | Order amount as a string |
| `PAID_PRICE_CURRENCY` | `USD` | ISO currency code |

No credentials are stored in source control. The `sandbox` default is safe:
without credentials, checkout fails with a `502` rather than contacting PayPal.

Out of scope for this pass: refunds, disputes, invoicing, and storing a
long-lived PayPal billing agreement. Those can be added behind the same client
seam once the provider account and product definitions exist.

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

- **Refunds, disputes and invoicing** (checkout, capture and webhooks are implemented).
- **FR-16:** admin UI/endpoints for provisioning and canceling subscriptions.
- **FR-17 / FR-18:** reporting and audit history of plan changes.
- **FR-19:** quota enforcement (`maxLinks` is reported, not enforced).

## Test coverage

| Layer | Tests |
| --- | --- |
| Unit | `FeatureEntitlementServiceTest` — flags by tier, guest denial |
| Unit | `SubscriptionPlanTierResolverTest` — active/expired/free resolution |
| Full stack | `PlanEndpointIntegrationTest` — free default, paid upgrade, inactive subscriptions, stale token claim, feature enforcement, auth |
| Full stack | `BillingIntegrationTest` — public plans/auth, checkout, capture provisioning, webhook, signature failure |
| Unit | `BillingServiceImpTest` — pricing, custom-id ownership, idempotency, webhook rules |
| HTTP stub | `PayPalRestClientTest` — token, order, capture and webhook verification against a local server |
| Migration | `FlywayMigrationTest` — V6/V8 apply and the order-id uniqueness holds |
| Unit | `SubscriptionProvisionerTest` — first write wins, existing order no-op, duplicate race swallowed |
| Regression | Full FR-03…FR-14 suites unchanged |
