"use client";

import * as React from "react";
import Link from "next/link";
import {
  ArrowUpRight,
  BarChart3,
  Link2,
  Loader2,
  Lock,
  LogIn,
  Sparkles,
} from "lucide-react";

import {
  ANALYTICS_RANGES,
  ApiError,
  fetchAdvancedAnalytics,
  fetchDashboard,
  fetchLinkAnalytics,
  prettyShortUrl,
  relativeTime,
  type AdvancedAnalytics,
  type BreakdownEntry,
  type LinkAnalytics,
  type LinkDashboard,
  type ShortenedLink,
  type UserProfile,
} from "@/services/api";
import { useAuth } from "@/components/AuthProvider";
import AccountPanel from "@/components/AccountPanel";
import ClickChart from "@/components/ClickChart";
import { Button } from "@/components/ui/button";
import { cn } from "@/lib/utils";

/**
 * The dashboard: account-wide counts, a daily click chart per link, and the
 * account panel.
 *
 * Everything is read from the backend on mount — there is no local copy of
 * any row. The sign-in wall mirrors the "Track & Manage" gate: signed-out
 * visitors are asked to sign in instead of being shown an empty workspace.
 */
export default function Dashboard() {
  const { status, user, openAuth } = useAuth();

  return (
    <section
      id="dashboard"
      aria-labelledby="dashboard-heading"
      className="relative mx-auto w-full max-w-7xl scroll-mt-24 px-5 pb-24 pt-32 sm:px-8"
    >
      {/* soft glow behind the header, echoing the home hero */}
      <div
        aria-hidden="true"
        className="pointer-events-none absolute inset-x-0 -top-10 h-72 opacity-50 blur-3xl"
        style={{
          background:
            "radial-gradient(ellipse 50% 100% at 50% 0%, rgba(145,71,255,0.35), transparent 70%)",
        }}
      />

      <div className="relative flex flex-wrap items-end justify-between gap-4 border-b border-hairline pb-5">
        <div>
          <span className="rounded-full border border-hairline bg-white/[0.05] px-3 py-1 text-[11px] font-medium uppercase tracking-[0.14em] text-muted">
            Workspace
          </span>
          <h1
            id="dashboard-heading"
            className="mt-3 text-[30px] font-semibold tracking-[-0.03em] text-paper sm:text-[38px]"
          >
            Your dashboard
          </h1>
        </div>
        <p className="max-w-md text-sm text-muted">
          Live counts and daily clicks, read straight from the backend.
        </p>
      </div>

      {status === "loading" && <LoadingWall />}
      {status === "anonymous" && (
        <SignInWall onSignIn={() => openAuth("signin", "dashboard")} />
      )}
      {/* Keyed by account so switching users never flashes the previous
          account's rows while the new one loads. */}
      {status === "authenticated" && user && (
        <DashboardBody key={user.id} user={user} />
      )}
    </section>
  );
}

/* -------------------------------------------------------------------------- */
/* Gates                                                                       */
/* -------------------------------------------------------------------------- */

function LoadingWall() {
  return (
    <div className="mt-8 space-y-4" aria-busy="true" aria-label="Loading dashboard">
      <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3 xl:grid-cols-6">
        {[0, 1, 2, 3, 4, 5].map((card) => (
          <div
            key={card}
            className="h-24 animate-pulse rounded-2xl border border-hairline bg-white/[0.03]"
          />
        ))}
      </div>
      <div className="h-72 animate-pulse rounded-2xl border border-hairline bg-white/[0.03]" />
    </div>
  );
}

function SignInWall({ onSignIn }: { onSignIn: () => void }) {
  return (
    <div className="mt-8 rounded-2xl border border-dashed border-hairline bg-white/[0.02] p-10 text-center">
      <span className="mx-auto grid size-11 place-items-center rounded-xl bg-brand/15 text-brand-soft">
        <BarChart3 className="size-5" />
      </span>
      <p className="mt-4 text-sm font-medium text-paper">
        Your dashboard lives in your account
      </p>
      <p className="mx-auto mt-1.5 max-w-md text-[13px] text-muted">
        The backend keeps links and clicks per signed-in user, so there is
        nothing to chart until you sign in.
      </p>
      <Button variant="gradient" className="mt-5" onClick={onSignIn}>
        <LogIn className="size-4" aria-hidden="true" />
        Sign in to view your dashboard
      </Button>
    </div>
  );
}

/* -------------------------------------------------------------------------- */
/* Body                                                                        */
/* -------------------------------------------------------------------------- */

function DashboardBody({ user }: { user: UserProfile }) {
  const { openUpgrade } = useAuth();

  const [dashboard, setDashboard] = React.useState<LinkDashboard | null>(null);
  const [loadError, setLoadError] = React.useState<string | null>(null);
  const [isLoading, setIsLoading] = React.useState(true);

  const [days, setDays] = React.useState<number>(30);
  const [rows, setRows] = React.useState<Record<number, LinkAnalytics>>({});
  const [rowsFor, setRowsFor] = React.useState<number | null>(null);
  const [rowsError, setRowsError] = React.useState<string | null>(null);
  const [selectedId, setSelectedId] = React.useState<number | null>(null);

  const [advanced, setAdvanced] = React.useState<AdvancedAnalytics | null>(null);
  const [advancedError, setAdvancedError] = React.useState<string | null>(null);

  const read = React.useCallback((): Promise<void> => {
    return fetchDashboard()
      .then((data) => {
        setDashboard(data);
        setLoadError(null);
      })
      .catch((cause: unknown) => {
        setLoadError(
          cause instanceof ApiError
            ? cause.message
            : "Could not load your dashboard.",
        );
      })
      .finally(() => {
        setIsLoading(false);
      });
  }, []);

  React.useEffect(() => {
    void read();
  }, [read]);

  const links = React.useMemo(() => dashboard?.items ?? [], [dashboard]);
  const summary = dashboard?.summary ?? null;
  const selected = React.useMemo(
    () => links.find((link) => link.id === selectedId) ?? links[0] ?? null,
    [links, selectedId],
  );

  const analyticsLoading = links.length > 0 && rowsFor !== days;

  /* One request per row, all in flight together. Rate limiting covers link
     creation and auth only, so analytics are not throttled. Written as a
     promise chain so the effect never sets state synchronously. */
  React.useEffect(() => {
    if (links.length === 0) return;
    let cancelled = false;

    Promise.allSettled(
      links.map((link) => fetchLinkAnalytics(link.id, days)),
    )
      .then((results) => {
        if (cancelled) return;
        const next: Record<number, LinkAnalytics> = {};
        let failed = 0;
        results.forEach((result, index) => {
          if (result.status === "fulfilled") {
            next[links[index].id] = result.value;
          } else {
            failed += 1;
          }
        });
        setRows(next);
        setRowsError(
          failed > 0
            ? `${failed} of ${links.length} links could not be read.`
            : null,
        );
      })
      .catch(() => {
        if (cancelled) return;
        setRowsError("Click analytics could not be loaded.");
      })
      .finally(() => {
        if (!cancelled) setRowsFor(days);
      });

    return () => {
      cancelled = true;
    };
  }, [links, days]);

  /* Advanced breakdowns only exist for the paid tier, so they are fetched
     only then — a free account sees the lock instead of a doomed request. */
  React.useEffect(() => {
    if (!selected || user.planTier !== "PAID") return;
    let cancelled = false;

    fetchAdvancedAnalytics(selected.id, days)
      .then((data) => {
        if (cancelled) return;
        setAdvanced(data);
        setAdvancedError(null);
      })
      .catch((cause: unknown) => {
        if (cancelled) return;
        setAdvanced(null);
        setAdvancedError(
          cause instanceof ApiError
            ? cause.message
            : "Could not load the advanced breakdowns.",
        );
      });

    return () => {
      cancelled = true;
    };
  }, [selected, days, user.planTier]);

  if (isLoading) return <LoadingWall />;

  if (loadError) {
    return (
      <div className="mt-8 rounded-2xl border border-hairline bg-white/[0.03] p-8 text-center">
        <p className="text-sm text-muted">{loadError}</p>
        <Button variant="outline" className="mt-4" onClick={() => void read()}>
          Try again
        </Button>
      </div>
    );
  }

  return (
    <div className="mt-8 space-y-8">
      {summary && <Overview summary={summary} />}

      {/* ------------------------------------------ links + chart ------- */}
      {links.length === 0 ? (
        <EmptyWorkspace />
      ) : (
        <>
          <div className="flex flex-wrap items-center justify-between gap-4">
            <div>
              <h2 className="text-[22px] font-semibold tracking-[-0.02em] text-paper">
                Click analytics
              </h2>
              <p className="mt-1 text-sm text-muted">
                {summary
                  ? `${summary.createdLast30Days} link${
                      summary.createdLast30Days === 1 ? "" : "s"
                    } created in the last 30 days`
                  : "Daily clicks for the selected link"}
              </p>
            </div>

            <RangePicker value={days} onChange={setDays} />
          </div>

          <ChartCard
            link={selected}
            analytics={selected ? rows[selected.id] : undefined}
            days={days}
            loading={analyticsLoading}
            error={rowsError}
          />

          <LinkList
            links={links}
            rows={rows}
            selectedId={selected?.id ?? null}
            days={days}
            loading={analyticsLoading}
            onSelect={setSelectedId}
          />
        </>
      )}

      <AdvancedSection
        tier={user.planTier}
        days={days}
        advanced={advanced}
        error={advancedError}
        onUpgrade={() => openUpgrade("analytics")}
      />

      <AccountPanel user={user} />
    </div>
  );
}

/* -------------------------------------------------------------------------- */
/* Overview                                                                    */
/* -------------------------------------------------------------------------- */

function Overview({
  summary,
}: {
  summary: NonNullable<LinkDashboard["summary"]>;
}) {
  const used = Math.min(
    100,
    (summary.totalLinks / Math.max(1, summary.maxLinks)) * 100,
  );

  const cards: { label: string; value: number; tone?: string }[] = [
    { label: "Active", value: summary.activeLinks, tone: "text-brand-soft" },
    { label: "Expired", value: summary.expiredLinks, tone: "text-amber-200" },
    { label: "Disabled", value: summary.disabledLinks },
    { label: "Blocked", value: summary.blockedLinks, tone: "text-rose-300" },
    {
      label: "Custom aliases",
      value: summary.customAliases,
      tone: "text-brand-soft",
    },
    { label: "All-time links", value: summary.totalLinks },
  ];

  return (
    <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3 xl:grid-cols-6">
      {cards.map((card) => (
        <div
          key={card.label}
          className="rounded-2xl border border-hairline bg-white/[0.03] px-4 py-4 backdrop-blur-xl"
        >
          <p className="text-[10px] font-medium uppercase tracking-[0.14em] text-muted/60">
            {card.label}
          </p>
          <p
            className={cn(
              "mt-1.5 text-[26px] font-semibold tracking-tight",
              card.tone ?? "text-paper",
            )}
          >
            {card.value}
          </p>
          {card.label === "All-time links" && (
            <div className="mt-2.5">
              <div
                role="progressbar"
                aria-valuemin={0}
                aria-valuemax={summary.maxLinks}
                aria-valuenow={summary.totalLinks}
                aria-label={`${summary.totalLinks} of ${summary.maxLinks} links used`}
                className="h-1.5 overflow-hidden rounded-full bg-white/[0.08]"
              >
                <div
                  className="h-full rounded-full bg-gradient-to-r from-[#9147FF] to-[#C084FC]"
                  style={{ width: `${used}%` }}
                />
              </div>
              <p className="mt-1.5 text-[11px] text-muted/70">
                {summary.maxLinks} limit
              </p>
            </div>
          )}
        </div>
      ))}
    </div>
  );
}

function EmptyWorkspace() {
  return (
    <div className="rounded-2xl border border-dashed border-hairline bg-white/[0.02] p-10 text-center">
      <span className="mx-auto grid size-11 place-items-center rounded-xl bg-brand/15 text-brand-soft">
        <Link2 className="size-5" />
      </span>
      <p className="mt-4 text-sm font-medium text-paper">No links yet</p>
      <p className="mx-auto mt-1.5 max-w-sm text-[13px] text-muted">
        Shorten a URL on the home page and its clicks will be charted here.
      </p>
      <Button variant="outline" className="mt-5" asChild>
        <Link href="/#shorten">
          Shorten a URL
          <ArrowUpRight className="size-4" aria-hidden="true" />
        </Link>
      </Button>
    </div>
  );
}

/* -------------------------------------------------------------------------- */
/* Range picker                                                                */
/* -------------------------------------------------------------------------- */

function RangePicker({
  value,
  onChange,
}: {
  value: number;
  onChange: (days: number) => void;
}) {
  return (
    <div
      role="group"
      aria-label="Reporting window"
      className="flex items-center gap-1 rounded-xl border border-hairline bg-white/[0.03] p-1 backdrop-blur-xl"
    >
      {ANALYTICS_RANGES.map((range) => {
        const active = range === value;
        return (
          <button
            key={range}
            type="button"
            onClick={() => onChange(range)}
            aria-pressed={active}
            className={cn(
              "rounded-lg px-3 py-1.5 text-[13px] font-medium transition-colors",
              active
                ? "bg-brand text-white shadow-[0_8px_20px_-10px_rgba(145,71,255,0.9)]"
                : "text-muted hover:bg-white/[0.07] hover:text-paper",
            )}
          >
            {range}d
          </button>
        );
      })}
    </div>
  );
}

/* -------------------------------------------------------------------------- */
/* Chart                                                                       */
/* -------------------------------------------------------------------------- */

function ChartCard({
  link,
  analytics,
  days,
  loading,
  error,
}: {
  link: ShortenedLink | null;
  analytics: LinkAnalytics | undefined;
  days: number;
  loading: boolean;
  error: string | null;
}) {
  if (!link) return null;

  return (
    <article className="overflow-hidden rounded-2xl border border-hairline bg-white/[0.03] backdrop-blur-xl">
      <header className="flex flex-wrap items-center justify-between gap-3 border-b border-hairline px-5 py-4">
        <div className="min-w-0">
          <div className="flex flex-wrap items-center gap-x-3 gap-y-1">
            <a
              href={link.shortUrl}
              target="_blank"
              rel="noopener noreferrer"
              className="truncate text-[15px] font-semibold tracking-tight text-paper transition-colors hover:text-brand-soft"
            >
              {prettyShortUrl(link)}
            </a>
            <StatusBadge status={link.effectiveStatus} />
          </div>
          <p className="mt-1 truncate text-[13px] text-muted" title={link.destinationUrl}>
            {link.destinationUrl}
          </p>
        </div>

        <div className="flex shrink-0 items-center gap-5">
          {analytics && (
            <>
              <Metric label="Clicks" value={analytics.totalClicks} />
              <Metric label="Unique" value={analytics.uniqueClicks} />
            </>
          )}
          <a
            href={link.shortUrl}
            target="_blank"
            rel="noopener noreferrer"
            className="grid size-9 place-items-center rounded-lg border border-hairline bg-white/[0.04] text-muted transition-all hover:border-white/25 hover:bg-white/[0.09] hover:text-paper"
            title="Open short link"
            aria-label="Open short link"
          >
            <ArrowUpRight className="size-4" />
          </a>
        </div>
      </header>

      <div className="px-5 py-5">
        {loading ? (
          <div
            className="h-[216px] animate-pulse rounded-xl bg-white/[0.03]"
            aria-busy="true"
            aria-label="Loading click chart"
          />
        ) : error ? (
          <p
            role="alert"
            className="rounded-xl border border-rose-400/30 bg-rose-500/10 px-4 py-3 text-[13px] text-rose-200"
          >
            {error}
          </p>
        ) : analytics ? (
          <ClickChart series={analytics.series} days={days} />
        ) : (
          <p className="py-10 text-center text-[13px] text-muted">
            No analytics for this link yet.
          </p>
        )}
      </div>
    </article>
  );
}

function Metric({ label, value }: { label: string; value: number }) {
  return (
    <div className="text-right">
      <p className="text-[10px] font-medium uppercase tracking-[0.14em] text-muted/60">
        {label}
      </p>
      <p className="text-lg font-semibold tracking-tight text-paper">{value}</p>
    </div>
  );
}

/* -------------------------------------------------------------------------- */
/* List                                                                        */
/* -------------------------------------------------------------------------- */

function LinkList({
  links,
  rows,
  selectedId,
  days,
  loading,
  onSelect,
}: {
  links: ShortenedLink[];
  rows: Record<number, LinkAnalytics>;
  selectedId: number | null;
  days: number;
  loading: boolean;
  onSelect: (id: number) => void;
}) {
  return (
    <section aria-labelledby="links-heading">
      <div className="flex items-baseline justify-between gap-4 border-b border-hairline pb-3">
        <h2 id="links-heading" className="text-[22px] font-semibold tracking-[-0.02em] text-paper">
          Your links
        </h2>
        <p className="text-sm text-muted">
          {links.length} link{links.length === 1 ? "" : "s"}
        </p>
      </div>

      <ul className="mt-4 space-y-2.5">
        {links.map((link) => {
          const analytics = rows[link.id];
          const active = link.id === selectedId;

          return (
            <li key={link.id}>
              <button
                type="button"
                onClick={() => onSelect(link.id)}
                aria-pressed={active}
                className={cn(
                  "flex w-full flex-col gap-3 rounded-2xl border px-4 py-4 text-left backdrop-blur-xl transition-all duration-300",
                  "hover:border-brand/35 hover:bg-white/[0.055]",
                  active
                    ? "border-brand/45 bg-brand/[0.08] shadow-[0_0_0_1px_rgba(145,71,255,0.28)]"
                    : "border-hairline bg-white/[0.03]",
                )}
              >
                <div className="flex flex-wrap items-center gap-x-3 gap-y-1">
                  <span className="truncate text-[15px] font-semibold tracking-tight text-paper">
                    {prettyShortUrl(link)}
                  </span>
                  <StatusBadge status={link.effectiveStatus} />
                  {link.customAlias && (
                    <span className="rounded-full bg-brand/15 px-2 py-0.5 text-[11px] font-medium text-brand-soft">
                      Custom alias
                    </span>
                  )}
                </div>

                <p
                  className="truncate text-[13px] text-muted"
                  title={link.destinationUrl}
                >
                  {link.destinationUrl}
                </p>

                <div className="flex flex-wrap items-center gap-x-6 gap-y-3">
                  <div className="min-w-[62px]">
                    <p className="text-[10px] font-medium uppercase tracking-[0.14em] text-muted/60">
                      Clicks
                    </p>
                    <p className="mt-0.5 text-sm font-medium text-paper">
                      {loading ? "—" : (analytics?.totalClicks ?? "—")}
                    </p>
                  </div>
                  <div className="min-w-[62px]">
                    <p className="text-[10px] font-medium uppercase tracking-[0.14em] text-muted/60">
                      Unique
                    </p>
                    <p className="mt-0.5 text-sm font-medium text-paper">
                      {loading ? "—" : (analytics?.uniqueClicks ?? "—")}
                    </p>
                  </div>
                  <div className="min-w-[62px]">
                    <p className="text-[10px] font-medium uppercase tracking-[0.14em] text-muted/60">
                      Created
                    </p>
                    <p className="mt-0.5 text-sm font-medium text-paper">
                      {relativeTime(link.createdAt)}
                    </p>
                  </div>

                  <div className="ml-auto hidden xl:block">
                    {loading || !analytics ? (
                      <span
                        aria-hidden="true"
                        className="block h-[34px] w-40 animate-pulse rounded-md bg-white/[0.05]"
                      />
                    ) : (
                      <ClickChart
                        series={analytics.series}
                        days={days}
                        compact
                      />
                    )}
                  </div>
                </div>
              </button>
            </li>
          );
        })}
      </ul>
    </section>
  );
}

function StatusBadge({ status }: { status?: string }) {
  if (!status) return null;

  const tone =
    status === "ACTIVE"
      ? "bg-brand/15 text-brand-soft"
      : status === "EXPIRED"
        ? "bg-amber-400/15 text-amber-200"
        : status === "DISABLED"
          ? "bg-white/[0.07] text-muted"
          : "bg-rose-400/15 text-rose-200";

  return (
    <span
      className={cn(
        "shrink-0 rounded-full px-2 py-0.5 text-[11px] font-medium",
        tone,
      )}
    >
      {status}
    </span>
  );
}

/* -------------------------------------------------------------------------- */
/* Advanced breakdowns (paid)                                                  */
/* -------------------------------------------------------------------------- */

const BREAKDOWNS: { key: keyof AdvancedAnalytics; label: string }[] = [
  { key: "countries", label: "Countries" },
  { key: "devices", label: "Devices" },
  { key: "operatingSystems", label: "Operating systems" },
  { key: "browsers", label: "Browsers" },
  { key: "referrers", label: "Referrers" },
];

function AdvancedSection({
  tier,
  days,
  advanced,
  error,
  onUpgrade,
}: {
  tier: string;
  days: number;
  advanced: AdvancedAnalytics | null;
  error: string | null;
  onUpgrade: () => void;
}) {
  const isPaid = tier === "PAID";

  if (!isPaid) {
    return (
      <section aria-labelledby="advanced-heading">
        <div className="rounded-2xl border border-brand/25 bg-brand/[0.05] p-6 backdrop-blur-xl">
          <div className="flex flex-wrap items-start justify-between gap-4">
            <div className="max-w-xl">
              <h2
                id="advanced-heading"
                className="flex items-center gap-2 text-[18px] font-semibold tracking-tight text-paper"
              >
                <Lock className="size-4 text-brand-soft" aria-hidden="true" />
                Advanced breakdowns
              </h2>
              <p className="mt-1.5 text-sm leading-relaxed text-muted">
                Country, device, operating system, browser and referrer
                breakdowns are a paid feature. The backend answers{" "}
                <code className="rounded bg-white/[0.08] px-1.5 py-0.5 text-[12px] text-paper/85">
                  403
                </code>{" "}
                for them on a free plan, so nothing is shown here until the plan
                changes.
              </p>
            </div>
            <Button variant="gradient" onClick={onUpgrade}>
              <Sparkles className="size-4" aria-hidden="true" />
              Choose your tier
            </Button>
          </div>

          <ul className="mt-5 grid gap-2 sm:grid-cols-2 lg:grid-cols-5">
            {BREAKDOWNS.map((entry) => (
              <li
                key={entry.key}
                className="rounded-xl border border-dashed border-hairline bg-white/[0.02] px-3 py-3 text-center text-[13px] text-muted/70"
              >
                {entry.label}
              </li>
            ))}
          </ul>
        </div>
      </section>
    );
  }

  return (
    <section aria-labelledby="advanced-heading">
      <div className="flex flex-wrap items-center justify-between gap-3 border-b border-hairline pb-3">
        <h2
          id="advanced-heading"
          className="text-[22px] font-semibold tracking-[-0.02em] text-paper"
        >
          Advanced breakdowns
        </h2>
        <p className="text-sm text-muted">Last {days} days</p>
      </div>

      {error && (
        <p
          role="alert"
          className="mt-4 rounded-xl border border-rose-400/30 bg-rose-500/10 px-4 py-3 text-[13px] text-rose-200"
        >
          {error}
        </p>
      )}

      {!error && !advanced && (
        <div className="mt-4 flex items-center gap-2 text-sm text-muted">
          <Loader2 className="size-4 animate-spin" aria-hidden="true" />
          Loading breakdowns…
        </div>
      )}

      {advanced && (
        <div className="mt-4 grid gap-3 sm:grid-cols-2 lg:grid-cols-5">
          {BREAKDOWNS.map((entry) => (
            <BreakdownCard
              key={entry.key}
              label={entry.label}
              entries={advanced[entry.key] as BreakdownEntry[]}
            />
          ))}
        </div>
      )}
    </section>
  );
}

function BreakdownCard({
  label,
  entries,
}: {
  label: string;
  entries: BreakdownEntry[];
}) {
  const peak = Math.max(1, ...entries.map((entry) => entry.clicks));

  return (
    <div className="rounded-2xl border border-hairline bg-white/[0.03] p-4 backdrop-blur-xl">
      <h3 className="text-[10px] font-medium uppercase tracking-[0.14em] text-muted/60">
        {label}
      </h3>

      {entries.length === 0 ? (
        <p className="mt-3 text-[13px] text-muted/70">No data yet</p>
      ) : (
        <ul className="mt-3 space-y-2">
          {entries.slice(0, 5).map((entry) => (
            <li key={entry.value}>
              <div className="flex items-baseline justify-between gap-2">
                <span className="truncate text-[13px] text-paper/85" title={entry.value}>
                  {entry.value}
                </span>
                <span className="shrink-0 text-[12px] text-muted">
                  {entry.clicks}
                </span>
              </div>
              <div className="mt-1 h-1 overflow-hidden rounded-full bg-white/[0.08]">
                <div
                  className="h-full rounded-full bg-gradient-to-r from-[#9147FF] to-[#C084FC]"
                  style={{ width: `${(entry.clicks / peak) * 100}%` }}
                />
              </div>
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}
