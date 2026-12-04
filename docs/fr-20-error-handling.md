# FR-20 — Error handling

| Item | Value |
| --- | --- |
| Status | Implemented |
| Scope | Global RFC 9457 problem-detail contract for all API failures |
| Source | Statement of Work v1.0, FR-20 |
| Related code | `ApiExceptionHandler`, `ProblemDetailAuthenticationEntryPoint`, `ProblemDetailAccessDeniedHandler`, `OpenApiConfig` |

## Requirement

> The application and API shall return consistent, documented errors for validation, authentication, authorization, missing resources, conflicts and server failures.

## Contract

Every API failure returns `Content-Type: application/problem+json`,
`Cache-Control: no-store`, and these fields:

```json
{
  "type": "about:blank",
  "title": "Invalid request",
  "status": 400,
  "detail": "email must not be blank",
  "instance": "/api/v1/auth/register"
}
```

- `type` is always `about:blank`; `title` and `status` are the stable
  machine-readable keys.
- `instance` is the request URI (path only, no query string or host).
- `detail` is safe for the client: user-facing validation messages, generic
  status text, or a generic 500 message. Internal exception messages and stack
  traces are never returned.
- Endpoint-specific headers and properties are layered on top: `WWW-Authenticate`
  for 401, `Retry-After` + `policy` for 429, `limit` for plan quotas,
  `Allow` for 405, `Set-Cookie` for invalid refresh, `incidentId` for 500.

`ApiExceptionHandler` funnels every handler through one `problem(...)` /
`response(...)` pair, so adding a new exception cannot silently drop `instance`
or `no-store`.

## Status catalog

| Status | Title | Trigger |
| --- | --- | --- |
| `400` | `Invalid request` / `Invalid request parameter` / `Invalid link password` / `Link not protected` | Bean validation, malformed JSON, illegal argument, wrong-typed parameter, missing parameter/header |
| `401` | `Authentication required` / `Invalid credentials` / `Incorrect password` | Missing/invalid bearer token, bad login, wrong link password |
| `403` | `Access denied` / entitlement titles / `Status change not allowed` / `Plan limit reached` | Non-admin on admin route, paid feature on free tier, blocked-link status change, quota exhausted |
| `404` | `Link not found` / `Resource not found` | Unknown/foreign/deleted link, admin target missing, unmapped path |
| `405` | `Method not allowed` | Unsupported HTTP method; `Allow` header lists supported methods |
| `409` | `Short code already taken` / `Email already registered` / `Concurrent modification` | Unique alias/email conflict, stale optimistic-lock update |
| `415` | `Unsupported media type` | Request `Content-Type` other than JSON where a body is expected |
| `422` | `Invalid destination URL` / `Invalid expiration` / `Invalid alias` / `Invalid link update` / `Invalid report` / `Link not verifiable` | Well-formed JSON that fails semantic validation |
| `429` | `Too many requests` | Any `RateLimited` scope; includes `Retry-After` and `policy` |
| `500` | `Internal server error` | Unexpected exception; generic detail + `incidentId` |
| `502` | `Payment provider unavailable` | PayPal API/verification failure |
| `503` | `Could not allocate a short code` | Short-code space exhausted |

### Why 400 vs 422

Bean validation and parser errors are `400`: the request is malformed at the
HTTP/JSON level. Semantic rules (scheme of a destination URL, expiry window,
reserved alias, mutually exclusive fields) are `422`: the JSON is well-formed
but the requested resource state is unacceptable. This split is intentional
and pinned by tests.

### 404 and non-enumeration

Foreign, deleted and unknown links all return the same `404 Link not found`,
so callers cannot probe link existence. Login failures return the same `401`
body for unknown email, wrong password and disabled account.

## Server failures

The catch-all handler logs the exception with a generated `incidentId` and
returns only a generic message plus that id. Support can correlate a reported
id with the server log; clients never see internal class names, SQL or stack
traces. It deliberately rethrows `AccessDeniedException` and
`AuthenticationException` so a future method-security rule cannot turn an
authorization failure into a `500`. Filter-chain failures (`401`/`403`) are
serialized by dedicated handlers and follow the same field set.

Raw `IllegalArgumentException` is **not** mapped to `400`: that would mask
programming errors as client faults. Admin state-rule failures use the
dedicated `InvalidAdminActionException`; an unexpected `IllegalArgumentException`
now surfaces as a `500` with an incident id. `instance` is built defensively so
a malformed request URI cannot itself break the error response.

## OpenAPI

`OpenApiConfig` registers a reusable `ProblemDetail` schema component **and**
a global `OperationCustomizer` that adds a `default` response to every
operation referencing that schema via
`#/components/schemas/ProblemDetail`. Explicit `@ApiResponse` status codes on
operations remain untouched, so the spec now documents both the codes and the
error body for each endpoint. `title` values in the table above are the stable
response keys clients should branch on.

## Decisions

- **`about:blank` everywhere.** Avoid coupling error types to a configured
  host; the documented `title` provides the stable key.
- **One response helper.** A new handler must opt into the common shape; this
  prevents the handler-by-handler drift seen in earlier features.
- **Framework errors mapped too.** 404/405/415/missing-parameter failures go
  through the same advice instead of Spring's default error page.
- **Safe 500s.** Correlation via `incidentId`, not via exception details.

## Out of scope

- Per-error stable URIs and a hosted error vocabulary.
- Localized error messages.
- A machine-readable error-code enum in addition to `title`.

## Test coverage

| Layer | Tests |
| --- | --- |
| Full stack | `ErrorContractIntegrationTest` — 400/401/403/404/409/415/500, required fields, no-store, no internal leakage |
| Full stack | `RateLimitErrorContractTest` — 429 with `policy`, `Retry-After`, shared shape |
| Controller slice | `LinkApiControllerTest` — 405 problem detail with `Allow` and `instance` |
| Unit | `ErrorHandlingUnitTest` — OpenAPI default error reference, security rethrow, safe `instance` fallback |
| Regression | Full FR-03…FR-19 suites unchanged |
