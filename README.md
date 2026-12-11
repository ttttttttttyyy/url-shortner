# url-shortner
# URL Shortener Platform

A full-stack URL shortening platform designed to simplify link sharing while providing link management, traffic analytics, and subscription-based features.

## Project Overview

The platform allows users to convert long URLs into short, shareable links. It provides link management tools, traffic statistics, and additional features depending on the user's subscription plan.

The system also includes an administrative interface for managing users, monitoring platform activity, and moderating links.

## Technology Stack

| Layer          | Technology           |
| -------------- | -------------------- |
| Frontend       | Next.js, TypeScript  |
| Backend        | Spring Boot          |
| Authentication | Spring Security, JWT |
| Database       | PostgreSQL           |

## Main Features

### 1. URL Shortening

- Generate short links from long URLs.
- Automatically generate unique short codes.
- Copy and share shortened links.
- Support link expiration options.
- Generate QR codes for shortened URLs.

### 2. User Management

**Guest Users**

- Shorten URLs without creating an account.
- Copy and share generated links.

**Registered Users**

- Access a personal dashboard.
- Create, view, edit, and delete their links.
- Monitor basic link statistics.
- Manage link expiration settings.
- Verify their email with a six-digit code before signing in, change their
  email through a verified code flow, and reset a forgotten password by email.

**Premium Users**

- Create custom short URLs.
- Access advanced traffic analytics.
- Protect links with passwords.
- Benefit from an ad-free redirection experience.

### 3. Analytics

The platform provides statistics to help users understand how their links are accessed.

Depending on the subscription plan, analytics may include:

- Total clicks.
- Geographic distribution by country.
- Device and operating system information.
- Browser statistics.
- Referrer information.

### 4. Advertising

The platform uses an advertising-based model for free link redirections.

- Display clearly identified advertisements before redirection.
- Provide users with a clear action to continue to the destination.
- Support an ad-free experience for eligible premium users.

### 5. Administration

Administrators have access to a dedicated dashboard for platform management.

Main administrative capabilities include:

- View and manage registered users.
- Disable user accounts when necessary.
- Suspend or delete abusive links.
- Review user reports.
- Monitor platform statistics.
- Manage platform settings.
- Access administrative activity logs.

## Security

Security is an essential part of the platform.

The application uses:

- JWT-based authentication.
- Spring Security for authorization and access control.
- Password hashing for secure credential storage.
- Role-based access restrictions.
- Input validation and URL verification.
- Protection against abusive link creation through rate limiting.
- Moderation and reporting mechanisms.

## Configuration notes

Rate limiting for guest link creation (FR-04) is configured through environment
variables:

| Variable | Default | Purpose |
| --- | --- | --- |
| `RATE_LIMIT_ENABLED` | `true` | Master switch for all rate-limit policies |
| `RATE_LIMIT_WINDOW` | `1m` | Burst window (Spring `Duration` syntax) |
| `RATE_LIMIT_GUEST_CREATE` | `5` | Guest creations per address per burst window |
| `RATE_LIMIT_GUEST_CREATE_DAILY` | `50` | Guest sustained rate per 24 hours; `0` disables |
| `RATE_LIMIT_GLOBAL_GUEST_CREATE` | `0` | Optional per-instance global cap; `0` disables |
| `RATE_LIMIT_USER_CREATE` | `30` | Free creations per user per window (FR-05/FR-19) |
| `RATE_LIMIT_PAID_CREATE` | `120` | Paid creations per user per window (FR-19) |
| `PLAN_FREE_MAX_LINKS` | `100` | Free account link quota; creation stops at the limit (FR-19) |
| `PLAN_PAID_MAX_LINKS` | `-1` | Paid account link quota (`-1` = unlimited) |
| `RATE_LIMIT_REGISTER` | `5` | Registrations per address per window (FR-05) |
| `RATE_LIMIT_LOGIN` | `10` | Login attempts per account per window (FR-05) |
| `RATE_LIMIT_LOGIN_IP` | `60` | Login attempts per address per window (FR-05) |
| `RATE_LIMIT_REPORT` | `10` | Abuse reports per address per window (FR-17) |
| `TRUSTED_PROXIES` | loopback only | Java regex of direct peers allowed to supply `X-Forwarded-For` |
| `ANALYTICS_GEO_DB_DIR` | `./data/geo` | Directory holding the auto-installed DB-IP Country Lite MMDB (FR-10); use a persistent volume in production |
| `ANALYTICS_GEO_AUTO_UPDATE` | `true` | Download/refresh the geo database on a schedule; `false` loads a pre-seeded database only |

Authentication (FR-05) uses a short-lived bearer JWT plus an opaque refresh
cookie. Configure it with:

| Variable | Default | Purpose |
| --- | --- | --- |
| `JWT_SECRET` | dev placeholder | HMAC key (at least 32 bytes); set this in production |
| `JWT_ISSUER` | `shortly` | Expected JWT issuer |
| `JWT_AUDIENCE` | `shortly-web` | Expected JWT audience |
| `JWT_ACCESS_TTL` | `15m` | Access token lifetime |
| `JWT_REFRESH_TTL` | `7d` | Refresh token lifetime |
| `AUTH_REFRESH_COOKIE_NAME` | `SHORTLY_REFRESH` | Refresh cookie name |
| `AUTH_REFRESH_COOKIE_PATH` | `/api/v1/auth` | Refresh cookie path |
| `AUTH_REFRESH_COOKIE_SECURE` | `true` | Disable only for local plain HTTP |
| `AUTH_REFRESH_COOKIE_SAME_SITE` | `Lax` | Refresh cookie `SameSite` attribute |
| `BCRYPT_STRENGTH` | `10` | Password hashing cost |
| `RESEND_API_KEY` | empty | Resend SDK key; empty keeps codes in memory locally |
| `RESEND_TEMPLATE_ID` | published template id | Resend template that renders the six-digit code |
| `VERIFICATION_CODE_LENGTH` | `6` | Number of digits in verification codes |
| `VERIFICATION_CODE_TTL` | `5m` | Code lifetime |
| `VERIFICATION_CODE_MAX_ATTEMPTS` | `5` | Wrong attempts before a code is burned |
| `VERIFICATION_RESEND_COOLDOWN` | `60s` | Minimum interval between two codes |
| `CORS_ALLOWED_ORIGINS` | localhost dev origins | Explicit browser origin allow-list |
| `PAYPAL_MODE` | `sandbox` | PayPal API mode (`sandbox` or `live`) |
| `PAYPAL_CLIENT_ID` | empty | PayPal OAuth client id |
| `PAYPAL_CLIENT_SECRET` | empty | PayPal OAuth secret |
| `PAYPAL_WEBHOOK_ID` | empty | Webhook id used for signature verification |
| `PAID_PRICE_AMOUNT` | `9.99` | Paid plan checkout amount |
| `PAID_PRICE_CURRENCY` | `USD` | Paid plan checkout currency |
| `ADS_ENABLED` | `true` (prod) / `false` (dev) | Master switch for the ad interstitial |
| `ADS_INTERSTITIAL_ENABLED` | `true` | Interstitial-specific switch |
| `ADS_PROVIDER` | `none` | `none` placeholder, or `gpt-test` for Google's public test slots |
| `ADS_SCRIPT_URL` | empty | Provider script URL for non-GPT providers |
| `ADS_AD_SLOT` | `/6355419/Travel/Europe/France/Paris` | GPT test ad-unit path |
| `ADS_GPT_SCRIPT_URL` | Google GPT CDN | GPT library URL |
| `ADS_AD_COUNT` | `5` | Number of GPT test slots (1–10) |
| `ADS_WAIT_SECONDS` | `15` | Countdown before JS creates the Continue link |
| `ADS_CONTINUE_TTL` | `90s` | Continue-token and cookie lifetime |
| `ANALYTICS_RETENTION_DAYS` | `365` | Click-event retention; nightly purge, `<= 0` disables |

`TRUSTED_PROXIES` is a regex, not a CIDR list. The default is:

```sh
TRUSTED_PROXIES='127\.0\.0\.1|::1'
```

Quote it in the shell so the `|` is not treated as a pipe. Set it to the address
of your reverse proxy or Docker bridge network; leaving the default on a
directly exposed port means clients can spoof their address and bypass per-IP
limits.

Creation and validation decisions are documented in
`docs/fr-01-url-shortening.md` and `docs/fr-02-url-validation.md`.

Rate-limit state is in memory: it is per instance and resets on restart. See
`docs/fr-04-guest-creation.md` for the full behavior, the guest-retention
deferral and the FR-04 boundaries. Authentication endpoints, token handling
and the deferred email flows are documented in
`docs/fr-05-authentication.md`. The authenticated dashboard data contract is in
`docs/fr-06-dashboard.md`, owned-link updates/deletion in
`docs/fr-07-link-management.md`, paid custom aliases in
`docs/fr-08-custom-aliases.md`, basic analytics in
`docs/fr-09-analytics.md`, paid breakdowns in
`docs/fr-10-advanced-analytics.md`, QR codes in
`docs/fr-11-qr-codes.md`, link expiration in
`docs/fr-12-expiration.md`, password-protected links in
`docs/fr-13-password-protection.md`, the ad interstitial in
`docs/fr-14-ad-interstitial.md`, subscriptions and PayPal billing in
`docs/fr-15-subscription-entitlements.md`, admin moderation in
`docs/fr-16-administration.md`, public reporting in
`docs/fr-17-reporting.md`, audit history in
`docs/fr-18-audit-history.md`, plan limits in
`docs/fr-19-plan-limits.md`, and the global error contract in
`docs/fr-20-error-handling.md`.

Backend package structure and dependency rules are described in
[docs/ARCHITECTURE.md](docs/ARCHITECTURE.md). To skip formatting-only commits in
`git blame`, run `git config blame.ignoreRevsFile .git-blame-ignore-revs` once
after cloning; GitHub's blame view picks up the file automatically.

## Project Scope

The project covers the development of a complete URL shortening platform, including:

- Web application and user interface.
- Backend REST services.
- PostgreSQL database integration.
- Authentication and user management.
- URL creation and redirection.
- Link management and analytics.
- QR code generation.
- Subscription and premium feature management.
- Advertising integration.
- Administrative dashboard.
- Deployment preparation, testing, and documentation.

## Project Status

The project is under development. Features and integrations are implemented progressively according to the project specifications.

Some external services, including hosting, domain registration, advertising, payment processing, and email delivery, remain subject to provider selection and configuration.

## Contributors

Bichou Farouk , Mohamed Amine Bakali.
