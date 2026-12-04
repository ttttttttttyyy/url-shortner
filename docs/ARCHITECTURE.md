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

Each feature folder is flat: controller, service, implementation, entities,
repositories, value records, DTOs and enums sit side by side. Add sub-folders
only once a feature exceeds roughly 30 files; that does not change boundaries.

## Dependency order

Dependencies point downward; `shared` points nowhere:

```
shared
  ↑
identity → subscriptions → links → analytics → moderation → admin
                              ↘ ads                    ↗
audit is a leaf imported by identity, subscriptions, moderation and admin.
```

Concrete rules enforced by `ArchitectureBoundaryTest`:

1. `shared` imports nothing from a feature package.
2. No other feature imports `admin`.
3. Feature dependencies form a directed acyclic graph.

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
