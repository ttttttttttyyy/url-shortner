# FR-02 — Destination URL validation

| Item | Value |
| --- | --- |
| Status | Implemented |
| Scope | Validation and normalization of `CreateLinkRequest.url` |
| Source | Statement of Work v1.0, FR-02 |
| Related code | `UrlValidator`, `UrlValidatorTest`, `CreateLinkRequest` |

## Requirement

> The system shall accept only supported web destination schemes (HTTP/HTTPS), validate the destination and reject unsafe or self-referential URLs.

## Rules enforced

| Rule | Result |
| --- | --- |
| Non-blank URL, at most 2048 characters after ASCII encoding | `422 Invalid destination URL` |
| Scheme is `http` or `https` (case-insensitive) | `422`; `javascript:`, `ftp:`, `file:` rejected |
| Host present and a valid DNS label sequence | `422` |
| No `user:password@host` credentials | `422` |
| Port, if present, is 1–65535; implicit ports normalized for origin comparison | `422` for invalid ports |
| Destination origin must differ from `app.base-url` origin | `422` — no self-shortening loops |
| Path normalized with `URI.normalize()` | Dot segments collapse; stored URL is clean |

Bean validation first checks presence and `@Size(max = 2048)` on the raw value
(`400`). The validator repeats the byte/character bound after percent-encoding
and returns `422` for semantic failures, so a well-formed but unacceptable URL
is distinguishable from a malformed request (FR-20).

### Self-shortening details

The origin comparison lowercases the host, strips trailing dots (`sho.rt.` is
the same DNS host as `sho.rt`) and resolves implicit ports to scheme defaults
(`https://x` equals `https://x:443`). `http://localhost:3000` differs from the
dev short origin `http://localhost:10004`.

### Accepted path-normalization policy

`URI.normalize()` collapses dot segments and Java additionally collapses empty
segments (`/a//b` becomes `/a/b`). This is documented, not accidental: it keeps
stored destinations clean but can rewrite URLs whose path identity depends on
empty segments (for example pre-signed S3 URLs). If that matters, replace
`uri.normalize().toASCIIString()` with `uri.toASCIIString()` and update the
pinning tests.

## Decisions

- **Allow-list, not deny-list.** Only two schemes are accepted; new schemes
  require an explicit code change.
- **Validation in a dedicated component.** Controllers and services never
  parse URLs themselves, so FR-03's redirect path and creation share the same
  rules.
- **Normalize once at write time.** Stored URLs are safe to redirect later.

## Out of scope

- Content/HTML inspection of the destination.
- Realtime reachability checks or malware scanning (FR-16 moderation).

## Test coverage

| Layer | Tests |
| --- | --- |
| Unit | `UrlValidatorTest` — scheme allow-list, host rules, credentials, self-shortening, trailing-dot bypass, normalization pinning |
| Full stack | `LinkEndpointsIntegrationTest` — invalid URL surfaces as `422` |
| Regression | FR-03…FR-20 suites |
