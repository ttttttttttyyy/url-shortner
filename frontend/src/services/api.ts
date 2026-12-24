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
  effectiveStatus?: OwnerStatus | "EXPIRED";
  /** Stored row status: `ACTIVE` | `DISABLED` | `BLOCKED`. */
  status?: OwnerStatus;
  /** `true` when the owner chose the short code — a paid feature. */
  customAlias?: boolean;
  updatedAt?: string;
}

export interface ShortenRequest {
  url: string;
  alias?: string;
  password?: string;
  expiresAt?: string;
}

export type OwnerStatus = "ACTIVE" | "DISABLED" | "BLOCKED";
export interface LinkDetail extends Required<ShortenedLink> {
  passwordProtected: boolean;
}
export interface UpdateLinkRequest extends Partial<ShortenRequest> {
  active?: boolean;
  clearExpiry?: boolean;
  clearPassword?: boolean;
}
export interface AccountPlan {
  plan: "FREE" | "PAID";
  active: boolean;
  startedAt: string | null;
  endsAt: string | null;
  entitlements: {
    maxLinks: number;
    customAliases: boolean;
    passwordProtection: boolean;
    advancedAnalytics: boolean;
    adFreeRedirects: boolean;
  };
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
  | "NOT_FOUND"
  | "AUTH_REQUIRED"
  | "INVALID_CREDENTIALS"
  | "INVALID_CODE"
  | "INCORRECT_PASSWORD"
  | "EMAIL_TAKEN"
  | "PLAN_REQUIRED"
  | "FORBIDDEN"
  | "CONFLICT"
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

const BASE_URL = (process.env.NEXT_PUBLIC_API_BASE_URL ?? DEFAULT_BASE_URL).replace(/\/+$/, "");

/** Host shown in the custom-alias prefix, e.g. `localhost:10004`. */
const configuredDomain = (process.env.NEXT_PUBLIC_SHORT_DOMAIN || BASE_URL).replace(/\/+$/, "");
const shortOrigin = /^https?:\/\//i.test(configuredDomain)
  ? configuredDomain
  : `${BASE_URL.startsWith("http://") ? "http" : "https"}://${configuredDomain}`;
export const SHORT_DOMAIN = stripProtocol(shortOrigin);

export function publicShortUrl(code: string) {
  return `${shortOrigin}/${encodeURIComponent(code)}`;
}

/** Called only by the Next.js public route. Never follow a visitor redirect
 * on the server, or send account credentials to the short-link resolver. */
export async function resolveShortLink(code: string, request: Request) {
  const target = new URL(`/${code}`, process.env.SHORTLY_RESOLVER_ORIGIN || BASE_URL);
  const incoming = new URL(request.url);
  if (target.origin === incoming.origin) throw new Error("Set SHORTLY_RESOLVER_ORIGIN to Spring.");
  for (const key of ["access", "continue"]) {
    const value = incoming.searchParams.get(key);
    if (value) target.searchParams.set(key, value);
  }
  const headers = new Headers();
  for (const key of ["user-agent", "referer"]) {
    const value = request.headers.get(key);
    if (value) headers.set(key, value);
  }
  const cookies = request.headers
    .get("cookie")
    ?.split(/;\s*/)
    .filter((cookie) => /^SHORTLY_(LINK_ACCESS|AD_CONTINUE)=/.test(cookie));
  if (cookies?.length) headers.set("cookie", cookies.join("; "));
  // Only enable behind an ingress that overwrites X-Real-IP.
  const ip = request.headers.get("x-real-ip");
  if (process.env.SHORTLY_TRUST_INGRESS === "true" && ip && /^[\da-f:.]+$/i.test(ip)) {
    headers.set("x-forwarded-for", ip);
  }
  return fetch(target, {
    method: request.method,
    headers,
    cache: "no-store",
    redirect: "manual",
    signal: AbortSignal.timeout(15000),
  });
}

/* -------------------------------------------------------------------------- */
/* Public API                                                                  */
/* -------------------------------------------------------------------------- */

/**
 * Create a short link. Returns the backend's `201` body unchanged.
 *
 * @throws {ApiError} INVALID_URL | ALIAS_INVALID | ALIAS_TAKEN |
 *                    PLAN_REQUIRED | RATE_LIMITED | NETWORK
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

  validateOptions(req, true);

  const response = await http("POST", "/api/v1/links", {
    ...req,
    url: normalized,
  });

  if (response.status === 409) {
    throw await problem(response, "That alias is already taken.", "ALIAS_TAKEN");
  }
  if (response.status === 403) {
    throw await problem(response, "Check your plan limits and permissions.", "PLAN_REQUIRED");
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
  return (await fetchDashboard(limit)).items;
}

/**
 * Remove a link. Requires an account, because the backend only lets an owner
 * delete their own rows.
 *
 * @throws {ApiError} AUTH_REQUIRED | SERVER | NETWORK
 */
export async function deleteLink(id: number): Promise<void> {
  const response = await http("DELETE", `/api/v1/links/${id}`);
  if (!response.ok) {
    throw await problem(
      response,
      response.status === 401 ? "Sign in to delete your links." : "Could not delete that link.",
      response.status === 401 ? "AUTH_REQUIRED" : "SERVER",
    );
  }
}

/**
 * Look up a link by its short code and return its headline numbers.
 * Powers the "Track & Manage" tab.
 */
export async function trackLink(query: string): Promise<LinkStats> {
  const code = shortCodeFrom(query);
  if (!code) {
    throw new ApiError("Enter a short link or code to look up.", 400, "NOT_FOUND");
  }

  for await (const page of ownedPages()) {
    const match = page.items.find((item) => item.shortCode === code);
    if (match) return withAnalytics(match);
  }
  throw new ApiError(`No link found for "${code}".`, 404, "NOT_FOUND");
}

/* -------------------------------------------------------------------------- */
/* Helpers exposed to the UI                                                   */
/* -------------------------------------------------------------------------- */

/** Normalises pasted input. Returns `null` when it cannot be a URL. */
export function normalizeUrl(raw: string): string | null {
  const value = raw.trim();
  const authority = /^https?:\/\/([^/?#]+)/i.exec(value)?.[1];
  if (
    !authority ||
    /[^\x21-\x7e]|[@%]/.test(authority) ||
    value.length > 2048 ||
    /[\s\\<>"{}|^`]|%(?![\da-f]{2})/i.test(value)
  )
    return null;
  try {
    const parsed = new URL(value);
    if (parsed.port === "0" || parsed.username || parsed.password) return null;
    const host = parsed.hostname.replace(/\.$/, "");
    if (
      !host.startsWith("[") &&
      !host.split(".").every((part) => /^[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?$/i.test(part))
    )
      return null;
    const short = new URL(shortOrigin);
    if (
      parsed.protocol === short.protocol &&
      host === short.hostname.replace(/\.$/, "") &&
      parsed.port === short.port
    )
      return null;
    if (value.replace(/[^\x00-\x7f]+/g, encodeURIComponent).length > 2048) return null;
    return value;
  } catch {
    return null;
  }
}

export const MAX_ALIAS = Number(process.env.NEXT_PUBLIC_SHORT_CODE_MAX_LENGTH || 32);
const RESERVED = new Set(
  "api admin actuator auth billing contact health login logout metrics privacy qr register report static terms verify".split(
    " ",
  ),
);

/** Client-side mirror of the backend alias rule (FR-08). */
export function isValidAlias(alias: string): boolean {
  if (
    typeof window !== "undefined" &&
    window.location.origin === shortOrigin &&
    alias === "dashboard"
  )
    return false;
  return (
    alias.length <= MAX_ALIAS &&
    /^[a-z0-9](?:[a-z0-9_-]*[a-z0-9])?$/i.test(alias) &&
    !RESERVED.has(alias.toLowerCase())
  );
}

export function shortCodeFrom(input: string) {
  const raw = input.trim().split(/[?#]/)[0];
  const match = /^(?:(?:https?:\/\/)?([^/]+)\/|\/)?([A-Za-z0-9_-]{1,32})\/?$/i.exec(raw);
  if (!match) return "";
  if (match[1] && match[1].toLowerCase() !== SHORT_DOMAIN.toLowerCase()) return "";
  return match[2];
}

export function verifyLink(code: string, password: string) {
  return request<{ accessToken: string; redirectUrl: string; expiresIn: number }>(
    "POST",
    `/links/${encodeURIComponent(code)}/verify`,
    { password },
  );
}

export const reportReasons = {
  spam: "Spam",
  phishing: "Phishing",
  malware: "Malware",
  abuse: "Abuse",
  inappropriate: "Inappropriate content",
  other: "Other",
};

export function reportLink(input: string, reason: string, details: string) {
  const code = shortCodeFrom(input);
  if (!code || !Object.hasOwn(reportReasons, reason) || details.length > 1000) {
    throw new ApiError(
      "Enter a valid short code, reason and up to 1,000 characters of details.",
      400,
      "INVALID_INPUT",
    );
  }
  return request<{ reportId: number | null; status: "OPEN" | "ALREADY_REPORTED" }>(
    "POST",
    `/links/${code}/reports`,
    { reason, details: details.trim() || undefined },
  );
}

export function expiryLimit(guest: boolean) {
  const max = Number(process.env.NEXT_PUBLIC_LINK_MAX_EXPIRATION_DAYS || 3650);
  const retention = Number(process.env.NEXT_PUBLIC_GUEST_LINK_RETENTION_DAYS || 30);
  return guest && retention > 0 ? Math.min(max, retention) : max;
}

function validateOptions(input: UpdateLinkRequest, creating: boolean) {
  if (input.alias !== undefined && !isValidAlias(input.alias)) {
    throw new ApiError(
      `Use a non-reserved alias of 1–${MAX_ALIAS} letters or digits, with - or _ only inside.`,
      422,
      "ALIAS_INVALID",
    );
  }
  const password = input.password;
  if (
    password !== undefined &&
    (!password.trim() ||
      (creating && password.length < 8) ||
      new TextEncoder().encode(password).length > 128)
  ) {
    throw new ApiError(
      `Use a non-blank password${creating ? " of at least 8 characters" : ""} (maximum 128 bytes).`,
      400,
      "INVALID_INPUT",
    );
  }
  if (input.expiresAt) {
    const delta = Date.parse(input.expiresAt) - Date.now();
    const max = expiryLimit(creating && !accessToken);
    if (!Number.isFinite(delta) || delta <= 0 || delta > max * 86400000) {
      throw new ApiError(`Choose a future expiration within ${max} days.`, 422, "INVALID_INPUT");
    }
  }
}

export function getLink(id: number) {
  return request<LinkDetail>("GET", `/links/${id}`);
}

export function updateLink(id: number, changes: UpdateLinkRequest) {
  validateOptions(changes, false);
  if (changes.url !== undefined && !normalizeUrl(changes.url)) {
    throw new ApiError(
      "Enter a valid HTTP or HTTPS destination without credentials.",
      422,
      "INVALID_URL",
    );
  }
  return request<LinkDetail>("PATCH", `/links/${id}`, changes);
}

export async function getQr(id: number) {
  const response = await http("GET", `/api/v1/links/${id}/qr`);
  if (!response.ok) throw await problem(response, "Unable to load the QR code.");
  return URL.createObjectURL(await response.blob());
}

export function getPlan() {
  return request<AccountPlan>("GET", "/account/plan");
}

export function getUsage() {
  return request<{ used: number; limit: number; unlimited: boolean; remaining: number }>(
    "GET",
    "/account/usage",
  );
}

export function getProfile() {
  return request<UserProfile>("GET", "/auth/me");
}

export const metricLabels = {
  totalUsers: "Total users",
  activeUsers: "Active users",
  disabledUsers: "Disabled users",
  totalLinks: "Total links",
  activeLinks: "Active links",
  disabledLinks: "Disabled links",
  blockedLinks: "Blocked links",
  deletedLinks: "Deleted links",
  expiredLinks: "Expired links",
  totalClicks: "Total clicks",
  clicksLast30Days: "Clicks · last 30 days",
  openReports: "Open reports",
};
export function getMetrics() {
  return request<Record<keyof typeof metricLabels, number>>("GET", "/admin/metrics");
}

export const auditActions = [
  "ACCOUNT_REGISTERED",
  "USER_STATUS_CHANGED",
  "LINK_MODERATED",
  "REPORT_SUBMITTED",
  "REPORT_RESOLVED",
  "SUBSCRIPTION_ACTIVATED",
  "SUBSCRIPTION_CANCELED",
  "PROFILE_UPDATED",
  "PASSWORD_CHANGED",
  "EMAIL_VERIFICATION_SENT",
  "EMAIL_VERIFIED",
  "EMAIL_CHANGE_REQUESTED",
  "EMAIL_CHANGED",
  "PASSWORD_RESET_REQUESTED",
  "PASSWORD_RESET_COMPLETED",
] as const;
export const moderationStatuses = ["ACTIVE", "DISABLED", "BLOCKED", "DELETED"] as const;
export const reportStatuses = ["OPEN", "RESOLVED", "DISMISSED"] as const;

export interface AdminRows {
  users: {
    id: number;
    displayName: string | null;
    email: string;
    createdAt: string;
    role: "USER" | "ADMIN";
    status: "ACTIVE" | "DISABLED";
  };
  links: {
    id: number;
    shortCode: string;
    ownerId: number | null;
    destinationUrl: string;
    status: (typeof moderationStatuses)[number];
    createdAt: string;
    expiresAt: string | null;
  };
  reports: {
    id: number;
    linkId: number;
    reason: string;
    details: string | null;
    status: (typeof reportStatuses)[number];
    createdAt: string;
    resolvedAt: string | null;
    resolvedBy: number | null;
  };
  audit: {
    id: number;
    actorId: number | null;
    action: (typeof auditActions)[number];
    occurredAt: string;
    targetId: number | null;
    targetType: string;
    details: string | null;
  };
}

interface AdminPage<T> {
  items: T[];
  page: number;
  size: number;
  pages: number;
  total: number;
}

export type AdminFilter = Partial<Record<"status" | "actorId" | "action" | "targetType", string>>;
export function getAdminPage<K extends keyof AdminRows>(
  section: K,
  page: number,
  filter: AdminFilter,
  size = DASHBOARD_PAGE_SIZE,
) {
  const params = new URLSearchParams({ page: String(page), size: String(size) });
  for (const [key, value] of Object.entries(filter)) {
    if (value) params.set(key, value);
  }
  return request<AdminPage<AdminRows[K]>>("GET", `/admin/${section}?${params}`);
}

/** Reports contain only a link ID. The single-link endpoint is owner-only,
 * so look up the matching admin row on demand, stopping when the dialog closes. */
export async function getReportedLink(linkId: number, signal: AbortSignal) {
  for (let page = 0; ; page++) {
    signal.throwIfAborted();
    const result = await getAdminPage("links", page, {}, 100);
    signal.throwIfAborted();
    const link = result.items.find((item) => item.id === linkId);
    if (link) return link;
    if (page + 1 >= result.pages || !result.items.length) break;
  }
  throw new ApiError("The reported link could not be found.", 404, "NOT_FOUND");
}

type AdminChanges = {
  users: AdminRows["users"]["status"];
  links: "ACTIVE" | "BLOCKED";
  reports: "RESOLVED" | "DISMISSED";
};

export function setAdminStatus<K extends keyof AdminChanges>(
  section: K,
  id: number,
  status: AdminChanges[K],
) {
  return request<AdminPage<AdminRows[K]>>("PATCH", `/admin/${section}/${id}/status`, { status });
}

interface PlanOffer {
  plan: AccountPlan["plan"];
  amount: string;
  currency: string;
  features: string[];
}

export function getPlans() {
  return request<{ plans: PlanOffer[] }>("GET", "/billing/plans");
}

interface Checkout {
  orderId: string;
  approvalUrl: string | null;
  status: string;
}

const orderPattern = /^[A-Za-z0-9-]{1,64}$/;
const pendingKey = (order: string) => `shortly:paypal:${order}`;

export async function startCheckout(userId: number) {
  const { approvalUrl, orderId } = await request<Checkout>("POST", "/billing/checkout");
  const url = approvalUrl && new URL(approvalUrl);
  if (
    !url ||
    url.protocol !== "https:" ||
    !/(^|\.)paypal\.com$/i.test(url.hostname) ||
    !orderId ||
    !orderPattern.test(orderId)
  ) {
    throw new Error("PayPal did not return a valid approval link.");
  }
  // Keep only the order correlation in this tab. Never store access tokens.
  sessionStorage.setItem(pendingKey(orderId), String(userId));
  window.location.assign(url.href);
}

const captures = new Map<string, Promise<void>>();

export async function captureCheckout(orderId: string, userId: number) {
  if (!orderPattern.test(orderId)) throw new Error("The PayPal order token is missing or invalid.");
  const key = pendingKey(orderId);
  const pending = sessionStorage.getItem(key);
  if (pending === `captured:${userId}`) return;
  if (pending !== String(userId)) {
    throw new Error("Return to the browser tab and account that started this order.");
  }
  // Strict Mode, retries and reloads must not charge an already captured order.
  let capture = captures.get(key);
  if (!capture) {
    capture = request<Checkout>("POST", "/billing/capture", { orderId })
      .then((result) => {
        if (result.status !== "COMPLETED" || result.orderId !== orderId) {
          throw new Error("PayPal has not confirmed this order.");
        }
        sessionStorage.setItem(key, `captured:${userId}`);
      })
      .finally(() => captures.delete(key));
    captures.set(key, capture);
  }
  return capture;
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

/** Keep the provider in sync when an API request has to renew a session. */
let rotationListener: ((session: AuthSession | null) => void) | undefined;
export function onSessionRotation(listener: (session: AuthSession | null) => void) {
  rotationListener = listener;
  return () => {
    rotationListener = undefined;
  };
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
  const anonymous =
    path.endsWith("/verify") ||
    path === "/api/v1/billing/plans" ||
    /^\/api\/v1\/auth\/(refresh|login|logout|register|verify-email$|verify-email\/resend|password-reset)/.test(
      path,
    );
  const token = anonymous ? null : accessToken;
  if (token) headers["Authorization"] = `Bearer ${token}`;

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
  if (response.status === 401 && token && accessToken && !retried) {
    if (token === accessToken) {
      const session = await refreshSession();
      rotationListener?.(session);
    }
    if (accessToken) return http(method, path, body, true);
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
  const defaults: Record<number, ApiErrorCode> = {
    400: "INVALID_INPUT",
    401: "AUTH_REQUIRED",
    403: "FORBIDDEN",
    404: "NOT_FOUND",
    409: "CONFLICT",
    422: "INVALID_INPUT",
    429: "RATE_LIMITED",
  };
  const mapped = code && code !== "SERVER" ? code : (defaults[status] ?? "SERVER");
  const wait = response.headers.get("Retry-After");
  const retry =
    status === 429
      ? wait && /^\d+$/.test(wait)
        ? ` Retry in ${wait} seconds.`
        : " Please wait before retrying."
      : "";
  return new ApiError((detail || fallback) + retry, status, mapped);
}

async function request<T>(method: string, path: string, body?: unknown): Promise<T> {
  const response = await http(method, `/api/v1${path}`, body);
  if (!response.ok)
    throw await problem(response, `Request failed (${response.status}). Please try again.`);
  return (await readJson(response)) as T;
}

export function errorMessage(error: unknown) {
  return error instanceof Error ? error.message : "Something went wrong. Please try again.";
}

async function readJson(response: Response): Promise<unknown> {
  try {
    return await response.json();
  } catch {
    throw new ApiError("The backend returned an unreadable response.", 0, "SERVER");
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
export async function registerAccount(input: SignUpInput): Promise<UserProfile> {
  const email = input.email.trim();
  const password = input.password;
  const displayName = input.displayName?.trim();

  if (!isEmail(email)) {
    throw new ApiError("Enter a valid email address.", 400, "INVALID_INPUT");
  }
  if (password.length < 8 || password.length > 72) {
    throw new ApiError("Passwords must be between 8 and 72 characters.", 400, "INVALID_INPUT");
  }
  if (displayName && displayName.length > 80) {
    throw new ApiError("Your name must be 80 characters or fewer.", 400, "INVALID_INPUT");
  }
  const response = await http("POST", "/api/v1/auth/register", {
    email,
    password,
    displayName: displayName || null,
  });

  if (response.status === 409) {
    throw await problem(response, "That email is already registered.", "EMAIL_TAKEN");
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
export async function verifyEmail(email: string, code: string): Promise<AuthSession> {
  const normalized = email.trim();
  const value = code.trim();

  if (!isEmail(normalized)) {
    throw new ApiError("Enter a valid email address.", 400, "INVALID_INPUT");
  }
  if (!isCode(value)) {
    throw new ApiError("Enter the 6-digit verification code we sent you.", 400, "INVALID_INPUT");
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
    throw await problem(response, "Too many code attempts. Try again in a minute.", "RATE_LIMITED");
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
    throw await problem(response, "Please wait before requesting another code.", "RATE_LIMITED");
  }
  if (!response.ok) {
    throw await problem(response, "Could not resend the code.", "SERVER");
  }
}

/** Signs in with email and password. */
export async function loginAccount(email: string, password: string): Promise<AuthSession> {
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
    throw await problem(response, "That email and password don't match.", "INVALID_CREDENTIALS");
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
    throw await problem(response, "Please wait before requesting another code.", "RATE_LIMITED");
  }
  if (!response.ok) {
    throw await problem(response, "Could not resend the code.", "SERVER");
  }
}

/** Sets a new password using the emailed code. */
export async function confirmPasswordReset(input: PasswordResetInput): Promise<void> {
  const email = input.email.trim();
  const code = input.code.trim();
  const newPassword = input.newPassword;

  if (!isEmail(email)) {
    throw new ApiError("Enter a valid email address.", 400, "INVALID_INPUT");
  }
  if (!isCode(code)) {
    throw new ApiError("Enter the 6-digit code we sent you.", 400, "INVALID_INPUT");
  }
  if (newPassword.length < 8 || newPassword.length > 72) {
    throw new ApiError("Passwords must be between 8 and 72 characters.", 400, "INVALID_INPUT");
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
    throw await problem(response, "Too many code attempts. Try again in a minute.", "RATE_LIMITED");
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
export async function updateProfile(input: ProfileUpdate): Promise<UserProfile> {
  const email = input.email?.trim();
  const displayName = input.displayName?.trim();

  if (email !== undefined && email !== "" && !isEmail(email)) {
    throw new ApiError("Enter a valid email address.", 400, "INVALID_INPUT");
  }
  if (displayName !== undefined && displayName.length > 80) {
    throw new ApiError("Your name must be 80 characters or fewer.", 400, "INVALID_INPUT");
  }

  const response = await http("PATCH", "/api/v1/auth/me", {
    email: email || null,
    displayName: displayName || null,
  });

  if (response.status === 401) {
    throw await problem(response, "Sign in to change your profile.", "AUTH_REQUIRED");
  }
  if (response.status === 409) {
    throw await problem(response, "That email is already registered.", "EMAIL_TAKEN");
  }
  if (response.status === 400 || response.status === 422) {
    throw await problem(response, "That profile change is not valid.", "INVALID_INPUT");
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
    throw new ApiError("Enter the 6-digit code we sent to your new email.", 400, "INVALID_INPUT");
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
    throw await problem(response, "Sign in to confirm your new email.", "AUTH_REQUIRED");
  }
  if (response.status === 409) {
    throw await problem(response, "That email is already registered.", "EMAIL_TAKEN");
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
export async function changePassword(currentPassword: string, newPassword: string): Promise<void> {
  if (!currentPassword) {
    throw new ApiError("Enter your current password.", 400, "INVALID_INPUT");
  }
  if (newPassword.length < 8 || newPassword.length > 72) {
    throw new ApiError("Passwords must be between 8 and 72 characters.", 400, "INVALID_INPUT");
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
    throw await problem(response, "Sign in to change your password.", "AUTH_REQUIRED");
  }
  if (response.status === 403) {
    throw await problem(response, "That is not your current password.", "INCORRECT_PASSWORD");
  }
  if (response.status === 400 || response.status === 422) {
    throw await problem(response, "That password change is not valid.", "INVALID_INPUT");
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

/** Best-effort analytics: the lookup still succeeds when the endpoint refuses. */
async function withAnalytics(link: ShortenedLink): Promise<LinkStats> {
  try {
    const data = await fetchLinkAnalytics(link.id, 7);
    return {
      link,
      clicks: data.totalClicks,
      uniqueClicks: data.uniqueClicks,
      rangeDays: data.rangeDays,
    };
  } catch {
    return { link, clicks: null, uniqueClicks: null, rangeDays: 0 };
  }
}

/** Rows per page on `/dashboard`. */
export const DASHBOARD_PAGE_SIZE = 20;

/** Reporting windows offered by the dashboard range picker. */
export const ANALYTICS_RANGES = [7, 30, 90, 365] as const;

/** Limit fan-out for large accounts and stop queuing work after navigation. */
export async function loadAnalytics(links: ShortenedLink[], days: number, signal: AbortSignal) {
  const rows: Record<number, LinkAnalytics> = {};
  let index = 0;
  let failure = "";
  async function worker() {
    while (index < links.length && !signal.aborted) {
      const { id } = links[index++];
      try {
        rows[id] = await fetchLinkAnalytics(id, days);
      } catch (error) {
        failure ||= errorMessage(error);
      }
    }
  }
  await Promise.all(Array.from({ length: Math.min(6, links.length) }, worker));
  return { rows, failure };
}

/**
 * The signed-in account's dashboard: its rows plus the account-wide summary.
 *
 * @throws {ApiError} AUTH_REQUIRED | SERVER | NETWORK
 */
export async function fetchDashboard(
  size = DASHBOARD_PAGE_SIZE,
  page = 0,
  status?: OwnerStatus,
): Promise<LinkDashboard> {
  const response = await http(
    "GET",
    `/api/v1/links?page=${page}&size=${size}${status ? `&status=${status}` : ""}`,
  );
  if (response.status === 401) {
    throw await problem(response, "Sign in to open your dashboard.", "AUTH_REQUIRED");
  }
  if (!response.ok) {
    throw await problem(response, "Could not load your dashboard.");
  }

  return (await readJson(response)) as LinkDashboard;
}

async function* ownedPages(signal?: AbortSignal, status?: OwnerStatus) {
  for (let page = 0; ; page++) {
    signal?.throwIfAborted();
    const result = await fetchDashboard(100, page, status);
    yield result;
    if (page + 1 >= result.totalPages) return;
  }
}

export async function loadOwnedLinks(signal?: AbortSignal, status?: OwnerStatus) {
  const items = new Map<number, ShortenedLink>();
  let summary: UsageSummary | undefined;
  let total = 0;
  for await (const result of ownedPages(signal, status)) {
    summary = result.summary;
    total = result.totalElements;
    result.items.forEach((link) => items.set(link.id, link));
  }
  if (!summary || items.size !== total) {
    throw new ApiError(
      "The link list changed while loading. Refresh to try again.",
      409,
      "CONFLICT",
    );
  }
  return { items: Array.from(items.values()), summary };
}

/**
 * The daily click series for one owned link (FR-09).
 *
 * @throws {ApiError} AUTH_REQUIRED | NOT_FOUND | SERVER | NETWORK
 */
export async function fetchLinkAnalytics(linkId: number, days: number): Promise<LinkAnalytics> {
  const response = await http("GET", `/api/v1/links/${linkId}/analytics?days=${days}`);
  if (response.status === 401) {
    throw await problem(response, "Sign in to see click analytics.", "AUTH_REQUIRED");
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
  const response = await http("GET", `/api/v1/links/${linkId}/analytics/advanced?days=${days}`);
  if (response.status === 403) {
    throw await problem(response, "Advanced analytics requires the paid plan.", "PLAN_REQUIRED");
  }
  if (response.status === 401) {
    throw await problem(response, "Sign in to see click analytics.", "AUTH_REQUIRED");
  }
  if (!response.ok) {
    throw await problem(response, "Could not load the advanced breakdowns.");
  }

  return (await readJson(response)) as AdvancedAnalytics;
}
