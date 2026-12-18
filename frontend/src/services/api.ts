/**
 * ---------------------------------------------------------------------------
 * API service layer
 * ---------------------------------------------------------------------------
 * Every component in `src/components` talks to the application exclusively
 * through this module. Nothing else in the UI is allowed to call `fetch`,
 * build URLs or invent data.
 *
 * The backend is a Spring Boot service:
 *
 *     POST   /api/v1/links                       create a short link   (public)
 *     GET    /api/v1/links                       list + summary (dashboard)
 *     PATCH  /api/v1/links/{linkId}              update a link
 *     DELETE /api/v1/links/{linkId}              soft-delete a link
 *     GET    /api/v1/links/{id}/analytics        daily click series
 *     GET    /api/v1/links/{id}/analytics/advanced  breakdowns (paid only)
 *     GET    /{shortCode}                        public redirect
 *
 *     POST   /api/v1/auth/register               create an account (no session)
 *     POST   /api/v1/auth/verify-email            exchange email + code for a session
 *     POST   /api/v1/auth/verify-email/resend     send a fresh verification code
 *     POST   /api/v1/auth/login                   email + password sign in
 *     POST   /api/v1/auth/refresh                 rotate the refresh cookie
 *     POST   /api/v1/auth/logout                  revoke the refresh session
 *     GET    /api/v1/auth/me                      the signed-in profile
 *     PATCH  /api/v1/auth/me                      display name / pending email
 *     POST   /api/v1/auth/verify-email/confirm-change  confirm a pending email
 *     POST   /api/v1/auth/change-password         password change
 *     POST   /api/v1/auth/password-reset/request  send a reset code
 *     POST   /api/v1/auth/password-reset/resend   send another reset code
 *     POST   /api/v1/auth/password-reset/confirm  set a new password from a code
 *
 * Registration deliberately stops before a session: the account must first be
 * verified with the six-digit code the backend sends. Login stays email +
 * password; the backend does not accept a code there.
 *
 * The contract with the UI is deliberately thin: **fetch the backend, use its
 * response, change nothing.** No client-side store, no seeded rows, no field
 * renaming, no invented timestamps. The `ShortenedLink` interface is a type
 * over the backend's own DTOs, so what the components render is literally what
 * the service returned.
 *
 * Auth and link creation are public; account changes need a bearer token.
 * A `401` is reported honestly as `AUTH_REQUIRED` rather than papered over.
 *
 * Configure the backend with `NEXT_PUBLIC_API_BASE_URL` (see `.env.example`);
 * it defaults to the local dev server on port 10004.
 */

/* -------------------------------------------------------------------------- */
/* Types                                                                       */
/* -------------------------------------------------------------------------- */

/**
 * The backend's link DTO, as returned — untouched.
 *
 * `effectiveStatus` comes from `GET /api/v1/links` rows; the create response
 * does not carry it, so it is optional rather than defaulted.
 */
export interface ShortenedLink {
  id: number;
  shortCode: string;
  shortUrl: string;
  destinationUrl: string;
  createdAt: string;
  expiresAt?: string | null;
  effectiveStatus?: string;
  /** Stored row status: `ACTIVE` | `DISABLED` | `BLOCKED`. */
  status?: string;
  /** `true` when the owner chose the short code — a paid feature. */
  customAlias?: boolean;
  updatedAt?: string;
}

export interface ShortenRequest {
  url: string;
  /** Optional vanity slug, lowercase `a-z 0-9 -`. */
  alias?: string;
}

/**
 * `summary` of `GET /api/v1/links`: account-wide counts over every
 * non-deleted link. The backend deliberately ships no click totals here —
 * clicks come from the per-link analytics endpoint instead.
 */
export interface UsageSummary {
  totalLinks: number;
  activeLinks: number;
  disabledLinks: number;
  blockedLinks: number;
  expiredLinks: number;
  customAliases: number;
  createdLast30Days: number;
  maxLinks: number;
}

/** `GET /api/v1/links`, verbatim. */
export interface LinkDashboard {
  items: ShortenedLink[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
  summary: UsageSummary;
}

/** One UTC day of `GET /api/v1/links/{linkId}/analytics`. */
export interface DailyClicks {
  day: string;
  clicks: number;
  uniqueClicks: number;
}

/** `GET /api/v1/links/{linkId}/analytics`, verbatim. */
export interface LinkAnalytics {
  linkId: number;
  totalClicks: number;
  uniqueClicks: number;
  rangeDays: number;
  /** Length of the unique-visitor window, in seconds. */
  uniqueWindowSeconds: number;
  series: DailyClicks[];
}

export interface BreakdownEntry {
  value: string;
  clicks: number;
}

/** `GET /api/v1/links/{linkId}/analytics/advanced` — paid plans only. */
export interface AdvancedAnalytics {
  linkId: number;
  rangeDays: number;
  countries: BreakdownEntry[];
  devices: BreakdownEntry[];
  operatingSystems: BreakdownEntry[];
  browsers: BreakdownEntry[];
  referrers: BreakdownEntry[];
}

/** Result of a lookup performed from the "Track & Manage" tab. */
export interface LinkStats {
  link: ShortenedLink;
  /** Clicks inside the reporting window, or `null` when unavailable. */
  clicks: number | null;
  /** Estimated distinct visits in the same window, or `null`. */
  uniqueClicks: number | null;
  /** Length of the reporting window in days; `0` when unavailable. */
  rangeDays: number;
}

/**
 * `UserProfile` as returned by `/api/v1/auth/me` and nested in every auth
 * response. `role` and `planTier` are backend enums serialized as strings.
 */
export interface UserProfile {
  id: number;
  email: string;
  /** New email waiting for a code confirmation; `null` when there is none. */
  pendingEmail: string | null;
  displayName: string | null;
  role: string;
  /** `GUEST` | `FREE` | `PAID`. Custom aliases need `PAID`. */
  planTier: string;
  emailVerified: boolean;
  createdAt: string;
}

/** Body of register / login / refresh. */
export interface AuthSession {
  accessToken: string;
  tokenType: string;
  /** Access-token lifetime in seconds. */
  expiresIn: number;
  user: UserProfile;
}

export type ApiErrorCode =
  | "INVALID_URL"
  | "INVALID_INPUT"
  | "ALIAS_TAKEN"
  | "ALIAS_INVALID"
  | "ALIAS_FORBIDDEN"
  | "NOT_FOUND"
  | "AUTH_REQUIRED"
  | "INVALID_CREDENTIALS"
  | "INVALID_CODE"
  | "INCORRECT_PASSWORD"
  | "EMAIL_TAKEN"
  | "PLAN_REQUIRED"
  | "RATE_LIMITED"
  | "SERVER"
  | "NETWORK";

export class ApiError extends Error {
  constructor(
    message: string,
    readonly status: number,
    readonly code: ApiErrorCode = "NETWORK",
  ) {
    super(message);
    this.name = "ApiError";
  }
}

/* -------------------------------------------------------------------------- */
/* Configuration                                                               */
/* -------------------------------------------------------------------------- */

/** Local dev backend; override with `NEXT_PUBLIC_API_BASE_URL`. */
const DEFAULT_BASE_URL = "http://localhost:10004";

const BASE_URL = (
  process.env.NEXT_PUBLIC_API_BASE_URL ?? DEFAULT_BASE_URL
).replace(/\/+$/, "");

/** Host shown in the custom-alias prefix, e.g. `localhost:10004`. */
export const SHORT_DOMAIN = stripProtocol(
  process.env.NEXT_PUBLIC_SHORT_DOMAIN || BASE_URL,
);

/* -------------------------------------------------------------------------- */
/* Public API                                                                  */
/* -------------------------------------------------------------------------- */

/**
 * Create a short link. Returns the backend's `201` body unchanged.
 *
 * @throws {ApiError} INVALID_URL | ALIAS_INVALID | ALIAS_TAKEN |
 *                    ALIAS_FORBIDDEN | RATE_LIMITED | NETWORK
 */
export async function shortenUrl(req: ShortenRequest): Promise<ShortenedLink> {
  const normalized = normalizeUrl(req.url);
  if (!normalized) {
    throw new ApiError(
      "That doesn't look like a valid URL. Include http:// or https://.",
      400,
      "INVALID_URL",
    );
  }

  const alias = req.alias?.trim();
  if (alias !== undefined && alias !== "") {
    if (!isValidAlias(alias)) {
      throw new ApiError(
        "Aliases may only contain lowercase letters, numbers and hyphens (3–32 characters).",
        422,
        "ALIAS_INVALID",
      );
    }
  }

  const response = await http("POST", "/api/v1/links", {
    url: normalized,
    alias: alias || null,
  });

  if (response.status === 409) {
    throw await problem(response, "That alias is already taken.", "ALIAS_TAKEN");
  }
  if (response.status === 403) {
    throw await problem(
      response,
      "Custom aliases require the paid plan.",
      "ALIAS_FORBIDDEN",
    );
  }
  if (response.status === 429) {
    throw await problem(
      response,
      "You are shortening links too quickly. Wait a moment and try again.",
      "RATE_LIMITED",
    );
  }
  if (response.status === 422) {
    throw await problem(response, "The link could not be created.", "INVALID_URL");
  }
  if (!response.ok) {
    throw await problem(response, "The link could not be created.", "SERVER");
  }

  return (await readJson(response)) as ShortenedLink;
}

/**
 * The caller's links, newest first, exactly as the backend lists them.
 *
 * @throws {ApiError} AUTH_REQUIRED | SERVER | NETWORK
 */
export async function listRecentLinks(limit = 6): Promise<ShortenedLink[]> {
  const response = await http("GET", `/api/v1/links?page=0&size=${limit}`);
  if (response.status === 401) {
    throw await problem(
      response,
      "Sign in to see your links.",
      "AUTH_REQUIRED",
    );
  }
  if (!response.ok) {
    throw await problem(response, "Could not load your links.");
  }

  const payload = (await readJson(response)) as { items?: ShortenedLink[] };
  return (payload.items ?? []).slice(0, limit);
}

/**
 * Remove a link. Requires an account, because the backend only lets an owner
 * delete their own rows.
 *
 * @throws {ApiError} AUTH_REQUIRED | SERVER | NETWORK
 */
export async function deleteLink(id: number): Promise<void> {
  const response = await http("DELETE", `/api/v1/links/${id}`);
  if (response.status === 404) return;
  if (!response.ok) {
    throw await problem(
      response,
      response.status === 401
        ? "Sign in to delete your links."
        : "Could not delete that link.",
      response.status === 401 ? "AUTH_REQUIRED" : "SERVER",
    );
  }
}

/**
 * Look up a link by its short code and return its headline numbers.
 * Powers the "Track & Manage" tab.
 */
export async function trackLink(query: string): Promise<LinkStats> {
  const code = query.trim().replace(/^.*\//, "").toLowerCase();
  if (!code) {
    throw new ApiError("Enter a short link or code to look up.", 400, "NOT_FOUND");
  }

  const response = await http("GET", "/api/v1/links?page=0&size=100");
  if (response.status === 401) {
    throw new ApiError(
      "Looking a link up needs an account — the backend only lists a signed-in user's links.",
      401,
      "AUTH_REQUIRED",
    );
  }
  if (!response.ok) {
    throw await problem(response, "Could not load your links.");
  }

  const payload = (await readJson(response)) as { items?: ShortenedLink[] };
  const match = (payload.items ?? []).find(
    (item) => item.shortCode.toLowerCase() === code,
  );
  if (!match) {
    throw new ApiError(`No link found for "${code}".`, 404, "NOT_FOUND");
  }

  return withAnalytics(match);
}

/* -------------------------------------------------------------------------- */
/* Helpers exposed to the UI                                                   */
/* -------------------------------------------------------------------------- */

/** Normalises pasted input. Returns `null` when it cannot be a URL. */
export function normalizeUrl(raw: string): string | null {
  const value = raw.trim();
  if (!value || /\s/.test(value)) return null;

  const withProtocol = /^[a-z][a-z0-9+.-]*:\/\//i.test(value)
    ? value
    : `https://${value}`;

  let parsed: URL;
  try {
    parsed = new URL(withProtocol);
  } catch {
    return null;
  }

  if (parsed.protocol !== "http:" && parsed.protocol !== "https:") return null;
  if (!parsed.hostname.includes(".")) return null;
  if (parsed.hostname.endsWith(".")) return null;

  return parsed.toString();
}

/** Client-side mirror of the backend alias rule (FR-08). */
export function isValidAlias(alias: string): boolean {
  return /^[a-z0-9](?:[a-z0-9-]{1,30}[a-z0-9])?$/.test(alias);
}

/** Removes `http(s)://` so a short link reads compactly. */
export function stripProtocol(url: string): string {
  return url.replace(/^https?:\/\//, "");
}

/** Short link without protocol, for compact display. */
export function prettyShortUrl(link: ShortenedLink): string {
  return stripProtocol(link.shortUrl);
}

/** Clipboard write that works on non-secure origins too. */
export async function copyToClipboard(text: string): Promise<boolean> {
  try {
    if (navigator.clipboard && window.isSecureContext) {
      await navigator.clipboard.writeText(text);
      return true;
    }
  } catch {
    /* fall through to the legacy path */
  }

  try {
    const area = document.createElement("textarea");
    area.value = text;
    area.setAttribute("readonly", "");
    area.style.position = "fixed";
    area.style.opacity = "0";
    document.body.appendChild(area);
    area.select();
    const ok = document.execCommand("copy");
    document.body.removeChild(area);
    return ok;
  } catch {
    return false;
  }
}

/** Renders a PNG data URL for the QR code of `text`. */
export async function buildQrCode(text: string): Promise<string> {
  const { toDataURL } = await import("qrcode");
  return toDataURL(text, {
    margin: 1,
    width: 320,
    color: { dark: "#0C0B1E", light: "#FFFFFF" },
    errorCorrectionLevel: "M",
  });
}

/** Human friendly relative timestamp, e.g. "2 hours ago". */
export function relativeTime(iso: string): string {
  const then = new Date(iso).getTime();
  if (Number.isNaN(then)) return "just now";

  const diff = Date.now() - then;
  const minutes = Math.round(diff / 60000);

  if (minutes < 1) return "just now";
  if (minutes < 60) return `${minutes} min ago`;

  const hours = Math.round(minutes / 60);
  if (hours < 24) return `${hours} hour${hours === 1 ? "" : "s"} ago`;

  const days = Math.round(hours / 24);
  if (days < 30) return `${days} day${days === 1 ? "" : "s"} ago`;

  return new Date(iso).toLocaleDateString(undefined, {
    month: "short",
    day: "numeric",
    year: "numeric",
  });
}

/** Absolute date for `<time dateTime>`. */
export function formatDate(iso: string): string {
  const value = new Date(iso);
  if (Number.isNaN(value.getTime())) return "—";
  return value.toLocaleDateString(undefined, {
    month: "short",
    day: "numeric",
    year: "numeric",
  });
}

/* -------------------------------------------------------------------------- */
/* Session                                                                     */
/* -------------------------------------------------------------------------- */

/**
 * The access token lives only in memory — never in `localStorage`. The refresh
 * token is an `HttpOnly` cookie the browser holds, so a page reload recovers
 * the session by calling `refreshSession()` instead of reading storage.
 */
let accessToken: string | null = null;

export function getAccessToken(): string | null {
  return accessToken;
}

export function setAccessToken(token: string | null): void {
  accessToken = token;
}

/* -------------------------------------------------------------------------- */
/* HTTP                                                                        */
/* -------------------------------------------------------------------------- */

async function http(
  method: string,
  path: string,
  body?: unknown,
  retried = false,
): Promise<Response> {
  if (!BASE_URL) {
    throw new ApiError(
      "NEXT_PUBLIC_API_BASE_URL is not configured, so the backend cannot be reached.",
      0,
      "NETWORK",
    );
  }

  const headers: Record<string, string> = {};
  if (body !== undefined) headers["Content-Type"] = "application/json";
  if (accessToken) headers["Authorization"] = `Bearer ${accessToken}`;

  const hasBody = body !== undefined;
  let response: Response;
  try {
    response = await fetch(`${BASE_URL}${path}`, {
      method,
      headers: Object.keys(headers).length > 0 ? headers : undefined,
      body: hasBody ? JSON.stringify(body) : undefined,
      credentials: "include",
      cache: "no-store",
    });
  } catch {
    throw new ApiError(
      "Could not reach the shortening service. Is the backend running?",
      0,
      "NETWORK",
    );
  }

  // Expired access token: rotate the session once and replay the request.
  // The credential routes are excluded because they are the ones that can
  // legitimately answer 401 — replaying them would loop or mask a bad password.
  const CREDENTIAL_ROUTES = [
    "/api/v1/auth/refresh",
    "/api/v1/auth/login",
    "/api/v1/auth/register",
    "/api/v1/auth/logout",
    "/api/v1/auth/verify-email",
    "/api/v1/auth/password-reset",
  ];
  const isCredentialRoute = CREDENTIAL_ROUTES.some((route) =>
    path.startsWith(route),
  );
  if (response.status === 401 && accessToken && !retried && !isCredentialRoute) {
    const rotated = await refreshSession();
    if (rotated) return http(method, path, body, true);
  }

  return response;
}

/** Reads an RFC 9457 problem detail and turns it into an `ApiError`. */
async function problem(
  response: Response,
  fallback: string,
  code?: ApiErrorCode,
): Promise<ApiError> {
  let detail = "";
  try {
    const body = (await response.json()) as {
      detail?: string;
      message?: string;
      title?: string;
    };
    detail = body.detail ?? body.message ?? body.title ?? "";
  } catch {
    /* not JSON — fall through to the fallback copy */
  }

  const status = response.status;
  const mapped: ApiErrorCode =
    code ??
    (status === 401
      ? "AUTH_REQUIRED"
      : status === 404
        ? "NOT_FOUND"
        : status === 429
          ? "RATE_LIMITED"
          : status >= 500
            ? "SERVER"
            : "NETWORK");

  return new ApiError(detail || fallback, status, mapped);
}

async function readJson(response: Response): Promise<unknown> {
  try {
    return await response.json();
  } catch {
    throw new ApiError(
      "The backend returned an unreadable response.",
      0,
      "SERVER",
    );
  }
}

/* -------------------------------------------------------------------------- */
/* Authentication (FR-05)                                                      */
/* -------------------------------------------------------------------------- */

export interface SignUpInput {
  email: string;
  password: string;
  /** Optional display name, max 80 characters. */
  displayName?: string;
}

export interface PasswordResetInput {
  email: string;
  code: string;
  newPassword: string;
}

/**
 * Creates an account and sends a verification code. No session is returned:
 * call `verifyEmail(email, code)` next to sign in.
 */
export async function registerAccount(
  input: SignUpInput,
): Promise<UserProfile> {
  const email = input.email.trim();
  const password = input.password;
  const displayName = input.displayName?.trim();

  if (!isEmail(email)) {
    throw new ApiError("Enter a valid email address.", 400, "INVALID_INPUT");
  }
  if (password.length < 8 || password.length > 72) {
    throw new ApiError(
      "Passwords must be between 8 and 72 characters.",
      400,
      "INVALID_INPUT",
    );
  }
  if (displayName && displayName.length > 80) {
    throw new ApiError(
      "Your name must be 80 characters or fewer.",
      400,
      "INVALID_INPUT",
    );
  }
  const response = await http("POST", "/api/v1/auth/register", {
    email,
    password,
    displayName: displayName || null,
  });

  if (response.status === 409) {
    throw await problem(
      response,
      "That email is already registered.",
      "EMAIL_TAKEN",
    );
  }
  if (response.status === 429) {
    throw await problem(
      response,
      "Too many sign-up attempts. Try again in a minute.",
      "RATE_LIMITED",
    );
  }
  if (!response.ok) {
    throw await problem(response, "Could not create the account.", "SERVER");
  }

  return (await readJson(response)) as UserProfile;
}

/** Exchanges the email + six-digit code for a real session. */
export async function verifyEmail(
  email: string,
  code: string,
): Promise<AuthSession> {
  const normalized = email.trim();
  const value = code.trim();

  if (!isEmail(normalized)) {
    throw new ApiError("Enter a valid email address.", 400, "INVALID_INPUT");
  }
  if (!isCode(value)) {
    throw new ApiError(
      "Enter the 6-digit verification code we sent you.",
      400,
      "INVALID_INPUT",
    );
  }

  const response = await http("POST", "/api/v1/auth/verify-email", {
    email: normalized,
    code: value,
  });

  if (response.status === 400) {
    throw await problem(
      response,
      "That code is invalid or has expired. Request a new one.",
      "INVALID_CODE",
    );
  }
  if (response.status === 429) {
    throw await problem(
      response,
      "Too many code attempts. Try again in a minute.",
      "RATE_LIMITED",
    );
  }
  if (!response.ok) {
    throw await problem(response, "Could not verify your email.", "SERVER");
  }

  return readSession(response);
}

/** Sends a fresh sign-up verification code. */
export async function resendVerificationCode(email: string): Promise<void> {
  const normalized = email.trim();
  if (!isEmail(normalized)) {
    throw new ApiError("Enter a valid email address.", 400, "INVALID_INPUT");
  }

  const response = await http("POST", "/api/v1/auth/verify-email/resend", {
    email: normalized,
  });

  if (response.status === 429) {
    throw await problem(
      response,
      "Please wait before requesting another code.",
      "RATE_LIMITED",
    );
  }
  if (!response.ok) {
    throw await problem(response, "Could not resend the code.", "SERVER");
  }
}

/** Signs in with email and password. */
export async function loginAccount(
  email: string,
  password: string,
): Promise<AuthSession> {
  const trimmed = email.trim();
  if (!isEmail(trimmed)) {
    throw new ApiError("Enter a valid email address.", 400, "INVALID_INPUT");
  }
  if (!password) {
    throw new ApiError("Enter your password.", 400, "INVALID_INPUT");
  }

  const response = await http("POST", "/api/v1/auth/login", {
    email: trimmed,
    password,
  });

  if (response.status === 401) {
    throw await problem(
      response,
      "That email and password don't match.",
      "INVALID_CREDENTIALS",
    );
  }
  if (response.status === 429) {
    throw await problem(
      response,
      "Too many sign-in attempts. Try again in a minute.",
      "RATE_LIMITED",
    );
  }
  if (!response.ok) {
    throw await problem(response, "Could not sign in.", "SERVER");
  }

  return readSession(response);
}

/** Starts the password-reset flow. The backend always answers generically. */
export async function requestPasswordReset(email: string): Promise<void> {
  const normalized = email.trim();
  if (!isEmail(normalized)) {
    throw new ApiError("Enter a valid email address.", 400, "INVALID_INPUT");
  }

  const response = await http("POST", "/api/v1/auth/password-reset/request", {
    email: normalized,
  });

  if (response.status === 429) {
    throw await problem(
      response,
      "Too many requests. Please wait before trying again.",
      "RATE_LIMITED",
    );
  }
  if (!response.ok) {
    throw await problem(response, "Could not start a password reset.", "SERVER");
  }
}

/** Sends another password-reset code without revealing whether email exists. */
export async function resendPasswordReset(email: string): Promise<void> {
  const normalized = email.trim();
  if (!isEmail(normalized)) {
    throw new ApiError("Enter a valid email address.", 400, "INVALID_INPUT");
  }

  const response = await http("POST", "/api/v1/auth/password-reset/resend", {
    email: normalized,
  });

  if (response.status === 429) {
    throw await problem(
      response,
      "Please wait before requesting another code.",
      "RATE_LIMITED",
    );
  }
  if (!response.ok) {
    throw await problem(response, "Could not resend the code.", "SERVER");
  }
}

/** Sets a new password using the emailed code. */
export async function confirmPasswordReset(
  input: PasswordResetInput,
): Promise<void> {
  const email = input.email.trim();
  const code = input.code.trim();
  const newPassword = input.newPassword;

  if (!isEmail(email)) {
    throw new ApiError("Enter a valid email address.", 400, "INVALID_INPUT");
  }
  if (!isCode(code)) {
    throw new ApiError(
      "Enter the 6-digit code we sent you.",
      400,
      "INVALID_INPUT",
    );
  }
  if (newPassword.length < 8 || newPassword.length > 72) {
    throw new ApiError(
      "Passwords must be between 8 and 72 characters.",
      400,
      "INVALID_INPUT",
    );
  }

  const response = await http("POST", "/api/v1/auth/password-reset/confirm", {
    email,
    code,
    newPassword,
  });

  if (response.status === 400) {
    throw await problem(
      response,
      "That code is invalid or has expired. Request a new one.",
      "INVALID_CODE",
    );
  }
  if (response.status === 429) {
    throw await problem(
      response,
      "Too many code attempts. Try again in a minute.",
      "RATE_LIMITED",
    );
  }
  if (!response.ok) {
    throw await problem(response, "Could not reset your password.", "SERVER");
  }
}

/**
 * Exchanges the `HttpOnly` refresh cookie for a fresh access token. This is
 * how a page reload recovers the session, since nothing is kept in storage.
 *
 * Concurrent callers share one request: React StrictMode double-invokes the
 * mount effect in development, and two rotations in a row would trip the
 * backend's refresh-token reuse detection.
 *
 * Returns `null` when there is no usable session — an ordinary state, not an
 * error.
 */
let refreshInFlight: Promise<AuthSession | null> | null = null;

export function refreshSession(): Promise<AuthSession | null> {
  if (refreshInFlight === null) {
    refreshInFlight = performRefresh().finally(() => {
      refreshInFlight = null;
    });
  }
  return refreshInFlight;
}

async function performRefresh(): Promise<AuthSession | null> {
  try {
    const response = await http("POST", "/api/v1/auth/refresh");
    if (!response.ok) {
      accessToken = null;
      return null;
    }
    return await readSession(response);
  } catch {
    accessToken = null;
    return null;
  }
}

/** Revokes the refresh session server-side and clears the local token. */
export async function logoutAccount(): Promise<void> {
  try {
    await http("POST", "/api/v1/auth/logout");
  } catch {
    /* the local session ends either way */
  }
  accessToken = null;
}

/* -------------------------------------------------------------------------- */
/* Account settings                                                            */
/* -------------------------------------------------------------------------- */

export interface ProfileUpdate {
  email?: string;
  displayName?: string;
}

/**
 * Saves profile changes. A new email is staged as `pendingEmail`; the caller
 * must then use `confirmEmailChange(code)` to make it active.
 *
 * @throws {ApiError} INVALID_INPUT | EMAIL_TAKEN | AUTH_REQUIRED | SERVER
 */
export async function updateProfile(
  input: ProfileUpdate,
): Promise<UserProfile> {
  const email = input.email?.trim();
  const displayName = input.displayName?.trim();

  if (email !== undefined && email !== "" && !isEmail(email)) {
    throw new ApiError("Enter a valid email address.", 400, "INVALID_INPUT");
  }
  if (displayName !== undefined && displayName.length > 80) {
    throw new ApiError(
      "Your name must be 80 characters or fewer.",
      400,
      "INVALID_INPUT",
    );
  }

  const response = await http("PATCH", "/api/v1/auth/me", {
    email: email || null,
    displayName: displayName || null,
  });

  if (response.status === 401) {
    throw await problem(
      response,
      "Sign in to change your profile.",
      "AUTH_REQUIRED",
    );
  }
  if (response.status === 409) {
    throw await problem(response, "That email is already registered.", "EMAIL_TAKEN");
  }
  if (response.status === 400 || response.status === 422) {
    throw await problem(
      response,
      "That profile change is not valid.",
      "INVALID_INPUT",
    );
  }
  if (!response.ok) {
    throw await problem(response, "Your profile could not be updated.", "SERVER");
  }

  return (await readJson(response)) as UserProfile;
}

/** Confirms a staged email change with the code sent to the new address. */
export async function confirmEmailChange(code: string): Promise<UserProfile> {
  const value = code.trim();
  if (!isCode(value)) {
    throw new ApiError(
      "Enter the 6-digit code we sent to your new email.",
      400,
      "INVALID_INPUT",
    );
  }

  const response = await http("POST", "/api/v1/auth/verify-email/confirm-change", {
    code: value,
  });

  if (response.status === 400) {
    throw await problem(
      response,
      "That code is invalid or has expired. Save your email again to get a new one.",
      "INVALID_CODE",
    );
  }
  if (response.status === 401) {
    throw await problem(
      response,
      "Sign in to confirm your new email.",
      "AUTH_REQUIRED",
    );
  }
  if (response.status === 409) {
    throw await problem(
      response,
      "That email is already registered.",
      "EMAIL_TAKEN",
    );
  }
  if (!response.ok) {
    throw await problem(response, "Could not confirm your new email.", "SERVER");
  }

  return (await readJson(response)) as UserProfile;
}

/**
 * Changes the account password.
 *
 * @throws {ApiError} INVALID_INPUT | AUTH_REQUIRED | INCORRECT_PASSWORD |
 *                    SERVER
 */
export async function changePassword(
  currentPassword: string,
  newPassword: string,
): Promise<void> {
  if (!currentPassword) {
    throw new ApiError("Enter your current password.", 400, "INVALID_INPUT");
  }
  if (newPassword.length < 8 || newPassword.length > 72) {
    throw new ApiError(
      "Passwords must be between 8 and 72 characters.",
      400,
      "INVALID_INPUT",
    );
  }
  if (newPassword === currentPassword) {
    throw new ApiError(
      "Choose a password that is different from your current one.",
      400,
      "INVALID_INPUT",
    );
  }

  const response = await http("POST", "/api/v1/auth/change-password", {
    currentPassword,
    newPassword,
  });

  if (response.status === 401) {
    throw await problem(
      response,
      "Sign in to change your password.",
      "AUTH_REQUIRED",
    );
  }
  if (response.status === 403) {
    throw await problem(
      response,
      "That is not your current password.",
      "INCORRECT_PASSWORD",
    );
  }
  if (response.status === 400 || response.status === 422) {
    throw await problem(
      response,
      "That password change is not valid.",
      "INVALID_INPUT",
    );
  }
  if (!response.ok) {
    throw await problem(response, "Your password could not be changed.", "SERVER");
  }
}

async function readSession(response: Response): Promise<AuthSession> {
  const session = (await readJson(response)) as AuthSession;
  accessToken = session.accessToken ?? null;
  return session;
}

function isEmail(value: string): boolean {
  return value.length <= 320 && /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(value);
}

function isCode(value: string): boolean {
  return /^\d{6}$/.test(value);
}

/* -------------------------------------------------------------------------- */
/* Analytics                                                                   */
/* -------------------------------------------------------------------------- */

interface RawAnalytics {
  totalClicks?: number;
  uniqueClicks?: number;
  rangeDays?: number;
}

/** Best-effort analytics: the lookup still succeeds when the endpoint refuses. */
async function withAnalytics(link: ShortenedLink): Promise<LinkStats> {
  try {
    const response = await http(
      "GET",
      `/api/v1/links/${link.id}/analytics?days=7`,
    );
    if (!response.ok) {
      return { link, clicks: null, uniqueClicks: null, rangeDays: 0 };
    }

    const data = (await readJson(response)) as RawAnalytics;
    return {
      link,
      clicks: typeof data.totalClicks === "number" ? data.totalClicks : null,
      uniqueClicks:
        typeof data.uniqueClicks === "number" ? data.uniqueClicks : null,
      rangeDays: typeof data.rangeDays === "number" ? data.rangeDays : 0,
    };
  } catch {
    return { link, clicks: null, uniqueClicks: null, rangeDays: 0 };
  }
}

/** Rows per page on `/dashboard`. */
export const DASHBOARD_PAGE_SIZE = 20;

/** Reporting windows offered by the dashboard range picker. */
export const ANALYTICS_RANGES = [7, 30, 90, 365] as const;

/**
 * The signed-in account's dashboard: its rows plus the account-wide summary.
 *
 * @throws {ApiError} AUTH_REQUIRED | SERVER | NETWORK
 */
export async function fetchDashboard(
  size = DASHBOARD_PAGE_SIZE,
): Promise<LinkDashboard> {
  const response = await http("GET", `/api/v1/links?page=0&size=${size}`);
  if (response.status === 401) {
    throw await problem(
      response,
      "Sign in to open your dashboard.",
      "AUTH_REQUIRED",
    );
  }
  if (!response.ok) {
    throw await problem(response, "Could not load your dashboard.");
  }

  return (await readJson(response)) as LinkDashboard;
}

/**
 * The daily click series for one owned link (FR-09).
 *
 * @throws {ApiError} AUTH_REQUIRED | NOT_FOUND | SERVER | NETWORK
 */
export async function fetchLinkAnalytics(
  linkId: number,
  days: number,
): Promise<LinkAnalytics> {
  const response = await http(
    "GET",
    `/api/v1/links/${linkId}/analytics?days=${days}`,
  );
  if (response.status === 401) {
    throw await problem(
      response,
      "Sign in to see click analytics.",
      "AUTH_REQUIRED",
    );
  }
  if (!response.ok) {
    throw await problem(response, "Could not load analytics for that link.");
  }

  return (await readJson(response)) as LinkAnalytics;
}

/**
 * Country / device / OS / browser / referrer breakdowns (FR-10).
 *
 * The backend answers `403` unless the caller holds the paid tier, and that
 * answer is surfaced instead of being replaced by empty tables.
 *
 * @throws {ApiError} PLAN_REQUIRED | AUTH_REQUIRED | SERVER | NETWORK
 */
export async function fetchAdvancedAnalytics(
  linkId: number,
  days: number,
): Promise<AdvancedAnalytics> {
  const response = await http(
    "GET",
    `/api/v1/links/${linkId}/analytics/advanced?days=${days}`,
  );
  if (response.status === 403) {
    throw await problem(
      response,
      "Advanced analytics requires the paid plan.",
      "PLAN_REQUIRED",
    );
  }
  if (response.status === 401) {
    throw await problem(
      response,
      "Sign in to see click analytics.",
      "AUTH_REQUIRED",
    );
  }
  if (!response.ok) {
    throw await problem(response, "Could not load the advanced breakdowns.");
  }

  return (await readJson(response)) as AdvancedAnalytics;
}
