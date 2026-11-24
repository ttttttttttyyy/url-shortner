# FR-18 — Audit history

| Item | Value |
| --- | --- |
| Status | Implemented |
| Scope | `GET /api/v1/admin/audit`, audit recording across admin/account/plan actions |
| Source | Statement of Work v1.0, FR-18 |
| Related code | `V9__audit_history.sql`, `AuditEvent`, `AuditServiceImp`, `AuditHistoryIntegrationTest` |

## Requirement

> Sensitive administrative actions and important account/plan changes shall be logged with actor, action and timestamp.

## Storage

V9 adds an append-only `audit_event` table: `actor_id` (nullable), `action`,
`target_type`, `target_id`, `details`, `occurred_at`. Indexes cover time,
action, target and actor. The API exposes no update or delete path for audit
rows, and the service deliberately has no mutation methods beyond `record`.

The actor id references `app_user` with `ON DELETE SET NULL`, so deleting an
account does not erase history. No credentials, raw addresses or reporter
hashes are written to the log.

## Recorded events

| Action | Actor | When |
| --- | --- | --- |
| `ACCOUNT_REGISTERED` | new user | Registration succeeds |
| `USER_STATUS_CHANGED` | admin | An account is enabled or disabled |
| `LINK_MODERATED` | admin | A link is blocked or restored |
| `REPORT_SUBMITTED` | system (`null`) | A visitor submits an abuse report |
| `REPORT_RESOLVED` | admin | A report is resolved or dismissed |
| `SUBSCRIPTION_ACTIVATED` | system (`null`) | PayPal capture provisions a paid plan |
| `SUBSCRIPTION_CANCELED` | system (`null`) | An older paid plan is replaced |

`actor_id = null` means "no authenticated actor" (e.g. a PayPal webhook or an
anonymous report). Details carry the old → new state or the PayPal order id;
they are capped at 1000 characters.

Writing happens in the same transaction as the change being audited, except
for subscription provisioning, which already runs in its own `REQUIRES_NEW`
transaction; the audit record joins that transaction. If the business change
rolls back, its audit record rolls back with it.

## Endpoint

`GET /api/v1/admin/audit` — `ROLE_ADMIN` required, `Cache-Control: no-store`.

Filters (optional): `action`, `targetType`, `actorId`, `page`, `size`.
The response uses the standard admin paging envelope:

```json
{
  "items": [{
    "id": 12,
    "actorId": 4,
    "action": "LINK_MODERATED",
    "targetType": "LINK",
    "targetId": 91,
    "details": "ACTIVE -> BLOCKED",
    "occurredAt": "2026-11-24T10:15:30Z"
  }],
  "total": 12,
  "pages": 1,
  "size": 20,
  "page": 0
}
```

Only one of `action`, `targetType` or `actorId` is applied at a time (in that
precedence); an unknown action value returns `400`.

## Decisions

- **Explicit action enum.** A fixed vocabulary keeps queries and dashboards
  stable; new features add a constant rather than inventing free-form strings.
- **Append-only.** No edit/delete endpoints and no service method beyond
  `record`; audit retention/export are operational concerns, not API features.
- **Actor id, not a copied email.** The account row remains the source of
  truth for identity; the FK set-null preserves history on deletion.
- **System events have no actor.** Attributing a webhook to an arbitrary admin
  would be misleading; the details field names the PayPal order instead.

## Out of scope

- **Retention/purge jobs and archival storage.**
- **A user-facing "my account activity" view.**
- **Admin UI and export.**

## Test coverage

| Layer | Tests |
| --- | --- |
| Full stack | `AuditHistoryIntegrationTest` — registration/admin/system events, filters, admin-only access, append-only behaviour |
| Migration | `FlywayMigrationTest` — V9 applies |
| Regression | Full FR-03…FR-17 suites unchanged |
