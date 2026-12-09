# FR-05 — User authentication

| Item | Value |
| --- | --- |
| Status | Implemented |
| Scope | `POST /api/v1/auth/register`, `/verify-email`, `/verify-email/resend`, `/verify-email/confirm-change`, `/login`, `/refresh`, `/logout`, `GET /api/v1/auth/me`, `PATCH /api/v1/auth/me`, `/change-password`, `/password-reset/request`, `/password-reset/resend`, `/password-reset/confirm` |
| Source | Statement of Work v1.0, FR-05 (routes were proposed pending the OpenAPI contract) |
| Related code | `SecurityConfig`, `JwtAuthenticationFilter`, `JwtService`, `AuthController`, `AuthServiceImpl`, `VerificationCodeServiceImpl`, `ResendEmailSender`, `V2__identity_and_auth.sql`, `V11__email_verification.sql` |

## Requirement

> Users shall be able to register, sign in, sign out and retrieve their authenticated account profile.

The SoW route list was explicitly *proposed* pending the contract. This
implementation keeps those routes, adds `POST /auth/refresh` to keep access
tokens short-lived, and adds the account/recovery flows the frontend calls.
Registration no longer signs the user in: an email code must be verified first,
and login is blocked until then. Codes are delivered by Resend through the
published template `63b6de78-0442-4aa1-826c-999d7e6aa5d0`.

## Endpoints

| Method | Path | Auth | Success | Notes |
| --- | --- | --- | --- | --- |
| `POST` | `/api/v1/auth/register` | none | `201` | Creates an unverified `USER`, mails a code, returns the profile and **no tokens** |
| `POST` | `/api/v1/auth/verify-email` | none | `200` | `{email, code}`; consumes the code, marks the address verified and signs in |
| `POST` | `/api/v1/auth/verify-email/resend` | none | `202` | `{email}`; 60s cooldown, generic response |
| `POST` | `/api/v1/auth/login` | none | `200` | Generic `401` on unknown email, wrong password, disabled or unverified account |
| `POST` | `/api/v1/auth/refresh` | refresh cookie | `200` | Rotates the refresh token; `401` clears the cookie |
| `POST` | `/api/v1/auth/logout` | refresh cookie | `204` | Revokes the current session, clears the cookie; idempotent |
| `GET` | `/api/v1/auth/me` | bearer token | `200` | Reads the profile from the database on every request |
| `PATCH` | `/api/v1/auth/me` | bearer token | `200` | Blank email = unchanged; filled email = pending + code; display name clearable |
| `POST` | `/api/v1/auth/verify-email/confirm-change` | bearer token | `200` | `{code}` applies `pendingEmail`; `400` if none pending |
| `POST` | `/api/v1/auth/change-password` | bearer token | `204` | `{currentPassword, newPassword}`; `403` on wrong current, revokes other sessions |
| `POST` | `/api/v1/auth/password-reset/request` | none | `202` | `{email}`; always generic, mails a code when the account exists |
| `POST` | `/api/v1/auth/password-reset/resend` | none | `202` | `{email}`; 60s cooldown, generic response |
| `POST` | `/api/v1/auth/password-reset/confirm` | none | `204` | `{email, code, newPassword}`; revokes every session |

Successful auth responses and authentication/rate-limit failures (401/429)
carry `Cache-Control: no-store`. All failures use the RFC 9457 problem-detail
contract. Disabling an account only affects bearer-authenticated routes; the
access token itself remains cryptographically valid until expiry.

### Response shape

`login`, `refresh` and `verify-email` return the same body; the refresh token is
never in it:

```json
{
  "accessToken": "<signed JWT>",
  "tokenType": "Bearer",
  "expiresIn": 900,
  "user": {
    "id": 7,
    "email": "alice@example.com",
    "pendingEmail": null,
    "displayName": "Alice",
    "role": "USER",
    "planTier": "FREE",
    "emailVerified": true,
    "createdAt": "2026-11-19T14:25:25.929Z"
  }
}
```

`register`, `GET /me`, `PATCH /me` and `confirm-change` return the `user` object
alone. `pendingEmail` is `null` unless a verified email change is outstanding.

## Token model

### Access token

- Short-lived HMAC-SHA256 JWT (15 minutes by default).
- Sent in `Authorization: Bearer <token>`.
- Claims: `sub` (numeric user id), `iss`, `aud`, `iat`, `exp`, `jti`, `email`,
  `role`, `tier`.
- `JwtService` signs it; `JwtDecoder` validates signature, issuer, audience and
  expiry. The secret must be at least 32 bytes, otherwise startup fails.
- `JwtAuthenticationFilter` turns it into an `AuthenticatedUser` principal.
  A *missing* header leaves the request anonymous; a *present but invalid*
  header is rejected with `401` even on public endpoints, so a stale token
  cannot silently turn an authenticated request into a guest request.
- Tier is `FREE` until FR-15 resolves subscriptions. The claim is signed at
  issuance, so a role change or a paid-tier downgrade keeps its old value for
  up to 15 minutes. Profile endpoints resolve the tier fresh on each request.

### Refresh token

- 256 bits of `SecureRandom`, Base64URL-encoded, sent only as a cookie.
- Cookie: `SHORTLY_REFRESH=<token>; Path=/api/v1/auth; HttpOnly; Secure; SameSite=Lax; Max-Age=604800`.
  `Secure` is disabled only by the `dev`/`test` profiles for plain HTTP.
  There is no `Domain` attribute (host-only cookie).
- The server stores only `SHA-256(token)` in `auth_session`; the raw value
  exists in the cookie and nowhere else.
- Each `refresh` rotates the token: the old row is revoked and a new row in the
  same `family_id` is inserted. Rotation is serialized with a pessimistic row
  lock, so concurrent refreshes cannot both succeed with the same token.
- Presenting a rotated token revokes every session in its family.
- `logout` revokes only the presented session; `change-password` revokes other
  families but keeps the current one; `confirm-password-reset` revokes all of
  them. Access tokens are not revoked — they live at most 15 minutes.
- A scheduled cleanup removes sessions expired more than 30 days ago.

## Verification codes

- Six digits from `SecureRandom`; only `SHA-256(code)` is stored in
  `email_verification_token`, and only one code is active per user and purpose.
- Five-minute expiry, five wrong attempts (then the code is burned), single-use
  consumption, and a 60-second resend cooldown that invalidates the old code.
- Purpose isolation: `EMAIL_VERIFY`, `EMAIL_CHANGE` and `PASSWORD_RESET` codes
  cannot be exchanged between flows.
- The code is sent as the `verfication_number` variable of the published Resend
  template. `from` and `subject` come from that template, so the SDK request
  carries only `to` and the template variables — never `html`, `text` or
  `subject` alongside a template.
- Without `RESEND_API_KEY`, a local sender keeps the code in memory (never
  logged) so development and tests can complete the flow without real mail.
- `verify-email` issues the first session. `confirm-change` keeps the existing
  session and swaps `pendingEmail` into `email`.
- Password-reset request/resend always answer `202` and reveal nothing about
  whether the account exists.

## Data model

Flyway `V2__identity_and_auth.sql` adds:

- `app_user` — normalized unique `email`, bcrypt `password_hash`, `role`
  (`USER`/`ADMIN`), `status` (`ACTIVE`/`DISABLED`), timestamps and a version
  column. Emails are lowercased by the application before insert and lookup.
- `auth_session` — `user_id` (cascade delete), token hash (unique), `family_id`,
  hashed client address and truncated user agent, expiry, revocation and usage
  timestamps.
- `link.owner_id` gains a foreign key to `app_user` with `ON DELETE SET NULL`.

Flyway `V11__email_verification.sql` adds:

- `app_user.pending_email` — the address awaiting code confirmation. It is not
  used for login; `email` only changes when the code is confirmed.
- `email_verification_token` — `user_id` (cascade delete), `purpose`,
  destination `email`, `code_hash`, `expires_at`, `consumed_at`, `attempts` and
  `created_at`. Indexes support user/flow cleanup and address lookups.

Admins (`ADMIN` role) are reserved for FR-16; registration never grants one.
Only `ACTIVE` accounts can sign in, refresh or read their profile. Unverified
accounts cannot sign in at all.

## Abuse prevention

| Scope | Key | Limit | Where |
| --- | --- | --- | --- |
| `AUTH_REGISTRATION` | salted hash of client address | 5 / window | `RateLimited` interceptor, before body binding |
| `AUTH_LOGIN` (address) | salted hash of client address | 60 / window | `RateLimited` interceptor, before body binding |
| `AUTH_LOGIN` (account) | SHA-256 of normalized email | 10 / window | `AuthRateLimitGuard` inside `AuthServiceImpl` |

The address limit is deliberately higher for login because NAT shares one
address. Rejections return `429` with `Retry-After`, `Cache-Control: no-store`
and a `policy` property. Auth buckets are in memory: per instance and reset on
restart.

Code attempts and resends are governed by the verification policy above, not
by the rate-limit interceptor. Resend cooldowns answer `202` without changing
state, so public endpoints cannot be used to probe accounts. Password change
while signed in has no additional rate limit.

## Security decisions

- **Passwords.** Bcrypt (strength 10 in production, 4 in tests). Passwords
  above bcrypt's 72-byte input limit are rejected with `400`. Unknown-email
  logins run a dummy bcrypt verification so account existence is not leaked
  through response time.
- **Non-enumeration.** Wrong password, unknown email, disabled and unverified
  accounts all return the same `401` problem detail. Password-reset requests
  and resends always return `202`. Duplicate registration and a taken pending
  email are the intentional `409` exceptions.
- **CSRF.** Disabled at the filter chain. State-changing API calls need a
  bearer token; the refresh cookie is `HttpOnly`, `SameSite=Lax`, host-only and
  confined to `/api/v1/auth`. CORS origins come from an explicit allow-list
  (`CORS_ALLOWED_ORIGINS`).
- **Least privilege.** `/api/v1/**` requires authentication except for guest
  link creation and the public auth routes (register, verify, resend, login,
  refresh, logout, password-reset request/resend/confirm). Email-change
  confirmation stays authenticated.
- **Secrets.** JWT secret, `RESEND_API_KEY` and other settings come from the
  environment; no secret is committed. An empty key selects the local sender.

## Configuration

| Variable | Default | Purpose |
| --- | --- | --- |
| `JWT_SECRET` | dev placeholder | HMAC key, at least 32 bytes; **set in production** |
| `JWT_ISSUER` | `shortly` | Expected `iss` claim |
| `JWT_AUDIENCE` | `shortly-web` | Expected `aud` claim |
| `JWT_ACCESS_TTL` | `15m` | Access token lifetime |
| `JWT_REFRESH_TTL` | `7d` | Refresh token / cookie lifetime |
| `AUTH_REFRESH_COOKIE_NAME` | `SHORTLY_REFRESH` | Cookie name |
| `AUTH_REFRESH_COOKIE_PATH` | `/api/v1/auth` | Cookie path |
| `AUTH_REFRESH_COOKIE_SECURE` | `true` | Set `false` only for plain-HTTP dev |
| `AUTH_REFRESH_COOKIE_SAME_SITE` | `Lax` | Cookie `SameSite` attribute |
| `BCRYPT_STRENGTH` | `10` | Password hashing cost (4–31) |
| `RATE_LIMIT_LOGIN` | `10` | Logins per account per window |
| `RATE_LIMIT_LOGIN_IP` | `60` | Login attempts per address per window |
| `RATE_LIMIT_REGISTER` | `5` | Registrations per address per window |
| `RESEND_API_KEY` | empty | Resend SDK key; empty selects the local sender |
| `RESEND_TEMPLATE_ID` | published template id | Published Resend template used for codes |
| `VERIFICATION_CODE_LENGTH` | `6` | Number of digits in a code |
| `VERIFICATION_CODE_TTL` | `5m` | Code lifetime |
| `VERIFICATION_CODE_MAX_ATTEMPTS` | `5` | Wrong attempts before a code is burned |
| `VERIFICATION_RESEND_COOLDOWN` | `60s` | Minimum interval between codes |
| `CORS_ALLOWED_ORIGINS` | localhost dev origins | Comma-separated explicit allow-list |

## Out of scope

- Resend delivery webhooks, bounces and complaint handling.
- Distributed rate limits and session revocation lists: in-memory and
  per-instance today; revisit with FR-19 or multi-node deployment.
- Frontend forms for entering codes (handled by the frontend team).

## Test coverage

| Layer | Tests |
| --- | --- |
| End-to-end | `AuthEndpointsIntegrationTest` — verification gating, hashed codes, cookie flags, JWT claims, generic `401`, duplicate `409`, profile and `pendingEmail`, email change, password change, password reset, rotation, reuse detection, expiry, logout idempotence, disabled account, authenticated link ownership |
| Resend | `VerificationResendIntegrationTest`, `ResendEmailSenderTest` — cooldown, code replacement, published-template payload |
| Abuse | `AuthRateLimitIntegrationTest` — per-address registration, per-address and per-account login, independent buckets, `429` contract |
| Unit | `VerificationCodeServiceImplTest` — hashing, expiry, attempt limit, cooldown |
| Migration | `FlywayMigrationTest` — V1+V11 on H2 PostgreSQL mode, uniqueness and foreign-key actions |
| Config | `AppPropertiesTest`, `RateLimitPolicyResolverTest` — auth/mail defaults and fixed per-address policies |
| Boundary | `ArchitectureBoundaryTest` — package-by-feature import rules |
| Regression | Full FR-03/FR-04 suites continue to pass with Spring Security enabled |
