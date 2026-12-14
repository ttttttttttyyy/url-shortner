"use client";

import * as React from "react";
import { AnimatePresence, motion, useReducedMotion } from "framer-motion";
import {
  AlertCircle,
  ArrowRight,
  BarChart3,
  Check,
  Copy,
  Link2,
  Loader2,
  Lock,
  Search,
  TrendingUp,
} from "lucide-react";

import {
  ApiError,
  copyToClipboard,
  isValidAlias,
  normalizeUrl,
  relativeTime,
  shortenUrl,
  stripProtocol,
  trackLink,
  SHORT_DOMAIN,
  type LinkStats,
  type ShortenedLink,
} from "@/services/api";
import { useLinks } from "@/components/LinkStore";
import { useAuth } from "@/components/AuthProvider";
import QrCodeDialog from "@/components/QrCodeDialog";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Tabs, TabsContent, TabsList, TabsTrigger } from "@/components/ui/tabs";
import { cn } from "@/lib/utils";

type Phase = "idle" | "loading" | "success";

const ALIAS_HINT = "3–32 chars · a–z, 0–9, -";

export default function UrlShortener() {
  const reduceMotion = useReducedMotion();
  const { add, links } = useLinks();
  const { status: authStatus, user, openAuth, openUpgrade } = useAuth();

  const [tab, setTab] = React.useState("shorten");

  // Shorten tab
  const [url, setUrl] = React.useState("");
  const [alias, setAlias] = React.useState("");
  const [phase, setPhase] = React.useState<Phase>("idle");
  const [error, setError] = React.useState<string | null>(null);
  const [aliasError, setAliasError] = React.useState<string | null>(null);
  const [result, setResult] = React.useState<ShortenedLink | null>(null);
  const [copied, setCopied] = React.useState(false);

  // Track tab
  const [query, setQuery] = React.useState("");
  const [tracking, setTracking] = React.useState(false);
  const [stats, setStats] = React.useState<LinkStats | null>(null);
  const [trackError, setTrackError] = React.useState<string | null>(null);

  const urlRef = React.useRef<HTMLInputElement>(null);

  /* ------------------------------ validation ----------------------------- */

  const validateAlias = (value: string): string | null => {
    if (value === "") return null;
    if (!isValidAlias(value)) {
      return "Use lowercase letters, numbers and hyphens only.";
    }
    return null;
  };

  /* --------------------------- gated controls --------------------------- */

  /**
   * Custom aliases need an account first and then the PAID tier — the backend
   * rejects them with a 403 otherwise. Clicking the field asks for whichever
   * of the two is missing instead of letting a doomed request go out.
   */
  const canUseAlias = authStatus === "authenticated" && user?.planTier === "PAID";

  const aliasGate: "signin" | "plan" | null = canUseAlias
    ? null
    : authStatus === "loading"
      ? null
      : authStatus === "authenticated"
        ? "plan"
        : "signin";

  const openAliasGate = () => {
    if (aliasGate === "signin") openAuth("signin", "alias");
    else if (aliasGate === "plan") openUpgrade("alias");
  };

  const aliasHint =
    aliasError ??
    (aliasGate === "signin"
      ? "Sign in to put your own name in the link."
      : aliasGate === "plan"
        ? "Custom aliases are a paid feature — choose your tier."
        : ALIAS_HINT);

  const handleSubmit = async (event: React.FormEvent) => {
    event.preventDefault();
    if (phase === "loading") return;

    const normalized = normalizeUrl(url);
    if (!normalized) {
      setError(
        url.trim() === ""
          ? "Paste a URL to shorten."
          : "That doesn't look like a valid URL. Include http:// or https://.",
      );
      urlRef.current?.focus();
      return;
    }

    const aliasProblem = canUseAlias ? validateAlias(alias) : null;
    if (aliasProblem) {
      setAliasError(aliasProblem);
      return;
    }

    setError(null);
    setAliasError(null);
    setPhase("loading");

    try {
      const link = await shortenUrl({
        url: normalized,
        alias: canUseAlias ? alias.trim() || undefined : undefined,
      });
      setResult(link);
      add(link);
      setPhase("success");
    } catch (cause) {
      setPhase("idle");
      if (cause instanceof ApiError) {
        if (cause.code === "ALIAS_TAKEN") {
          setAliasError("That alias is already taken — try another.");
        } else if (
          cause.code === "ALIAS_FORBIDDEN" ||
          cause.code === "ALIAS_INVALID"
        ) {
          setAliasError(cause.message);
        } else {
          setError(cause.message);
        }
      } else {
        setError("Something went wrong. Please try again.");
      }
    }
  };

  const handleCopy = async () => {
    if (!result) return;
    const ok = await copyToClipboard(result.shortUrl);
    if (ok) {
      setCopied(true);
      window.setTimeout(() => setCopied(false), 1800);
    }
  };

  const reset = () => {
    setResult(null);
    setPhase("idle");
    setUrl("");
    setAlias("");
    setError(null);
    setAliasError(null);
    window.setTimeout(() => urlRef.current?.focus(), 60);
  };

  /* -------------------------------- tracking ----------------------------- */

  const handleTrack = async (event: React.FormEvent) => {
    event.preventDefault();
    if (tracking) return;

    if (!query.trim()) {
      setTrackError("Enter a short link or code to look up.");
      return;
    }

    setTracking(true);
    setTrackError(null);
    try {
      setStats(await trackLink(query));
    } catch (cause) {
      setStats(null);
      setTrackError(
        cause instanceof ApiError ? cause.message : "Lookup failed.",
      );
    } finally {
      setTracking(false);
    }
  };

  const suggestions = links.slice(0, 3);

  /* --------------------------------- render ------------------------------ */

  return (
    <div
      id="shorten"
      className="glass glow-edge scroll-mt-28 rounded-[22px] p-4 sm:p-5"
    >
      <Tabs value={tab} onValueChange={setTab}>
        <TabsList className="w-full">
          <TabsTrigger value="shorten" className="flex-1">
            <Link2 className="size-4" />
            Shorten a link
          </TabsTrigger>
          <TabsTrigger value="track" className="flex-1">
            <BarChart3 className="size-4" />
            Track &amp; Manage
          </TabsTrigger>
        </TabsList>

        {/* --------------------------- Shorten tab ------------------------- */}
        <TabsContent value="shorten" className="mt-4">
          <AnimatePresence mode="wait">
            {phase === "success" && result ? (
              <motion.div
                key="success"
                initial={reduceMotion ? { opacity: 0 } : { opacity: 0, y: 14 }}
                animate={{ opacity: 1, y: 0 }}
                exit={reduceMotion ? { opacity: 0 } : { opacity: 0, y: -10 }}
                transition={{ duration: 0.3, ease: [0.22, 1, 0.36, 1] }}
              >
                <div className="rounded-2xl border border-brand/35 bg-brand/[0.09] p-4 sm:p-5">
                  <div className="flex items-center gap-2 text-[13px] font-medium text-brand-soft">
                    <span className="grid size-5 place-items-center rounded-full bg-brand text-white">
                      <Check className="size-3" strokeWidth={3} />
                    </span>
                    Your short link is ready
                    <span className="ml-auto text-muted/80">
                      {relativeTime(result.createdAt)}
                    </span>
                  </div>

                  <p
                    className="mt-3 break-all text-[19px] font-semibold tracking-tight text-paper sm:text-[22px]"
                    aria-live="polite"
                  >
                    {stripProtocol(result.shortUrl)}
                  </p>

                  <p className="mt-1.5 break-all text-[13px] text-muted">
                    → {result.destinationUrl}
                  </p>

                  <div className="mt-4 flex flex-wrap gap-2.5">
                    <Button
                      variant={copied ? "subtle" : "gradient"}
                      onClick={handleCopy}
                      className="flex-1 sm:flex-none"
                    >
                      {copied ? (
                        <>
                          <Check className="size-4" /> Copied
                        </>
                      ) : (
                        <>
                          <Copy className="size-4" /> Copy
                        </>
                      )}
                    </Button>

                    <QrCodeDialog
                      url={result.shortUrl}
                      label={result.shortCode}
                      triggerClassName="grid h-10 min-w-10 place-items-center rounded-xl border border-hairline bg-white/[0.06] px-4 text-paper transition-all hover:-translate-y-0.5 hover:border-white/25 hover:bg-white/[0.1]"
                    />

                    <Button variant="outline" onClick={reset}>
                      Shorten another
                    </Button>
                  </div>
                </div>

                <button
                  type="button"
                  onClick={reset}
                  className="mt-3 text-[13px] text-muted underline-offset-4 transition-colors hover:text-brand-soft hover:underline"
                >
                  ← Back to the form
                </button>
              </motion.div>
            ) : (
              <motion.form
                key="form"
                onSubmit={handleSubmit}
                noValidate
                initial={reduceMotion ? { opacity: 0 } : { opacity: 0, y: 10 }}
                animate={{ opacity: 1, y: 0 }}
                exit={reduceMotion ? { opacity: 0 } : { opacity: 0, y: -8 }}
                transition={{ duration: 0.26, ease: [0.22, 1, 0.36, 1] }}
              >
                {/* Destination URL */}
                <div className="relative">
                  <Link2
                    className="pointer-events-none absolute left-4 top-1/2 z-10 size-4 -translate-y-1/2 text-muted"
                    aria-hidden="true"
                  />
                  <Input
                    ref={urlRef}
                    value={url}
                    onChange={(event) => {
                      setUrl(event.target.value);
                      if (error) setError(null);
                    }}
                    placeholder="Paste your long URL here…"
                    aria-label="Destination URL"
                    aria-invalid={Boolean(error)}
                    aria-describedby={error ? "url-error" : undefined}
                    autoComplete="url"
                    inputMode="url"
                    spellCheck={false}
                    disabled={phase === "loading"}
                    className={cn(
                      "h-12 pl-11 text-[15px]",
                      error && "border-rose-400/60 focus:border-rose-400 focus:ring-rose-400/25",
                    )}
                  />
                </div>

                {error && (
                  <motion.p
                    id="url-error"
                    role="alert"
                    initial={reduceMotion ? false : { opacity: 0, y: -4 }}
                    animate={{ opacity: 1, y: 0 }}
                    className="mt-2 flex items-start gap-1.5 text-[13px] text-rose-300"
                  >
                    <AlertCircle className="mt-0.5 size-3.5 shrink-0" />
                    {error}
                  </motion.p>
                )}

                {/* Alias + submit */}
                <div className="mt-3 flex flex-col gap-3 sm:flex-row sm:items-start">
                  <div className="flex flex-1 items-stretch rounded-xl border border-hairline bg-white/[0.04] transition-all focus-within:border-brand/60 focus-within:ring-2 focus-within:ring-brand/25">
                    <span className="flex select-none items-center rounded-l-xl border-r border-hairline bg-white/[0.05] px-3.5 text-[13px] text-muted">
                      {SHORT_DOMAIN}
                      /
                    </span>
                    <input
                      value={alias}
                      onChange={(event) => {
                        setAlias(event.target.value);
                        if (aliasError) setAliasError(null);
                      }}
                      onBlur={(event) => {
                        if (canUseAlias) {
                          setAliasError(validateAlias(event.target.value));
                        }
                      }}
                      onClick={openAliasGate}
                      readOnly={!canUseAlias}
                      aria-readonly={!canUseAlias}
                      placeholder={
                        aliasGate === "signin"
                          ? "sign in to use your own name"
                          : aliasGate === "plan"
                            ? "paid plan required"
                            : "custom-alias (optional)"
                      }
                      aria-label="Custom alias (optional)"
                      aria-invalid={Boolean(aliasError)}
                      aria-describedby={aliasError ? "alias-error" : "alias-hint"}
                      disabled={phase === "loading"}
                      spellCheck={false}
                      autoComplete="off"
                      autoCapitalize="none"
                      className={cn(
                        "h-12 min-w-0 flex-1 rounded-r-xl bg-transparent px-3.5 text-[15px] text-paper",
                        "placeholder:text-muted/70 focus:outline-none disabled:opacity-50",
                        aliasError && "placeholder:text-rose-200/60",
                        !canUseAlias && "cursor-pointer",
                      )}
                    />
                  </div>

                  <Button
                    type="submit"
                    variant="gradient"
                    size="lg"
                    disabled={phase === "loading"}
                    className="h-12 w-full shrink-0 sm:w-auto"
                  >
                    {phase === "loading" ? (
                      <>
                        <Loader2 className="size-4 animate-spin" />
                        Shortening…
                      </>
                    ) : (
                      <>
                        Shorten
                        <ArrowRight className="size-4" />
                      </>
                    )}
                  </Button>
                </div>

                <p
                  id={aliasError ? "alias-error" : "alias-hint"}
                  role={aliasError ? "alert" : undefined}
                  className={cn(
                    "mt-2 text-[12px]",
                    aliasError ? "text-rose-300" : "text-muted/70",
                  )}
                >
                  {aliasHint}
                </p>

                <span className="sr-only" aria-live="polite">
                  {phase === "loading" ? "Shortening your link" : ""}
                </span>
              </motion.form>
            )}
          </AnimatePresence>
        </TabsContent>

        {/* ---------------------------- Track tab -------------------------- */}
        <TabsContent value="track" className="mt-4">
          {/* Listing links is a bearer-protected endpoint, so a signed-out
              visitor gets the explanation instead of a lookup box. */}
          {authStatus !== "authenticated" && (
            <TrackGate
              loading={authStatus === "loading"}
              onSignIn={() => openAuth("signin", "track")}
            />
          )}
          <form
            onSubmit={handleTrack}
            noValidate
            hidden={authStatus !== "authenticated"}
          >
            <div className="flex flex-col gap-3 sm:flex-row">
              <div className="relative flex-1">
                <Search
                  className="pointer-events-none absolute left-4 top-1/2 z-10 size-4 -translate-y-1/2 text-muted"
                  aria-hidden="true"
                />
                <Input
                  value={query}
                  onChange={(event) => {
                    setQuery(event.target.value);
                    if (trackError) setTrackError(null);
                  }}
                  placeholder="shortly.app/gh-repo"
                  aria-label="Short link to look up"
                  spellCheck={false}
                  disabled={tracking}
                  className="h-12 pl-11 text-[15px]"
                />
              </div>
              <Button
                type="submit"
                variant="gradient"
                size="lg"
                disabled={tracking}
                className="h-12 w-full shrink-0 sm:w-auto"
              >
                {tracking ? (
                  <Loader2 className="size-4 animate-spin" />
                ) : (
                  <TrendingUp className="size-4" />
                )}
                {tracking ? "Looking up…" : "Track"}
              </Button>
            </div>

            {trackError && (
              <p
                role="alert"
                className="mt-2.5 flex items-start gap-1.5 text-[13px] text-rose-300"
              >
                <AlertCircle className="mt-0.5 size-3.5 shrink-0" />
                {trackError}
              </p>
            )}

            {suggestions.length > 0 && !stats && (
              <div className="mt-3 flex flex-wrap items-center gap-2 text-[12px] text-muted/80">
                <span>Try:</span>
                {suggestions.map((link) => (
                  <button
                    key={link.id}
                    type="button"
                    onClick={() => {
                      setQuery(link.shortUrl);
                      setTrackError(null);
                    }}
                    className="rounded-full border border-hairline bg-white/[0.04] px-2.5 py-1 transition-colors hover:border-brand/50 hover:text-brand-soft"
                  >
                    {link.shortCode}
                  </button>
                ))}
              </div>
            )}

            <AnimatePresence mode="wait">
              {stats && (
                <motion.div
                  key={stats.link.id}
                  initial={reduceMotion ? { opacity: 0 } : { opacity: 0, y: 12 }}
                  animate={{ opacity: 1, y: 0 }}
                  exit={{ opacity: 0, y: -8 }}
                  transition={{ duration: 0.28, ease: [0.22, 1, 0.36, 1] }}
                  className="mt-4 rounded-2xl border border-hairline bg-white/[0.04] p-4"
                >
                  <div className="flex flex-wrap items-center justify-between gap-2">
                    <p className="truncate text-sm font-medium text-paper">
                      {stripProtocol(stats.link.shortUrl)}
                    </p>
                    <span className="rounded-full bg-brand/15 px-2.5 py-1 text-[11px] font-semibold text-brand-soft">
                      {stats.link.effectiveStatus ?? "—"}
                    </span>
                  </div>
                  <p className="mt-1 truncate text-[13px] text-muted">
                    {stats.link.destinationUrl}
                  </p>

                  <dl className="mt-4 grid grid-cols-2 gap-3 sm:grid-cols-3">
                    <Stat
                      label={
                        stats.rangeDays > 0
                          ? `Clicks (${stats.rangeDays}d)`
                          : "Clicks"
                      }
                      value={
                        stats.clicks === null
                          ? "—"
                          : stats.clicks.toLocaleString()
                      }
                    />
                    <Stat
                      label="Unique visits"
                      value={
                        stats.uniqueClicks === null
                          ? "—"
                          : stats.uniqueClicks.toLocaleString()
                      }
                    />
                    <Stat
                      label="Status"
                      value={stats.link.effectiveStatus ?? "—"}
                    />
                  </dl>

                  {stats.rangeDays === 0 && (
                    <p className="mt-3 text-[12px] text-muted/80">
                      Click analytics aren&apos;t available for this link yet.
                    </p>
                  )}
                </motion.div>
              )}
            </AnimatePresence>
          </form>
        </TabsContent>
      </Tabs>
    </div>
  );
}

/** Signed-out wall shown instead of the lookup form. */
function TrackGate({
  loading,
  onSignIn,
}: {
  loading: boolean;
  onSignIn: () => void;
}) {
  return (
    <div className="rounded-2xl border border-dashed border-hairline bg-white/[0.02] p-8 text-center">
      <span className="mx-auto grid size-11 place-items-center rounded-xl bg-brand/15 text-brand-soft">
        <Lock className="size-5" aria-hidden="true" />
      </span>
      <p className="mt-4 text-sm font-medium text-paper">
        {loading ? "Checking your session…" : "Sign in to track your links"}
      </p>
      {!loading && (
        <>
          <p className="mx-auto mt-1.5 max-w-md text-[13px] text-muted">
            The backend only lists a signed-in user&apos;s links, so a lookup
            needs an account. Nothing about your links is kept in this browser.
          </p>
          <Button variant="gradient" className="mt-5" onClick={onSignIn}>
            Sign in
          </Button>
        </>
      )}
    </div>
  );
}

function Stat({ label, value }: { label: string; value: string | number }) {
  return (
    <div className="rounded-xl border border-hairline bg-ink/50 px-3 py-2.5">
      <dt className="text-[11px] uppercase tracking-wider text-muted/70">{label}</dt>
      <dd className="mt-1 flex items-center gap-1.5 text-sm font-semibold text-paper">
        {value}
      </dd>
    </div>
  );
}
