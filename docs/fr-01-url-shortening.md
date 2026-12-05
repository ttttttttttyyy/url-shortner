# FR-01 — URL shortening

| Item | Value |
| --- | --- |
| Status | Implemented |
| Scope | `POST /api/v1/links` creation path |
| Source | Statement of Work v1.0, FR-01 |
| Related code | `LinkApiController`, `LinkServiceImp`, `ShortCodeGenerator`, `CreateLinkResponse` |

## Requirement

> The system shall accept a valid destination URL and generate a unique short code and shareable short URL.

## Flow

1. `POST /api/v1/links` with `{"url": "https://example.com/page"}` (plus
   optional `alias`, `password`, `expiresAt`). The body is validated before the
   service is called.
2. `UrlValidator` normalizes the destination (FR-02); semantic validation of
   expiry, paid alias and password happens in `LinkServiceImp`.
3. `ShortCodeGenerator` draws a code from a `SecureRandom` over the configured
   62-character base62 alphabet, using rejection sampling to avoid modulo bias.
4. The row is inserted with `owner_id` from `CallerResolver` (null for guests),
   `status = ACTIVE`, and the caller's ad eligibility (FR-14). The database
   unique index on `short_code` is the authority; a lost insert race is retried
   with a fresh code.
5. `201 Created` includes `Location` and a body with `id`, `shortCode`,
   `shortUrl` (built from `app.base-url`, never the request `Host` header),
   `destinationUrl`, `customAlias`, `expiresAt` and `createdAt`.

## Code lengths

| Tier | Minimum generated length |
| --- | --- |
| Guest | 6 |
| Free | 5 |
| Paid | 4 |

The absolute maximum is 32 characters. When every attempt at the tier's
minimum length collides, the generator grows the length by one; after exhausting
the configured attempts per length it fails with `503`.

## Controls applied

- Guest creation is rate limited per address (burst + 24-hour cap).
- Authenticated creation uses per-user rate buckets (free/paid, FR-19) and the
  plan's link quota (`max-links`, FR-19).
- Custom aliases require the paid plan (FR-08); password protection requires
  the paid plan (FR-13); guests cannot request either.
- `expiresAt` is bounded by tier (FR-12).

## Decisions

- **Database unique index wins.** An in-memory pre-check alone would admit
  concurrent duplicates; `generateAndPersist` retries only on the
  `ux_link_short_code` conflict.
- **No host-header reflection.** `shortUrl` comes from configured
  `app.base-url`, which must be an absolute URL with a host.
- **Codes are case-sensitive.** `My-Link` and `my-link` are distinct codes.

## Out of scope

- Editing/deleting links (FR-07), QR rendering (FR-11), analytics (FR-09/10).

## Test coverage

| Layer | Tests |
| --- | --- |
| Unit | `ShortCodeGeneratorTest` — alphabet, lengths, collision retry, reserved words |
| Full stack | `LinkEndpointsIntegrationTest` — persisted row, `Location`, short URL, uniqueness conflict |
| Regression | FR-03…FR-20 suites |
