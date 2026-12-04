# Database Schema — URL Shortener Platform

| Item | Value |
| --- | --- |
| Status | Proposed — pending Milestone 1 approval |
| Version | 1.0 |
| Date | 2026-11-13 |
| Database | PostgreSQL |
| Migration tool | Flyway |
| Source | Statement of Work v1.0, 3 November 2026 |
| Related code | `backend/src/main/resources/db/migration/V1__init.sql` |

> This document is the proposed data model for deliverable **D-05 (Database design and migrations)**. It is not final until the open decisions listed at the end are resolved and the schema is approved alongside the OpenAPI contract.

---

## 1. Purpose and scope

This document defines the relational schema needed to support the product scope in the SoW:

- guest and registered link creation;
- link ownership, lifecycle, expiration, custom aliases and password protection;
- click analytics, including time trends and advanced breakdowns;
- free and paid plan entitlements, subscriptions and provider billing events;
- abuse reporting, moderation and administrative audit history;
- configurable platform settings and reserved aliases.

The schema assumes the technology already present in the repository: **PostgreSQL**, **Spring Boot**, **Spring Data JPA** and **Flyway**. The SoW does not mandate a database engine; this choice should be recorded in the Milestone 1 architecture decision record.

## 2. Design principles

1. **Guests are not user rows.** Guest links have `link.owner_id = NULL`. This matches the SoW rule that guests can create links but cannot manage them later.
2. **Short codes are permanent identifiers.** A short code is never reused after a link is deleted, so old shared links cannot silently resolve to a new destination.
3. **Aliases are case-insensitive.** `Example` and `example` must not be two different links. Store a canonical value and enforce uniqueness on the lower-cased form.
4. **Plans are the entitlement source of truth.** A user's effective plan is the active subscription's plan, falling back to `FREE`. Entitlements are enforced in the service layer, not only in the UI.
5. **Analytics must be privacy-safe.** Do not store raw IP addresses. Store coarse geography only, and use a salted visitor hash for unique-click estimation.
6. **Timestamps are UTC.** Use `TIMESTAMPTZ` and set the application/JDBC time zone to UTC.
7. **Soft-delete user-visible records.** Use `deleted_at` for links and accounts, with a scheduled purge job governed by the retention policy.
8. **Statuses are `VARCHAR` + `CHECK`.** This keeps Flyway migrations simple compared with PostgreSQL enum types.
9. **Operational counters do not belong in PostgreSQL.** Rate limits and short-lived unique-click windows should use Redis (or an equivalent cache) to avoid a write hotspot.
10. **Audit records are append-only.** Application roles must not update or delete `audit_log` rows.

## 3. Current state

`V1__init.sql` already creates the core `link` table with:

- `id`, `short_code`, `destination_url`, `owner_id`, `status`, `custom_alias`;
- `password_hash`, `expires_at`;
- `created_at`, `updated_at`, `deleted_at`, `version`;
- indexes on `short_code`, `owner_id` and `expires_at`.

The remaining gap is identity/authentication, plans and subscriptions, analytics, reports, audit history and administrative configuration. The proposals below extend the existing schema rather than replacing it.

## 4. Schema overview

| Table | Purpose | MVP |
| --- | --- | --- |
| `app_user` | Registered accounts, roles and account status | Yes |
| `auth_session` | Refresh-token sessions and revocation | Yes |
| `user_token` | Email verification and password reset tokens | Deferred until email provider |
| `plan` | Free/paid plan definitions and entitlements | Yes |
| `subscription` | A user's subscription lifecycle | Yes |
| `billing_event` | Idempotent payment-provider webhook log | Deferred until payment provider |
| `link` | Short links and their lifecycle | Yes (exists) |
| `reserved_alias` | Reserved words blocked from custom aliases | Yes |
| `blocked_destination` | Blocked domains/destinations for abuse control | Optional |
| `link_tag` | User-defined link organization | Optional, not an explicit FR |
| `link_click` | One row per successful short-link visit | Yes |
| `link_daily_metric` | Daily click totals for fast trends | Optional rollup |
| `link_daily_breakdown` | Daily dimensional aggregates | Optional rollup |
| `ad_impression` | Local ad impression/revenue reconciliation | Optional |
| `link_report` | Abuse reports submitted by visitors/users | Yes |
| `audit_log` | Append-only administrative/account audit trail | Yes |
| `platform_setting` | Admin-editable configuration values | Optional initially |

### 4.1 Entity relationships

```mermaid
erDiagram
    APP_USER |o--o{ LINK : "owns (guest links have none)"
    APP_USER ||--o{ AUTH_SESSION : has
    APP_USER ||--o{ USER_TOKEN : has
    APP_USER ||--o{ SUBSCRIPTION : holds
    PLAN ||--o{ SUBSCRIPTION : grants
    LINK ||--o{ LINK_CLICK : records
    LINK ||--o{ LINK_REPORT : receives
    LINK ||--o{ LINK_DAILY_METRIC : aggregates
    LINK ||--o{ LINK_DAILY_BREAKDOWN : aggregates
    LINK ||--o{ AD_IMPRESSION : displays
    APP_USER |o--o{ LINK_REPORT : submits
    APP_USER |o--o{ AUDIT_LOG : performs
```

---

## 5. Identity and access

### 5.1 `app_user`

```text
id                BIGSERIAL PRIMARY KEY
email             VARCHAR(320) NOT NULL
password_hash     VARCHAR(255) NOT NULL
display_name      VARCHAR(80)
role              VARCHAR(16) NOT NULL
                  -- USER | ADMIN | SUPER_ADMIN
status            VARCHAR(16) NOT NULL
                  -- ACTIVE | SUSPENDED | DISABLED | DELETED
locale            VARCHAR(10)
timezone          VARCHAR(64)
email_verified_at TIMESTAMPTZ
last_login_at     TIMESTAMPTZ
created_at        TIMESTAMPTZ NOT NULL
updated_at        TIMESTAMPTZ NOT NULL
deleted_at        TIMESTAMPTZ
version           BIGINT NOT NULL DEFAULT 0
```

```sql
CREATE UNIQUE INDEX ux_app_user_email
    ON app_user (lower(email));

CREATE INDEX idx_app_user_status
    ON app_user (status)
    WHERE deleted_at IS NULL;
```

Notes:

- `SUPER_ADMIN` is optional; if the team decides the product administrator role is sufficient, remove it.
- `locale` and `timezone` support the international audience without hard-coding one locale.
- Passwords must use an approved hashing algorithm (Argon2id or bcrypt).

### 5.2 `auth_session`

Required if JWT refresh tokens are stored server-side for rotation, logout and revocation. If the team chooses opaque cookie sessions with Spring Session JDBC instead, replace this table with the framework's session tables.

```text
id                 BIGSERIAL PRIMARY KEY
user_id            BIGINT NOT NULL
refresh_token_hash CHAR(64) NOT NULL
family_id          UUID NOT NULL
user_agent         VARCHAR(512)
ip_hash            CHAR(64)
expires_at         TIMESTAMPTZ NOT NULL
revoked_at         TIMESTAMPTZ
last_used_at       TIMESTAMPTZ
created_at         TIMESTAMPTZ NOT NULL
```

```sql
ALTER TABLE auth_session
    ADD CONSTRAINT fk_auth_session_user
    FOREIGN KEY (user_id) REFERENCES app_user (id) ON DELETE CASCADE;

CREATE UNIQUE INDEX ux_auth_session_token
    ON auth_session (refresh_token_hash);

CREATE INDEX idx_auth_session_user
    ON auth_session (user_id, expires_at);

CREATE INDEX idx_auth_session_expiry
    ON auth_session (expires_at);
```

Store only a SHA-256 hash of the refresh token. `family_id` supports refresh-token reuse detection.

### 5.3 `user_token` (optional until email is integrated)

```text
id         BIGSERIAL PRIMARY KEY
user_id    BIGINT NOT NULL
type       VARCHAR(32) NOT NULL
           -- EMAIL_VERIFY | PASSWORD_RESET
token_hash CHAR(64) NOT NULL
expires_at TIMESTAMPTZ NOT NULL
used_at    TIMESTAMPTZ
created_at TIMESTAMPTZ NOT NULL
```

```sql
ALTER TABLE user_token
    ADD CONSTRAINT fk_user_token_user
    FOREIGN KEY (user_id) REFERENCES app_user (id) ON DELETE CASCADE;

CREATE UNIQUE INDEX ux_user_token_hash
    ON user_token (token_hash);

CREATE INDEX idx_user_token_user
    ON user_token (user_id, type, expires_at);
```

---

## 6. Plans, subscriptions and billing

### 6.1 `plan`

```text
id                       SMALLSERIAL PRIMARY KEY
code                     VARCHAR(32) NOT NULL
name                     VARCHAR(80) NOT NULL
price_cents              INTEGER NOT NULL DEFAULT 0
currency                 CHAR(3)
billing_interval         VARCHAR(16)
                         -- MONTH | YEAR | NONE
max_links                INTEGER NOT NULL DEFAULT -1
custom_aliases           BOOLEAN NOT NULL DEFAULT FALSE
advanced_analytics       BOOLEAN NOT NULL DEFAULT FALSE
password_protection      BOOLEAN NOT NULL DEFAULT FALSE
ad_free_redirect         BOOLEAN NOT NULL DEFAULT FALSE
analytics_retention_days INTEGER
provider_price_id        VARCHAR(128)
entitlements             JSONB NOT NULL DEFAULT '{}'
is_active                BOOLEAN NOT NULL DEFAULT TRUE
created_at               TIMESTAMPTZ NOT NULL
updated_at               TIMESTAMPTZ NOT NULL
```

```sql
CREATE UNIQUE INDEX ux_plan_code ON plan (code);
```

Seed values from the current placeholder configuration:

| Capability | `FREE` | `PAID` |
| --- | --- | --- |
| `max_links` | 100 | -1 (unlimited) |
| `custom_aliases` | false | true |
| `advanced_analytics` | false | true |
| `password_protection` | false | true |
| `ad_free_redirect` | false | true |

Notes:

- `entitlements JSONB` accommodates future feature flags without a migration; core entitlements remain typed columns for query clarity.
- Guest limits are not a plan row. Guests have no account and no subscription; their limits belong in `platform_setting` or application configuration.
- `provider_price_id` maps the plan to the selected payment provider's price identifier.

### 6.2 `subscription`

```text
id                       BIGSERIAL PRIMARY KEY
user_id                  BIGINT NOT NULL
plan_id                  BIGINT NOT NULL
status                   VARCHAR(16) NOT NULL
                         -- INCOMPLETE | TRIALING | ACTIVE | PAST_DUE | CANCELED | EXPIRED
provider                 VARCHAR(32)
provider_customer_id     VARCHAR(128)
provider_subscription_id VARCHAR(128)
current_period_start     TIMESTAMPTZ
current_period_end       TIMESTAMPTZ
cancel_at_period_end     BOOLEAN NOT NULL DEFAULT FALSE
created_at               TIMESTAMPTZ NOT NULL
updated_at               TIMESTAMPTZ NOT NULL
```

```sql
ALTER TABLE subscription
    ADD CONSTRAINT fk_subscription_user
    FOREIGN KEY (user_id) REFERENCES app_user (id) ON DELETE CASCADE;

ALTER TABLE subscription
    ADD CONSTRAINT fk_subscription_plan
    FOREIGN KEY (plan_id) REFERENCES plan (id);

-- At most one entitlement-granting subscription per user.
CREATE UNIQUE INDEX ux_subscription_active
    ON subscription (user_id)
    WHERE status IN ('TRIALING', 'ACTIVE', 'PAST_DUE');

CREATE UNIQUE INDEX ux_subscription_provider
    ON subscription (provider, provider_subscription_id);
```

Entitlement resolution:

1. Find the user's `TRIALING`, `ACTIVE` or `PAST_DUE` subscription.
2. Use its `plan`.
3. If none exists, use the `FREE` plan.
4. A canceled or expired subscription falls back according to the approved grace-period rules.

### 6.3 `billing_event` (optional until payment integration)

```text
id                BIGSERIAL PRIMARY KEY
provider          VARCHAR(32) NOT NULL
provider_event_id VARCHAR(128) NOT NULL
event_type        VARCHAR(64) NOT NULL
payload           JSONB NOT NULL
status            VARCHAR(16) NOT NULL
                  -- RECEIVED | PROCESSED | FAILED | IGNORED
received_at       TIMESTAMPTZ NOT NULL
processed_at      TIMESTAMPTZ
```

```sql
CREATE UNIQUE INDEX ux_billing_event_provider
    ON billing_event (provider, provider_event_id);
```

This makes webhook processing idempotent, which is essential because payment providers retry events.

---

## 7. Links

### 7.1 `link`

Existing V1 columns:

```text
id              BIGSERIAL PRIMARY KEY
short_code      VARCHAR(32) NOT NULL
destination_url VARCHAR(2048) NOT NULL
owner_id        BIGINT
status          VARCHAR(16) NOT NULL
custom_alias    BOOLEAN NOT NULL DEFAULT FALSE
password_hash   VARCHAR(255)
expires_at      TIMESTAMPTZ
created_at      TIMESTAMPTZ NOT NULL
updated_at      TIMESTAMPTZ NOT NULL
deleted_at      TIMESTAMPTZ
version         BIGINT NOT NULL DEFAULT 0
```

Proposed additions:

```text
destination_hash CHAR(64)
-- SHA-256 of the canonical destination URL, for duplicate/abuse detection.
-- Not unique; the same destination may legitimately be shortened more than once.
```

Proposed constraints and indexes:

```sql
ALTER TABLE link
    ADD CONSTRAINT fk_link_owner
    FOREIGN KEY (owner_id) REFERENCES app_user (id) ON DELETE CASCADE;

ALTER TABLE link
    ADD CONSTRAINT ck_link_status
    CHECK (status IN ('ACTIVE', 'DISABLED', 'BLOCKED', 'DELETED'));

-- Guest links cannot use paid-only features.
ALTER TABLE link
    ADD CONSTRAINT ck_link_guest_features
    CHECK (owner_id IS NOT NULL OR (custom_alias = FALSE AND password_hash IS NULL));

-- Replace the case-sensitive V1 unique index.
DROP INDEX IF EXISTS ux_link_short_code;
CREATE UNIQUE INDEX ux_link_short_code_lower
    ON link (lower(short_code));

CREATE INDEX idx_link_owner_created
    ON link (owner_id, created_at DESC)
    WHERE deleted_at IS NULL;

CREATE INDEX idx_link_expiry
    ON link (expires_at)
    WHERE status = 'ACTIVE' AND deleted_at IS NULL;
```

Important: the short-code uniqueness index is **not** limited to non-deleted rows. Deleted codes must remain unavailable forever to prevent old shared URLs from resolving to a new destination.

`EXPIRED` is intentionally not a `status` value. Expiry is derived from `expires_at`, matching the existing `LinkStatus` design.

### 7.2 `reserved_alias`

```text
alias      VARCHAR(32) PRIMARY KEY
           -- stored lowercase
reason     VARCHAR(255)
created_at TIMESTAMPTZ NOT NULL
```

Seed this table from the reserved aliases currently listed in `application.yml` (`api`, `admin`, `auth`, `login`, `verify`, etc.). Keeping it in the database allows administrators to manage reserved words without a deployment.

### 7.3 `blocked_destination` (optional)

```text
id         BIGSERIAL PRIMARY KEY
domain     VARCHAR(253) NOT NULL
reason     VARCHAR(255)
created_by BIGINT
created_at TIMESTAMPTZ NOT NULL
expires_at TIMESTAMPTZ
```

```sql
CREATE UNIQUE INDEX ux_blocked_destination_domain
    ON blocked_destination (domain);

ALTER TABLE blocked_destination
    ADD CONSTRAINT fk_blocked_destination_creator
    FOREIGN KEY (created_by) REFERENCES app_user (id) ON DELETE SET NULL;
```

Used by URL validation and moderation. Domain matching rules (exact host vs. subdomains) must be documented with the moderation policy.

### 7.4 `link_tag` (optional)

The SoW uses the word "organize", but tagging/folders are not an explicit functional requirement. If confirmed:

```text
tag:
  id         BIGSERIAL PRIMARY KEY
  user_id    BIGINT NOT NULL FK -> app_user(id) ON DELETE CASCADE
  name       VARCHAR(40) NOT NULL
  created_at TIMESTAMPTZ NOT NULL
  UNIQUE (user_id, lower(name))

link_tag:
  link_id BIGINT NOT NULL FK -> link(id) ON DELETE CASCADE
  tag_id  BIGINT NOT NULL FK -> tag(id) ON DELETE CASCADE
  PRIMARY KEY (link_id, tag_id)
```

---

## 8. Analytics

### 8.1 `link_click`

One row per successful short-link visit. A visit that fails the password gate or never completes the ad interstitial is not counted as a click; ad views are tracked separately.

```text
id                BIGSERIAL PRIMARY KEY
link_id           BIGINT NOT NULL
clicked_at        TIMESTAMPTZ NOT NULL
country_code      CHAR(2)
region            VARCHAR(64)
device_type       VARCHAR(16)
                  -- DESKTOP | MOBILE | TABLET | BOT | OTHER
os                VARCHAR(32)
browser           VARCHAR(32)
referrer_host     VARCHAR(255)
referrer_category VARCHAR(16)
                  -- DIRECT | SEARCH | SOCIAL | REFERRAL | OTHER
visitor_hash      CHAR(64)
is_unique         BOOLEAN NOT NULL DEFAULT FALSE
is_bot            BOOLEAN NOT NULL DEFAULT FALSE
```

```sql
ALTER TABLE link_click
    ADD CONSTRAINT fk_link_click_link
    FOREIGN KEY (link_id) REFERENCES link (id) ON DELETE CASCADE;

CREATE INDEX idx_link_click_link_time
    ON link_click (link_id, clicked_at DESC);

CREATE INDEX idx_link_click_time
    ON link_click (clicked_at);
```

Unique-click approach:

- Compute `visitor_hash = HMAC(secret, ip + user_agent + link_id + UTC_date)`.
- Never store the raw IP address.
- Set `is_unique` during ingestion using a Redis key with the approved unique-click window (for example, 24 hours).
- This is an estimate, as the SoW requires. If Redis state is lost, fall back to `COUNT(DISTINCT visitor_hash)` for the requested period.
- The exact unique-click window and the definition of a "click" remain open decisions and must be documented in the analytics specification.

At higher volume, partition `link_click` by month on `clicked_at` and drop partitions when the retention period expires.

### 8.2 `link_daily_metric` (optional rollup)

```text
link_id       BIGINT NOT NULL
metric_date   DATE NOT NULL
clicks        INTEGER NOT NULL DEFAULT 0
unique_clicks INTEGER NOT NULL DEFAULT 0
PRIMARY KEY (link_id, metric_date)
```

### 8.3 `link_daily_breakdown` (optional rollup)

```text
link_id        BIGINT NOT NULL
metric_date    DATE NOT NULL
dimension      VARCHAR(16) NOT NULL
               -- COUNTRY | REGION | DEVICE | OS | BROWSER | REFERRER
dimension_value VARCHAR(64) NOT NULL
clicks         INTEGER NOT NULL DEFAULT 0
unique_clicks  INTEGER NOT NULL DEFAULT 0
PRIMARY KEY (link_id, metric_date, dimension, dimension_value)
```

Rollups keep dashboard queries fast and allow raw click data to be purged sooner than aggregate data. They can be populated by a nightly job once volume justifies them.

### 8.4 `ad_impression` (optional)

The advertising provider remains authoritative for revenue. Store local impressions only if reconciliation is required.

```text
id                BIGSERIAL PRIMARY KEY
link_id           BIGINT NOT NULL
shown_at          TIMESTAMPTZ NOT NULL
provider          VARCHAR(32)
provider_event_id VARCHAR(128)
revenue_micros    BIGINT
currency          CHAR(3)
```

```sql
ALTER TABLE ad_impression
    ADD CONSTRAINT fk_ad_impression_link
    FOREIGN KEY (link_id) REFERENCES link (id) ON DELETE CASCADE;
```

---

## 9. Trust, safety and administration

### 9.1 `link_report`

```text
id               BIGSERIAL PRIMARY KEY
link_id          BIGINT NOT NULL
reporter_user_id BIGINT
reporter_email   VARCHAR(320)
reason_code      VARCHAR(32) NOT NULL
                 -- PHISHING | MALWARE | SPAM | DECEPTIVE | ADULT | OTHER
details          TEXT
status           VARCHAR(16) NOT NULL DEFAULT 'OPEN'
                 -- OPEN | REVIEWING | RESOLVED | DISMISSED
reviewed_by      BIGINT
reviewed_at      TIMESTAMPTZ
resolution_note  TEXT
created_at       TIMESTAMPTZ NOT NULL
updated_at       TIMESTAMPTZ NOT NULL
```

```sql
ALTER TABLE link_report
    ADD CONSTRAINT fk_link_report_link
    FOREIGN KEY (link_id) REFERENCES link (id) ON DELETE CASCADE;

ALTER TABLE link_report
    ADD CONSTRAINT fk_link_report_reporter
    FOREIGN KEY (reporter_user_id) REFERENCES app_user (id) ON DELETE SET NULL;

ALTER TABLE link_report
    ADD CONSTRAINT fk_link_report_reviewer
    FOREIGN KEY (reviewed_by) REFERENCES app_user (id) ON DELETE SET NULL;

CREATE INDEX idx_link_report_link ON link_report (link_id);
CREATE INDEX idx_link_report_status ON link_report (status, created_at);
```

Anonymous reports are allowed by FR-17, hence nullable `reporter_user_id`. The reporter's IP should not be stored raw; if abuse control requires it, store a short-lived hash.

### 9.2 `audit_log`

Append-only. Sensitive administrative actions and important account/plan changes are written here with actor, action and timestamp (FR-18).

```text
id            BIGSERIAL PRIMARY KEY
actor_user_id BIGINT
actor_role    VARCHAR(16)
action        VARCHAR(64) NOT NULL
              -- USER_SUSPENDED | USER_REINSTATED | LINK_DISABLED | LINK_DELETED
              -- | REPORT_RESOLVED | PLAN_CHANGED | SETTING_UPDATED | ...
target_type   VARCHAR(32)
target_id     VARCHAR(64)
metadata      JSONB
request_id    VARCHAR(64)
created_at    TIMESTAMPTZ NOT NULL
```

```sql
ALTER TABLE audit_log
    ADD CONSTRAINT fk_audit_log_actor
    FOREIGN KEY (actor_user_id) REFERENCES app_user (id) ON DELETE SET NULL;

CREATE INDEX idx_audit_log_created ON audit_log (created_at DESC);
CREATE INDEX idx_audit_log_actor ON audit_log (actor_user_id, created_at DESC);
CREATE INDEX idx_audit_log_target ON audit_log (target_type, target_id);
```

`actor_role` and a snapshot of the actor's identity in `metadata` preserve context after an account is deleted. Do not store secrets or password material in `metadata`.

### 9.3 `platform_setting`

```text
key        VARCHAR(64) PRIMARY KEY
value      JSONB NOT NULL
updated_by BIGINT
updated_at TIMESTAMPTZ NOT NULL
```

```sql
ALTER TABLE platform_setting
    ADD CONSTRAINT fk_platform_setting_updater
    FOREIGN KEY (updated_by) REFERENCES app_user (id) ON DELETE SET NULL;
```

Candidate settings: guest link retention days, ad interstitial toggle, default expiration, free-tier link quota and maintenance switches. Secrets must stay in environment variables or a secret manager, never in this table.

---

## 10. Status and enum values

| Domain | Values |
| --- | --- |
| User role | `USER`, `ADMIN`, `SUPER_ADMIN` (optional) |
| User status | `ACTIVE`, `SUSPENDED`, `DISABLED`, `DELETED` |
| Link status | `ACTIVE`, `DISABLED`, `BLOCKED`, `DELETED` |
| Subscription status | `INCOMPLETE`, `TRIALING`, `ACTIVE`, `PAST_DUE`, `CANCELED`, `EXPIRED` |
| Report status | `OPEN`, `REVIEWING`, `RESOLVED`, `DISMISSED` |
| Report reason | `PHISHING`, `MALWARE`, `SPAM`, `DECEPTIVE`, `ADULT`, `OTHER` |
| User token type | `EMAIL_VERIFY`, `PASSWORD_RESET` |
| Device type | `DESKTOP`, `MOBILE`, `TABLET`, `BOT`, `OTHER` |
| Referrer category | `DIRECT`, `SEARCH`, `SOCIAL`, `REFERRAL`, `OTHER` |
| Analytics dimension | `COUNTRY`, `REGION`, `DEVICE`, `OS`, `BROWSER`, `REFERRER` |

Enforce these with `CHECK` constraints where the value set is stable.

---

## 11. Data retention and privacy

| Data | Proposed retention | Mechanism |
| --- | --- | --- |
| Raw `link_click` rows | `ANALYTICS_RETENTION_DAYS` (default 365) | Monthly partitions or scheduled delete |
| Daily rollups | Longer than raw data; policy decision | Keep unless storage becomes a concern |
| `audit_log` | 1–2 years or per policy | Scheduled purge after export |
| Expired `auth_session` rows | Expiry + short grace period | Scheduled cleanup |
| Expired `user_token` rows | Expiry + short grace period | Scheduled cleanup |
| Soft-deleted links | Per guest/account retention policy | Purge job; short codes remain reserved |
| `ad_impression` rows | Provider reporting period | Scheduled purge |

Privacy rules:

- Never store raw IP addresses for analytics; store only a salted hash.
- Geographic data is coarse (country/region), never precise GPS.
- Store only the referrer host/category, not the full referring URL.
- Parse user agents into device/OS/browser fields; do not retain the raw analytics user agent.
- Hash passwords and tokens with industry-standard algorithms.
- Keep secrets outside the database and source control.
- Document the analytics definitions and consent/cookie requirements before public launch.

---

## 12. Traceability to the SoW

| SoW requirement | Tables |
| --- | --- |
| FR-01–04 URL creation, validation, redirection, guest creation | `link` |
| FR-05 Authentication | `app_user`, `auth_session`, `user_token` |
| FR-06 Dashboard | `link` queried by `owner_id` |
| FR-07–08 Link management and custom aliases | `link`, `plan`, `subscription`, `reserved_alias` |
| FR-09–10 Analytics and advanced analytics | `link_click`, optional rollups |
| FR-11 QR codes | No table; generate on demand from the short URL |
| FR-12–13 Expiration and password protection | `link.expires_at`, `link.password_hash`, `plan` |
| FR-14 Ad interstitial | `plan.ad_free_redirect`, application config, optional `ad_impression` |
| FR-15 Subscription entitlements | `plan`, `subscription` |
| FR-16 Administration | `app_user.role`, `link.status`, `platform_setting`, `audit_log` |
| FR-17 Reporting | `link_report` |
| FR-18 Audit history | `audit_log` |
| FR-19 Plan and usage limits | `plan.max_links`; rate limits in Redis, not PostgreSQL |
| FR-20 Error handling | No schema impact |

---

## 13. Migration plan

Existing migration:

```text
V1__init.sql  -> link
```

Proposed sequence:

```text
V2__identity_and_auth.sql
    app_user, auth_session, user_token

V3__plans_and_subscriptions.sql
    plan, subscription, billing_event
    Seed FREE and PAID plans from approved configuration.

V4__link_ownership.sql
    Add owner_id FK.
    Add status and guest-feature CHECK constraints.
    Replace the case-sensitive short-code index with lower(short_code).
    Add destination_hash.

V5__analytics.sql
    link_click, optional rollups, optional ad_impression.

V6__moderation_and_admin.sql
    link_report, audit_log, platform_setting,
    reserved_alias, blocked_destination.
```

Migration notes:

1. Existing `link` rows with `owner_id = NULL` become guest links when the FK is added.
2. Before creating `ux_link_short_code_lower`, check existing rows for codes that differ only by case.
3. Apply `V2` before `V4` because the link ownership FK depends on `app_user`.
4. Set `spring.jpa.hibernate.ddl-auto` to `validate` once Flyway owns the schema. The current `update` setting allows Hibernate to alter tables outside migrations.
5. Test migrations against a copy of production data before deployment.
6. Keep every migration forward-only; use a new migration for corrections.

---

## 14. Open decisions affecting the schema

These items are unresolved in the SoW and must be confirmed before the schema is treated as final:

| Decision | Schema impact |
| --- | --- |
| Guest link retention period | Purge job policy and `platform_setting` value |
| Free/paid quotas, pricing and billing period | Seed values in `plan`; `max_links` and price columns |
| Payment provider | `subscription` provider fields and `billing_event` |
| Email provider | Whether `user_token` is needed now, plus verification/reset flow |
| Definition of a click | Whether `link_click` records visits or completed redirects |
| Unique-click window and estimate method | `is_unique` ingestion logic, Redis TTL and documentation |
| Analytics retention and geo granularity | Partitioning/purge jobs, `country_code`/`region` |
| Whether advanced analytics data is collected for free links | Data collection and access rules |
| Ad provider and revenue reconciliation | Whether `ad_impression` is needed |
| Administrator vs super-administrator separation | `app_user.role` values |
| "Organize" links | Whether `link_tag`/folders are in scope |
| Account deletion policy | FK behavior: cascade delete vs anonymize and retain links |
| Paid redirect treatment (ad-free confirmation) | `plan.ad_free_redirect` seed value |

---

## 15. Related documents

- `backend/src/main/resources/db/migration/V1__init.sql`
- `backend/src/main/resources/application.yml`
- `README.md`
- Statement of Work v1.0, sections 5–8, 10 and Appendix A
