# FR-11 — QR codes

| Item | Value |
| --- | --- |
| Status | Implemented |
| Scope | `GET /api/v1/links/{linkId}/qr` |
| Source | Statement of Work v1.0, FR-11 and proposed endpoint inventory §7.2 |
| Related code | `ZxingQrCodeService`, `LinkApiController` |

## Requirement

> The system shall generate a QR code representing a short URL and allow the user to download or otherwise save it.

## Endpoint

`GET /api/v1/links/{linkId}/qr` — bearer token required. The link is loaded
through `LinkService.getOwnedLink(caller.userId(), linkId)`, so a foreign,
deleted or unknown link returns the same `404 Link not found` as details and
updates (FR-07). Anonymous callers get `401`.

Success returns `200 OK`, `Content-Type: image/png`,
`Cache-Control: no-store` and
`Content-Disposition: inline; filename="<shortCode>.png"`.

## Image

- 256×256 PNG generated on demand with ZXing (`core` + `javase`).
- Error correction level `M` so logos/overlays can be applied by clients.
- The encoded value is the absolute short URL from `ShortUrlBuilder`, built
  from configured `app.base-url`. The request `Host` header is never used.
- Images are not persisted; every request re-renders the same bytes for the
  same short URL.
- Generation failure maps to the shared `500` problem detail with an
  `incidentId`; no image body is returned.

QR availability is an entitlement in the SoW feature matrix, but the current
implementation does not gate it by plan: both free and paid owners may render
QR codes for their own links. Paid-only QR restrictions are a product decision
pending plan rules.

## Decisions

- **On-demand rendering.** No storage, no cache invalidation, no migration.
- **Ownership before rendering.** No QR is produced for a link the caller
  cannot manage.
- **Configured base URL.** A hostile `Host` header cannot poison the encoded
  short URL.
- **No plan gate yet.** The feature matrix lists QR for guests after creation
  too; a future endpoint could be public by short code, but this one follows
  the proposed `/links/{linkId}` ownership contract.

## Out of scope

- A public QR endpoint by short code for anonymous visitors.
- Custom colors, logos, sizes, SVG/PDF output and download analytics.
- Caching headers stronger than `no-store` (images are tiny and deterministic).

## Test coverage

| Layer | Tests |
| --- | --- |
| Unit | `ZxingQrCodeServiceTest` — PNG magic, 256×256, decodes back to the exact short URL, blank input |
| Controller slice | `LinkApiControllerTest` — content type, cache control, disposition, ownership delegation |
| Full stack | `QrCodeIntegrationTest` — real PNG, auth/ownership, hostile Host header |
| Regression | FR-03…FR-20 suites |
