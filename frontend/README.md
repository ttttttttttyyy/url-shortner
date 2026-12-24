# Shortly frontend

Next.js App Router, strict TypeScript, Tailwind, Radix and Framer Motion.
Use Node 24 for the test command. From `frontend/`, run `npm ci`, copy
`.env.example` to `.env.local`, then run `npm run dev`.

## Connecting the existing Spring service

For local development, use these **runtime settings**:

| Process | Variable | Local value |
| --- | --- | --- |
| Spring | `APP_BASE_URL` | `http://localhost:3000` |
| Spring | `CORS_ALLOWED_ORIGINS` | `http://localhost:3000` |
| Next | `NEXT_PUBLIC_API_BASE_URL` | `http://localhost:10004` |
| Next | `NEXT_PUBLIC_SHORT_DOMAIN` | `http://localhost:3000` |
| Next | `SHORTLY_RESOLVER_ORIGIN` | `http://localhost:10004` |

The two public URL settings on Next are bundled at build time. Restart
development or rebuild after changing them. Keep hosts consistent for cookies.
Match the optional alias and expiry settings in `.env.example` to Spring if
you override the defaults. Spring performs the final validation.

**Public traffic must reach Next.js.** Spring uses `APP_BASE_URL` to generate
short links, QR codes, password verification redirects and PayPal callbacks.
Its default `:10004` serves a static password notice and has no billing pages.
Use the Next origin above for `APP_BASE_URL`, or route the public origin to
Next at your ingress. Route `/api/v1/**` to Spring when sharing an origin.
`SHORTLY_RESOLVER_ORIGIN` must point directly at Spring to avoid a proxy loop.
Reserve the `dashboard` alias on a shared origin: `/dashboard` is a Next page.

`src/app/[shortCode]/route.ts` forwards GET and HEAD to Spring with manual
redirect handling. Spring determines access, records clicks and serves
advertisements. Next passes redirects and ad responses through, routes 401 to
`/verify`, and brands 403/404/410 responses. Spring currently distinguishes
blocked/disabled and deleted/expired using HTML text. If that wording changes,
the fallback is a generic unavailable page with the original HTTP status.
`/report` accepts a code or the configured public short URL.

For production, use HTTPS, credentialed CORS, and same-site API and app hosts.
Prefer same-origin API routing so link access cookies accompany ad continuation.
To retain visitor IP attribution, configure a trusted ingress to **overwrite**
`X-Real-IP`, prevent direct access to Next, set `SHORTLY_TRUST_INGRESS=true`,
and configure Spring's `TRUSTED_PROXIES` for the Next proxy. Otherwise Spring
may see the proxy IP for multiple visitors. Never cache resolver responses.

## Accounts and PayPal

`AuthProvider` keeps the bearer token in memory. The HttpOnly refresh cookie
restores the session. Registration and email changes require verification.
`/account/plan` supplies entitlements; `/account/usage` supplies quota usage.
The dashboard summary's `maxLinks` is the free limit even for paid accounts.

Set PayPal mode, credentials, webhook ID and price **only on Spring**.
Start checkout from the same origin used for the return and cancel pages.
The browser keeps an order/account correlation in `sessionStorage` so an
unrelated callback cannot initiate a capture. Return in the original tab.
The return page checks capture, refreshes the session and verifies the profile
and active plan. There is no browser call to the webhook. If capture encounters
a network failure, check the subscription and PayPal order before starting
another checkout.

## Data and navigation

- `src/services/api.ts` contains all requests. `src/app/globals.css` defines
  the shared colors, typography, glass panels and reduced motion styles.
- `/dashboard` contains My Links, individual analytics and account settings.
  Listing uses server pages. Search scans pages because Spring has no search
  parameter. Active/expired filters separate the server's stored `ACTIVE`
  rows using `effectiveStatus`. Password status comes from link details.
- The overview loads all non-deleted links and requests up to six basic
  analytics responses concurrently. Click totals, UTC trends and rankings
  cover the selected rolling window. Incomplete coverage is labelled.
  Unique visits are shown only for individual links. The range picker uses
  the default 365-day retention ceiling.
- `/admin` requires `ADMIN` and the Spring role check. User records omit
  subscription tier; link records include the owner ID and short code.
  Audit search supports one criterion at a time. Admin changes reload the
  current page because PATCH responses contain unfiltered page zero.

## Checks and production

```sh
npm test
npm run lint
npx tsc --noEmit
npm run build
npm start
```
