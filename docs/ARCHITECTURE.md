# Backend architecture (package-by-feature)

`backend/src/main/java/com/url/shortly` is organized by **feature**, not by
layer. Everything about one feature lives in that feature's folder. There are
no `controller/`, `service/`, `DTO/` or `Entity/` folders.

```
com/url/shortly
├── ShortlyApplication.java
├── shared/          config, error, security, ratelimit, domain
├── identity/        registration, login, sessions, users
├── links/           creation, redirection, management, passwords, QR
├── ads/             interstitial eligibility and continue tokens
├── analytics/       click and advanced analytics
├── subscriptions/   plans, quotas, billing, plan-tier resolution
├── moderation/      link reports
├── admin/           platform administration
└── audit/           audit events and writes
```

Inside each feature, files are grouped by **job** using the same vocabulary
everywhere (only the folders a feature needs are present):

```
identity/
├── controller/     HTTP entry points (controllers, pages)
├── service/        service interfaces
├── service/impl/   implementations, adapters, external clients
├── entity/         JPA entities
├── repository/     Spring Data repositories
├── dto/            API request/response records
├── enums/          enums
└── support/        stateless helpers and internal value records
```

For example, `links/` contains `controller/LinkApiController`,
`service/LinkService`, `service/impl/LinkServiceImpl`, `entity/Link`,
`repository/LinkRepository`, `dto/CreateLinkRequest`, `enums/LinkDisplayStatus`
and `support/ShortCodeGenerator`. A test sits in the exact subpackage of its
subject, so package-private test seams keep working.

## Dependency graph

The actual feature-to-feature imports, from source scanning (each feature also
imports `shared`; that arrow is omitted here):

```
identity       → audit, subscriptions
subscriptions  → audit
links          → ads, analytics, subscriptions
moderation     → audit, links
admin          → analytics, audit, identity, links, moderation
ads, analytics, audit → (no feature imports)
```

This is a DAG: `audit` is a leaf, `admin` is a top-level consumer that no other
feature imports, and `links` is the hub through which moderation and admin
reach link data. `subscriptions` is used by `identity` (plan-tier resolution)
and `links` (entitlements and quotas); the reverse direction would be a cycle.

`ArchitectureBoundaryTest` enforces these structural rules, not a fixed layer
order:

1. `shared` imports nothing from a feature package.
2. No other feature imports `admin`.
3. Feature dependencies form a directed acyclic graph.
4. Declared packages match their folder.

There is intentionally no rule forcing the arrows into a single chain: a new
cross-feature edge is fine as long as it does not create a cycle or violate
rules 1–2.

Cross-feature calls that would create a cycle use a port in the consuming
feature and an adapter in the providing feature:

- `subscriptions.OwnedLinkCountPort` is implemented by
  `links.LinkRepositoryAdapter`.
- `ads.AdTarget` is a plain value passed by `links.LinkController`, so `ads`
  never imports the `links` entity.

When a value type is genuinely shared (e.g. `PlanTier`, `UserRole`,
`UserStatus`, `UsageSummary`), put it in `shared/domain`.

## Where to put a new feature

Create a folder at `com.url.shortly.<feature>` with its controller, service,
entity and DTOs inside. If another feature needs something from it, define a
port in the *caller's* package and implement it in the new feature rather than
importing across boundaries. Keep `shared` thin: only genuinely cross-cutting
code belongs there, and it must not import a feature.

## Tests

Unit tests live next to their subject in the mirrored test package.
Integration tests (`*IntegrationTest`, `ErrorContractIntegrationTest`,
`FlywayMigrationTest`, etc.) stay at the root `com.url.shortly` package because
they deliberately exercise several features in one scenario. The architecture
test excludes them from feature rules.

`./mvnw test` is the gate for every change.
