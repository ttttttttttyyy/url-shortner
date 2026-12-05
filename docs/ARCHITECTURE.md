# Backend architecture (package-by-feature)

`backend/src/main/java/com/url/shortly` is organized by **feature**, not by
layer. Everything about one feature lives in that feature's folder. There are
no `controller/`, `service/`, `DTO/` or `Entity/` folders at the root.

```
com/url/shortly
├── ShortlyApplication.java
├── shared/          config, error, security, ratelimit, domain
├── identity/        registration, login, sessions, users
├── links/           creation, redirection, management, passwords, QR
├── ads/             interstitial eligibility and page rendering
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
├── controller/     HTTP entry points (controllers)
├── pages/          self-contained HTML renderers (no request mapping)
├── service/        service interfaces and consumer-owned ports
├── service/impl/   implementations, adapters, external clients
├── entity/         JPA entities
├── repository/     Spring Data repositories
├── dto/            API request/response records
├── enums/          feature-local enums
└── support/        stateless helpers and internal value records
```

A test sits in the exact subpackage of its subject, so package-private test
seams keep working.

## Dependency graph

The actual feature-to-feature imports, from source scanning (each feature also
imports `shared`; that arrow is omitted here):

```
identity       → admin, audit, subscriptions
links          → admin, ads, analytics, moderation, subscriptions
analytics      → admin
moderation     → admin, audit
admin          → audit
ads, audit     → (no feature imports)
```

This is a DAG: `audit` is a leaf, `admin` writes only to `audit`, and no feature
imports another feature's entity, repository or implementation. The cross-feature
arrows are all interfaces or small value types:

- `subscriptions.OwnedLinkCountPort` is implemented by
  `links.LinkRepositoryAdapter` (quota counts without a subscriptions → links
  import).
- `moderation.LinkLookupPort` is implemented by
  `links.ModerationLinkAdapter`, returning a `moderation.support.LinkRef`
  instead of the `Link` entity.
- `admin` owns `AdminUserPort`, `AdminLinkPort`, `AdminReportPort` and
  `AdminClickPort`; the adapters live in identity, links, moderation and
  analytics. Admin views are admin-owned records filled by those adapters, so
  no provider entity leaks into the admin API.
- `ads.support.AdInterstitialPageRenderer` lets `links` render the interstitial
  without importing the `ads.pages` implementation.

When a value type is genuinely shared (e.g. `PlanTier`, `UserRole`,
`UserStatus`, `UsageSummary`, `LinkStatus`, `ReportStatus`), put it in
`shared/domain`. Feature-local enums stay in that feature's `enums/`.

`ArchitectureBoundaryTest` enforces these structural rules, not a fixed layer
order:

1. `shared` imports nothing from a feature package.
2. No feature imports admin internals; only `admin.service`, `admin.dto` and
   `admin.support` are visible to adapters.
3. Cross-feature imports target only `service` (interfaces, never
   `service.impl`), `support`, `enums` or `dto`. Entities, repositories,
   controllers and page renderers never cross a feature boundary.
4. Feature dependencies form a directed acyclic graph.
5. Declared packages match their folder.

There is intentionally no rule forcing the arrows into a single chain: a new
cross-feature edge is fine as long as it uses a seam and does not create a
cycle or violate rules 1–3.

## Where to put a new feature

Create a folder at `com.url.shortly.<feature>` with its controller, service,
entity and DTOs inside. If another feature needs something from it, define a
port in the *caller's* `service` package and implement it in the new feature's
`service/impl` package rather than importing across boundaries. Keep `shared`
thin: only genuinely cross-cutting code belongs there, and it must not import
a feature.

## Tests

Unit tests live next to their subject in the mirrored test package.
Integration tests (`*IntegrationTest`, `ErrorContractIntegrationTest`,
`FlywayMigrationTest`, etc.) stay at the root `com.url.shortly` package because
they deliberately exercise several features in one scenario. The architecture
test excludes them from feature rules.

`./mvnw test` is the gate for every change; `./mvnw verify` also checks
formatting with Spotless.
