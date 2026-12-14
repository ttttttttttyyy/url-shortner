# Shortly — frontend

Next.js interface for the URL shortener platform. Dark-purple, glassmorphic UI
with a working shortener above the fold.

> The `backend/` folder of this repository is a separate Spring Boot service and
> is **not** touched by this project. Everything lives under `frontend/`.

## Stack

| Concern            | Choice                                       |
| ------------------ | -------------------------------------------- |
| Framework          | Next.js 16 (App Router, Turbopack)           |
| Language           | TypeScript (strict)                          |
| Styling            | Tailwind CSS v4 (`@theme` design tokens)      |
| Components         | shadcn/ui primitives + Radix UI              |
| Animation          | Framer Motion (`reducedMotion="user"`)       |
| Icons              | Lucide React                                 |
| QR codes           | `qrcode`                                     |

## Getting started

```bash
cd frontend
npm install
npm run dev      # http://localhost:3000
```

Production:

```bash
npm run build
npm run start
```

Quality gates:

```bash
npm run lint
npm run build    # also runs the TypeScript check
```

## Project structure

```
frontend/
├── src/
│   ├── app/
│   │   ├── layout.tsx          # fonts, metadata, viewport
│   │   ├── page.tsx            # composition + MotionConfig + Auth + LinkStore
│   │   └── globals.css         # Tailwind v4 tokens, glass, keyframes
│   ├── components/
│   │   ├── Navbar.tsx          # transparent → blurred on scroll, mobile menu
│   │   ├── Hero.tsx             # two-column hero + animated background
│   │   ├── UrlShortener.tsx    # glass panel, tabs, validation, success state
│   │   ├── HeroIllustration.tsx# floating 3D artwork + ambient glow
│   │   ├── RecentLinks.tsx     # list, copy / QR / delete, empty+error states
│   │   ├── Features.tsx        # bento grid
│   │   ├── Footer.tsx
│   │   ├── QrCodeDialog.tsx    # shared QR modal
│   │   ├── AuthProvider.tsx     # session state + dialog orchestration
│   │   ├── AuthModal.tsx        # pop-up sign in / sign up
│   │   ├── UpgradeModal.tsx     # "choose your tier" prompt
│   │   ├── LinkStore.tsx       # shared link state (context)
│   │   └── ui/                 # shadcn/ui: button, input, tabs, card, badge,
│   │                           #              dialog, label
│   ├── services/
│   │   └── api.ts              # ALL data access — talks to Spring Boot
│   └── lib/
│       └── utils.ts            # cn() class merger
└── public/
    └── images/
        └── hero-illustration.webp
```

## Data layer

No component calls `fetch`. Every read and write goes through
`src/services/api.ts`, which exposes:

| Function               | Purpose                                     |
| ---------------------- | ------------------------------------------- |
| `shortenUrl`           | Create a short link                         |
| `listRecentLinks`      | Recent links, straight from the backend      |
| `deleteLink`           | Remove a link                               |
| `trackLink`            | Look up one link for the "Track & Manage" tab |
| `registerAccount`      | `POST /auth/register`, returns the session   |
| `loginAccount`         | `POST /auth/login`, returns the session      |
| `refreshSession`       | Exchange the refresh cookie for an access token |
| `logoutAccount`        | `POST /auth/logout` and clear the local token |
| `normalizeUrl`         | Shared URL validation                       |
| `isValidAlias`         | Shared alias validation (mirrors FR-08)     |
| `copyToClipboard`      | Clipboard with a non-secure-origin fallback |
| `buildQrCode`          | QR PNG data URL                             |

### Talking to the backend

There is no mock mode: every value in the UI comes from the Spring Boot
service. The base URL defaults to the local dev server, and can be overridden
in `.env.local` (see `.env.example`):

```bash
# .env.local
NEXT_PUBLIC_API_BASE_URL=http://localhost:10004
NEXT_PUBLIC_SHORT_DOMAIN=http://localhost:10004
```

Those calls target:

```
POST   /api/v1/links                     public (guest, rate limited)
GET    /api/v1/links                     requires a bearer token
PATCH  /api/v1/links/{linkId}            requires a bearer token
DELETE /api/v1/links/{linkId}            requires a bearer token
GET    /api/v1/links/{linkId}/analytics  requires a bearer token
GET    /{shortCode}                      public redirect

POST   /api/v1/auth/register             public
POST   /api/v1/auth/login                public
POST   /api/v1/auth/refresh              public, reads the HttpOnly cookie
POST   /api/v1/auth/logout               public, reads the HttpOnly cookie
GET    /api/v1/auth/me                   requires a bearer token
```

### Fetch, use, change nothing

The frontend does not reshape or re-store what the service returns. The
`ShortenedLink` interface is a type over the backend's own DTO, there is no
client-side link store, no `localStorage` mirror and no seeded rows — the
component renders the response body as it arrived.

Because only creation is public, a signed-out caller sees exactly that:

- `GET /api/v1/links` answers `401`, which is reported as `AUTH_REQUIRED`. With
  nothing to show, the **Recent links** section renders a plain
  "your links live in your account" note instead of an empty table.
- `POST /api/v1/links` still succeeds for guests, so the `201` body — the
  backend's own object — is what fills the list right after you shorten
  something, and the delete button then reads **Sign in to delete this link**.
  Nothing is faked in either direction: reload the page and the list goes back
  to the `401` note, because the browser keeps no copy of anything.

Once you sign in, that same `GET` starts returning rows with no component
changes, because creation was always writing to the database.

Failures surface as a typed `ApiError` — `AUTH_REQUIRED`,
`INVALID_CREDENTIALS`, `EMAIL_TAKEN`, `ALIAS_TAKEN`, `ALIAS_FORBIDDEN` (the
backend's paid-plan `403`), `RATE_LIMITED`, `INVALID_INPUT`, `INVALID_URL`,
`NOT_FOUND`, `SERVER`, `NETWORK`.

## Accounts

Sign in and sign up are pop-ups (`AuthModal`), opened from the navbar or from a
gated control. `AuthProvider` owns the session and both dialogs; it sits outside
`LinkStoreProvider` so the link list can re-read the backend whenever the
session changes.

### How the session is stored

The access token lives only in memory — never in `localStorage` or
`sessionStorage`. The refresh token is the backend's own `HttpOnly` cookie
scoped to `/api/v1/auth`, so a page load recovers the session by calling
`POST /api/v1/auth/refresh` rather than reading storage. `AuthProvider` renews
the token shortly before it expires, and `http()` in `api.ts` rotates the
session and replays a request once if it still comes back `401`.

Concurrent refreshes are deduplicated to a single request, because React
StrictMode double-invokes the mount effect in development and two rotations in
a row would trip the backend's refresh-token reuse detection.

### What is gated, and on what

| Control             | Signed out                          | Signed in on `FREE`                        |
| ------------------- | ----------------------------------- | ------------------------------------------ |
| Custom alias field  | `readOnly`; clicking opens sign-in  | `readOnly`; clicking opens **Choose your tier** |
| Track & Manage tab  | sign-in wall instead of the form    | the real lookup form                       |
| Delete              | disabled, "Sign in to delete this link" | enabled                                |
| Recent links        | the `401` note                      | the account's rows                         |

The alias gate exists because the backend hard-requires the `PAID` tier:
`ShortCodeGenerator.validateCustomAlias` throws `403 Custom aliases require the
paid plan` unless `tier == PAID`, and `FreePlanTierResolver` reports `FREE` for
every account. The field is therefore never submitted while it would fail, so no
doomed request is sent — but the backend's real `403` is still what the UI shows
if one ever comes back (`ALIAS_FORBIDDEN`).

### The tier prompt does not fake an upgrade

The backend exposes no checkout endpoint, so choosing a tier says plainly that
billing is not connected yet. Nothing pretends the account changed plan.

## Design tokens

Defined in `src/app/globals.css` under `@theme`, so every token is available as a
utility (`bg-ink`, `text-muted`, `border-hairline`, …).

| Token          | Value                                  |
| -------------- | -------------------------------------- |
| `--color-ink`  | `#0C0B1E` (main background)            |
| `--color-surface` | `#17112D` (secondary background)     |
| `--color-brand` | `#9147FF` (primary purple)            |
| `--color-brand-soft` | `#C084FC` (accent purple)         |
| `--color-glow` | `#D946EF` (glow)                        |
| `--color-paper` | `#FFFFFF` (primary text)              |
| `--color-muted` | `#B8B4C7` (secondary text)            |
| `--color-hairline` | `rgba(255,255,255,0.12)` (borders) |

## Accessibility & responsiveness

- `<MotionConfig reducedMotion="user">` plus a `prefers-reduced-motion` CSS
  block disable every animation when the OS asks for it.
- Landmarks (`header`, `main`, `nav`, `section`, `footer`), `aria-labelled`
  sections, `role="tab"`/`role="tabpanel"` from Radix, `role="alert"` on
  validation, `aria-live` on async results, and a visible focus ring.
- Hero ordering: copy + form first, illustration second, so mobile prioritises
  the shortener. Desktop splits into two columns at `lg`.
