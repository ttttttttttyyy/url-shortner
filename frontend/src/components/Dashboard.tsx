"use client";

import MyLinks, { LinkActions } from "./MyLinks";
import { Failure, field } from "./Workspace";
import { useResource } from "@/lib/useResource";
import LinkOptions, { readOptions } from "./LinkOptions";
import * as React from "react";
import Image from "next/image";
import Link from "next/link";
import { AnimatePresence, motion } from "framer-motion";
import {
  ArrowUpRight,
  BadgeCheck,
  BarChart3,
  CalendarCheck,
  CalendarClock,
  Check,
  ChevronDown,
  Clock,
  Copy,
  LayoutGrid,
  Link2,
  Loader2,
  Lock,
  LogIn,
  LogOut,
  MousePointerClick,
  Plus,
  Search,
  Sparkles,
  TrendingUp,
  UserRound,
  Users,
} from "lucide-react";

import {
  ANALYTICS_RANGES,
  ApiError,
  copyToClipboard,
  fetchAdvancedAnalytics,
  loadOwnedLinks,
  loadAnalytics,
  formatDate,
  normalizeUrl,
  prettyShortUrl,
  relativeTime,
  shortenUrl,
  stripProtocol,
  type AdvancedAnalytics,
  type BreakdownEntry,
  type DailyClicks,
  type LinkAnalytics,
  type ShortenedLink,
  type UsageSummary,
  type UserProfile,
} from "@/services/api";
import { useAuth } from "@/components/AuthProvider";
import AccountPanel from "@/components/AccountPanel";
import ClickChart from "@/components/ClickChart";
import QrCodeDialog from "@/components/QrCodeDialog";
import { Button } from "@/components/ui/button";
import { cn } from "@/lib/utils";

/* Light-card tokens: the dashboard paints white cards over the purple
   waves artwork, echoing the reference layout. */
const LIGHT_CARD =
  "rounded-2xl border border-white/60 bg-gradient-to-br from-[#F8F2FF]/92 via-[#E9DCFA]/90 to-[#C8AFEA]/85 text-[#211232] shadow-[0_20px_50px_-20px_rgba(124,58,237,0.38),inset_0_1px_0_rgba(255,255,255,0.75)] backdrop-blur-xl backdrop-saturate-150 transition-all duration-300 hover:-translate-y-0.5 hover:shadow-[0_26px_60px_-18px_rgba(168,85,247,0.55),inset_0_1px_0_rgba(255,255,255,0.85)]";
const LIGHT_INPUT =
  "border-purple-300/40 bg-white/70 text-[#211232] placeholder:text-[#8a76ad] hover:border-purple-400/50 focus:border-brand/60 focus:bg-white/90 focus:ring-brand/25";
const SOFT_TEXT = "text-[#5b4779]";

type View = "links" | "overview" | "analytics" | "account";

/**
 * The dashboard: a sidebar workspace over the waves artwork — overview with
 * counts, a per-link click chart, top links, quick create, expiring links
 * and plan usage; plus analytics breakdowns and the account panel.
 *
 * Everything is read from the backend on mount — there is no local copy of
 * any row. The sign-in wall mirrors the "Track & Manage" gate: signed-out
 * visitors are asked to sign in instead of being shown an empty workspace.
 */
export default function Dashboard() {
  const { status, user, openAuth } = useAuth();

  return (
    <section id="dashboard" aria-labelledby="dashboard-heading" className="relative">
      {/* Waves artwork, fixed behind the workspace (and footer). */}
      <div aria-hidden="true" className="pointer-events-none fixed inset-0 z-0">
        <Image
          src="/images/dashboard-bg.jpg"
          alt=""
          fill
          priority
          sizes="100vw"
          className="object-cover object-center"
        />
        <div className="absolute inset-0 bg-[#0c0b1e]/45" />
        <div className="absolute inset-0 bg-gradient-to-b from-[#0c0b1e]/60 via-transparent to-[#0c0b1e]/70" />
      </div>

      <div className="relative z-10 mx-auto w-full max-w-[1220px] scroll-mt-24 px-4 pb-12 pt-28 sm:px-6">
        <h1 id="dashboard-heading" className="sr-only">
          Your dashboard
        </h1>

        {status === "loading" && <LoadingWall />}
        {status === "anonymous" && (
          <SignInWall onSignIn={() => openAuth("signin", "dashboard")} />
        )}
        {/* Keyed by account so switching users never flashes the previous
            account's rows while the new one loads. */}
        {status === "authenticated" && user && (
          <DashboardBody key={user.id} user={user} />
        )}
      </div>
    </section>
  );
}

/* -------------------------------------------------------------------------- */
/* Gates                                                                       */
/* -------------------------------------------------------------------------- */

function LoadingWall() {
  return (
    <div className="space-y-4" aria-busy="true" aria-label="Loading dashboard">
      <div className="h-20 animate-pulse rounded-[18px] bg-purple-300/35 backdrop-blur-xl" />
      <div className="grid gap-4 lg:grid-cols-[208px_minmax(0,1fr)]">
        <div className="hidden h-96 animate-pulse rounded-[22px] bg-white/40 lg:block" />
        <div className="space-y-4">
          <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
            {[0, 1, 2, 3].map((card) => (
              <div
                key={card}
                className="h-24 animate-pulse rounded-[18px] bg-purple-300/35 backdrop-blur-xl"
              />
            ))}
          </div>
          <div className="h-80 animate-pulse rounded-[18px] bg-purple-300/35 backdrop-blur-xl" />
        </div>
      </div>
    </div>
  );
}

function SignInWall({ onSignIn }: { onSignIn: () => void }) {
  return (
    <div className={`${LIGHT_CARD} mx-auto mt-6 max-w-xl p-10 text-center`}>
      <span className="mx-auto grid size-11 place-items-center rounded-xl bg-brand/15 text-brand">
        <BarChart3 className="size-5" aria-hidden="true" />
      </span>
      <p className="mt-4 text-sm font-medium">Your dashboard lives in your account</p>
      <p className={`mx-auto mt-1.5 max-w-md text-[13px] ${SOFT_TEXT}`}>
        Sign in to manage your links, view click activity and review your plan.
      </p>
      <Button variant="gradient" className="mt-5" onClick={onSignIn}>
        <LogIn className="size-4" aria-hidden="true" />
        Sign in to view your dashboard
      </Button>
    </div>
  );
}

/* -------------------------------------------------------------------------- */
/* Helpers                                                                     */
/* -------------------------------------------------------------------------- */

function initialsOf(user: UserProfile): string {
  const source = user.displayName?.trim() || user.email;
  const parts = source.split(/[\s@]+/).filter(Boolean);
  return ((parts[0]?.[0] ?? "?") + (parts[1]?.[0] ?? "")).toUpperCase();
}

function firstNameOf(user: UserProfile): string {
  return user.displayName?.trim().split(/\s+/)[0] || "there";
}

interface TimeLeft {
  label: string;
  /** Under 48h — worth shouting about. */
  urgent: boolean;
  /** Within 7 days. */
  soon: boolean;
  expiresAt: string | null;
}

/** Human "time left" for a link's expiry, from its real `expiresAt`. */
function timeLeft(link: ShortenedLink, now: number): TimeLeft {
  const expiresAt = link.expiresAt ?? null;
  if (!expiresAt) return { label: "Never expires", urgent: false, soon: false, expiresAt };
  const at = new Date(expiresAt).getTime();
  if (Number.isNaN(at)) return { label: "Never expires", urgent: false, soon: false, expiresAt };
  const diff = at - now;
  if (diff <= 0) return { label: "Expired", urgent: true, soon: false, expiresAt };
  const minutes = Math.floor(diff / 60_000);
  const hours = Math.floor(diff / 3_600_000);
  const days = Math.floor(diff / 86_400_000);
  const label =
    days >= 1
      ? `${days}d left`
      : hours >= 1
        ? `${hours}h left`
        : `${Math.max(1, minutes)}m left`;
  return { label, urgent: diff < 48 * 3_600_000, soon: diff < 7 * 86_400_000, expiresAt };
}

/* -------------------------------------------------------------------------- */
/* Body                                                                        */
/* -------------------------------------------------------------------------- */

function DashboardBody({ user }: { user: UserProfile }) {
  const { openUpgrade, signOut, plan, planError, reloadPlan } = useAuth();

  const [view, setView] = React.useState<View>("overview");
  // Analytics cards below stay hidden until the teaser card is clicked.
  const [showAnalytics, setShowAnalytics] = React.useState(false);
  const [days, setDays] = React.useState<number>(30);
  const [selectedId, setSelectedId] = React.useState<number | null>(null);
  const [notice, setNotice] = React.useState("");
  const [formVersion, setFormVersion] = React.useState(0);
  const account = useResource(view === "overview" || view === "analytics" ? loadOwnedLinks : null);
  const links = React.useMemo(() => account.data?.items ?? [], [account.data]);
  // The list summary's maxLinks is always the free limit in LinkServiceImpl.
  const summary = account.data && plan ? { ...account.data.summary, maxLinks: plan.entitlements.maxLinks } : null;
  const selected = links.find((link) => link.id === selectedId) ?? links[0];
  const individual = view === "analytics" ? selected : undefined;
  const readRows = React.useCallback((signal: AbortSignal) =>
    loadAnalytics(individual ? [individual] : links, days, signal),
    [individual, links, days]);
  const analytics = useResource(links.length ? readRows : null);
  const rows = React.useMemo(() => analytics.data?.rows ?? {}, [analytics.data]);
  const analyticsLoading = analytics.loading;
  const rowsError = analytics.error || analytics.data?.failure || null;
  const readAdvanced = React.useCallback(() => fetchAdvancedAnalytics(selected.id, days), [selected, days]);
  const advanced = useResource(view === "analytics" && selected && plan?.entitlements.advancedAnalytics ? readAdvanced : null);

  // Tick so "time left" labels stay honest while the page sits open.
  const [now, setNow] = React.useState(() => Date.now());
  React.useEffect(() => {
    const timer = window.setInterval(() => setNow(Date.now()), 30_000);
    return () => window.clearInterval(timer);
  }, []);

  const totals = React.useMemo(() => ({
    clicks: Object.values(rows).reduce((sum, row) => sum + row.totalClicks, 0),
    covered: Object.keys(rows).length,
  }), [rows]);

  const topLinks = React.useMemo(
    () =>
      [...links]
        .filter((link) => rows[link.id])
        .map((link) => ({ link, clicks: rows[link.id].totalClicks }))
        .sort((a, b) => b.clicks - a.clicks)
        .slice(0, 5),
    [links, rows],
  );

  const expiringSoon = React.useMemo(
    () =>
      links
        .filter((link) => {
          const at = link.expiresAt ? new Date(link.expiresAt).getTime() : NaN;
          return link.status === "ACTIVE" && at > now;
        })
        .sort(
          (a, b) =>
            new Date(a.expiresAt as string).getTime() -
            new Date(b.expiresAt as string).getTime(),
        ),
    [links, now],
  );

  const expiringThisWeek = expiringSoon.filter(
    (link) => timeLeft(link, now).soon,
  ).length;

  // All links' daily clicks summed per day — the trend chart's series.
  const trendSeries = React.useMemo<Pick<DailyClicks, 'clicks' | 'day'>[]>(() => {
    const byDay = new Map<string, Pick<DailyClicks, "day" | "clicks">>();
    for (const analytics of Object.values(rows)) {
      for (const point of analytics.series) {
        const current = byDay.get(point.day);
        if (current) {
          current.clicks += point.clicks;
        } else {
          byDay.set(point.day, { day: point.day, clicks: point.clicks });
        }
      }
    }
    return [...byDay.values()].sort((a, b) => a.day.localeCompare(b.day));
  }, [rows]);

  const scrollToId = (id: string) =>
    window.setTimeout(
      () =>
        document
          .getElementById(id)
          ?.scrollIntoView({ behavior: "smooth", block: "start" }),
      60,
    );

  const handleCreated = (link: ShortenedLink) => {
    setNotice("");
    setView("overview");
    setSelectedId(link.id);
    account.reload();
  };

  const viewAnalytics = (id: number) => {
    setSelectedId(id);
    setView("analytics");
    scrollToId("link-analytics");
  };
  const changed = (message: string) => {
    setFormVersion((n) => n + 1);
    setNotice(message);
    account.reload();
  };

  return (
    <div className="grid gap-4 lg:grid-cols-[208px_minmax(0,1fr)]">
      <Sidebar
        user={user}
        view={view}
        onNavigate={setView}
        summary={summary}
        onUpgrade={() => openUpgrade("plan")}
        onSignOut={() => void signOut()}
      />

      <div className="min-w-0 space-y-4">
        <WelcomeBar
          user={user}
          onCreate={() => {
            setView("overview");
            scrollToId("create-link");
          }}
          onUpgrade={() => openUpgrade("plan")}
        />

        <MobileNav view={view} onNavigate={setView} />
        {user.role === "ADMIN" && <Link href="/admin" className="block rounded-xl bg-[#262354] p-3 text-center text-sm text-white lg:hidden">Administration</Link>}
        {planError && <Failure error={planError} retry={reloadPlan} />}
        {account.error && <Failure error={account.error} retry={account.reload} />}
        {view === "links" && <MyLinks onChange={() => setNotice("")} onAnalytics={viewAnalytics} />}
        {view === "overview" && notice && <p role="status" className={cn(LIGHT_CARD, "p-3 text-sm")}>{notice}</p>}
        {view === "overview" && rowsError && (
          <Failure error={`Partial analytics: ${totals.covered} of ${links.length} links. Trends and ranking include available links only. ${rowsError}`} retry={analytics.reload} />
        )}

        {view === "overview" && (
          <>
            {/* Wide create panel right at the top of the workspace. */}
            <CreateLinkCard key={formVersion} onCreated={handleCreated} />

            {account.loading ? <LoadingWall /> : account.error ? null : links.length === 0 ? (
              <div className="mx-auto w-full max-w-3xl">
                <EmptyWorkspace />
              </div>
            ) : (
              <>
                {/* Links first, analytics below — your links are the product.
                    Split in half: list on the left, the 4 info cards on the right. */}
                <div className="grid items-stretch gap-4 xl:grid-cols-2">
                  <div className="relative min-w-0">
                    <LinkList
                      links={links}
                      rows={rows}
                      selectedId={selected?.id ?? null}
                      days={days}
                      loading={analyticsLoading}
                      onChange={changed}
                      onAnalytics={viewAnalytics}
                      onSelect={(id) => {
                        setSelectedId(id);
                        setShowAnalytics(true);
                        scrollToId("chart-card");
                      }}
                    />
                  </div>
                  {account.data && (
                    <StatCards
                      summary={account.data.summary}
                      days={days}
                      totals={totals}
                      series={trendSeries}
                      loading={analyticsLoading}
                      expiringThisWeek={expiringThisWeek}
                      analyticsOpen={showAnalytics}
                      onToggleAnalytics={() => {
                        const next = !showAnalytics;
                        setShowAnalytics(next);
                        if (next) scrollToId("analytics-section");
                      }}
                      selectedLabel={
                        selected ? prettyShortUrl(selected) : null
                      }
                    />
                  )}
                </div>

                <AnimatePresence initial={false}>
                  {showAnalytics && (
                    <motion.div
                      key="analytics"
                      id="analytics-section"
                      initial={{ opacity: 0, height: 0, y: 8 }}
                      animate={{ opacity: 1, height: "auto", y: 0 }}
                      exit={{ opacity: 0, height: 0, y: 8 }}
                      transition={{ duration: 0.32, ease: [0.22, 1, 0.36, 1] }}
                      className="scroll-mt-28 space-y-4 overflow-hidden"
                    >
                {selected && (
                  <SelectedLinkStrip
                    link={selected}
                    analytics={rows[selected.id]}
                    days={days}
                    loading={analyticsLoading}
                    now={now}
                  />
                )}

                <div className="grid gap-4 xl:grid-cols-[minmax(0,1fr)_320px]">
                  <ChartCard
                    link={selected}
                    analytics={selected ? rows[selected.id] : undefined}
                    days={days}
                    loading={analyticsLoading}
                    error={selected && rows[selected.id] ? null : rowsError}
                    now={now}
                    rangePicker={<RangePicker value={days} onChange={setDays} />}
                  />
                  <TopLinks
                    entries={topLinks}
                    totalClicks={totals.clicks}
                    loading={analyticsLoading}
                    selectedId={selected?.id ?? null}
                    onSelect={(id) => {
                      setSelectedId(id);
                      scrollToId("chart-card");
                    }}
                  />
                </div>
                <div className="grid gap-4 md:grid-cols-2">
                  <ExpiringSoonCard links={expiringSoon} now={now} />
                  <PlanUsageCard
                    user={user}
                    summary={summary}
                    onUpgrade={() => openUpgrade("plan")}
                  />
                </div>
                    </motion.div>
                  )}
                </AnimatePresence>
              </>
            )}
          </>
        )}

        {view === "analytics" && !account.error && (
          account.loading ? <LoadingWall /> : !selected ? <EmptyWorkspace /> : (
            <section id="link-analytics" className="scroll-mt-28 space-y-4">
              <div className={cn(LIGHT_CARD, "flex flex-wrap items-center justify-between gap-3 p-4")}>
                <select aria-label="Link for analytics" className={cn(field, "max-w-full flex-1")} value={selected.id}
                  onChange={(event) => setSelectedId(Number(event.target.value))}>
                  {links.map((link) => <option key={link.id} value={link.id}>{prettyShortUrl(link)}</option>)}
                </select>
                <RangePicker value={days} onChange={setDays} />
              </div>
              <ChartCard link={selected} analytics={rows[selected.id]} days={days} loading={analyticsLoading}
                error={rowsError} now={now} rangePicker={null} />
              {rowsError && <Button onClick={analytics.reload}>Retry analytics</Button>}
              {plan && <AdvancedSection
                allowed={plan.entitlements.advancedAnalytics}
                days={days}
                advanced={advanced.data ?? null}
                error={advanced.error ?? null}
                linkLabel={prettyShortUrl(selected)}
                onUpgrade={() => openUpgrade("analytics")}
              />}
              {advanced.error && <Button onClick={advanced.reload}>Retry breakdowns</Button>}
            </section>
          )
        )}

        {view === "account" && <AccountPanel user={user} />}
      </div>
    </div>
  );
}

/* -------------------------------------------------------------------------- */
/* Sidebar + welcome bar                                                       */
/* -------------------------------------------------------------------------- */

const NAV_ITEMS: { key: View; label: string; icon: React.ComponentType<{ className?: string }> }[] = [
  { key: "overview", label: "Dashboard", icon: LayoutGrid },
  { key: "links", label: "My Links", icon: Link2 },
  { key: "analytics", label: "Analytics", icon: BarChart3 },
  { key: "account", label: "Account", icon: UserRound },
];

function Sidebar({
  user,
  view,
  onNavigate,
  summary,
  onUpgrade,
  onSignOut,
}: {
  user: UserProfile;
  view: View;
  onNavigate: (view: View) => void;
  summary: UsageSummary | null;
  onUpgrade: () => void;
  onSignOut: () => void;
}) {
  const usedPct = summary
    ? Math.min(100, (summary.totalLinks / Math.max(1, summary.maxLinks)) * 100)
    : 0;

  return (
    <aside className="hidden h-full rounded-2xl bg-gradient-to-b from-[#262354] via-[#1d1b45] to-[#171233] p-3.5 text-white shadow-[0_24px_55px_-20px_rgba(10,6,35,0.65)] lg:flex lg:flex-col">
      <div className="flex items-center gap-2.5 px-1.5 pb-4">
        <span className="grid size-9 place-items-center rounded-xl bg-gradient-to-br from-brand to-glow text-white shadow-[0_10px_24px_-8px_rgba(145,71,255,0.9)]">
          <Link2 className="size-4" aria-hidden="true" />
        </span>
        <span className="text-[15px] font-semibold tracking-tight">Shortly</span>
        <span className="ml-auto rounded-full bg-white/10 px-2 py-0.5 text-[10px] font-semibold uppercase tracking-wider text-white/70">
          {user.planTier}
        </span>
      </div>

      <nav aria-label="Dashboard" className="space-y-1">
        {NAV_ITEMS.map((item) => {
          const active = view === item.key;
          const Icon = item.icon;
          return (
            <button
              key={item.key}
              type="button"
              onClick={() => onNavigate(item.key)}
              aria-current={active ? "page" : undefined}
              className={cn(
                "flex w-full items-center gap-3 rounded-xl px-3 py-2 text-left text-[13px] font-medium transition-all",
                active
                  ? "bg-gradient-to-r from-brand to-[#a855f7] text-white shadow-[0_12px_28px_-10px_rgba(145,71,255,0.9)]"
                  : "text-white/65 hover:bg-white/[0.06] hover:text-white",
              )}
            >
              <Icon className="size-4 shrink-0" />
              {item.label}
            </button>
          );
        })}
        {user.role === "ADMIN" && <Link href="/admin" className="block rounded-xl px-3 py-2 text-sm text-white/80 hover:bg-white/10">Administration ↗</Link>}
      </nav>

      {summary && (
        <div className="mt-6 rounded-2xl border border-white/10 bg-white/[0.04] p-3.5">
          <p className="text-[11px] font-medium uppercase tracking-[0.12em] text-white/50">
            Links used
          </p>
          <p className="mt-1 text-sm font-semibold">
            {summary.totalLinks}
            <span className="text-white/50"> / {summary.maxLinks < 0 ? "Unlimited" : summary.maxLinks}</span>
          </p>
          {summary.maxLinks > 0 && <div
            role="progressbar"
            aria-valuemin={0}
            aria-valuemax={summary.maxLinks}
            aria-valuenow={summary.totalLinks}
            aria-label={`${summary.totalLinks} of ${summary.maxLinks} links used`}
            className="mt-2 h-1.5 overflow-hidden rounded-full bg-white/10"
          >
            <div
              className="h-full rounded-full bg-gradient-to-r from-brand to-glow transition-[width] duration-500"
              style={{ width: `${usedPct}%` }}
            />
          </div>}
          {user.planTier !== "PAID" && (
            <button
              type="button"
              onClick={onUpgrade}
              className="mt-3 inline-flex w-full items-center justify-center gap-1.5 rounded-lg bg-gradient-to-r from-[#9147ff] to-[#d946ef] px-3 py-2 text-[12px] font-medium text-white shadow-[0_10px_22px_-8px_rgba(217,70,239,0.7)] transition-all hover:-translate-y-0.5 hover:opacity-90"
            >
              <Sparkles className="size-3.5" aria-hidden="true" />
              Upgrade plan
            </button>
          )}
        </div>
      )}

      <div className="mt-auto flex items-center gap-2.5 border-t border-white/10 px-1.5 pt-4">
        <span className="grid size-9 shrink-0 place-items-center rounded-full bg-gradient-to-br from-brand-soft to-glow text-[12px] font-bold text-white">
          {initialsOf(user)}
        </span>
        <span className="min-w-0 flex-1">
          <span className="block truncate text-[13px] font-medium">
            {user.displayName?.trim() || "Your account"}
          </span>
          <span className="block truncate text-[11px] text-white/50">{user.email}</span>
        </span>
        <button
          type="button"
          onClick={onSignOut}
          aria-label="Sign out"
          title="Sign out"
          className="grid size-8 shrink-0 place-items-center rounded-lg text-white/60 transition-colors hover:bg-white/10 hover:text-white"
        >
          <LogOut className="size-4" aria-hidden="true" />
        </button>
      </div>
    </aside>
  );
}

function MobileNav({
  view,
  onNavigate,
}: {
  view: View;
  onNavigate: (view: View) => void;
}) {
  return (
    <nav aria-label="Dashboard" className="grid grid-cols-2 gap-2 sm:grid-cols-4 lg:hidden">
      {NAV_ITEMS.map((item) => {
        const active = view === item.key;
        const Icon = item.icon;
        return (
          <button
            key={item.key}
            type="button"
            onClick={() => onNavigate(item.key)}
            aria-current={active ? "page" : undefined}
            className={cn(
              "flex flex-1 items-center justify-center gap-2 rounded-xl border px-3 py-2.5 text-[13px] font-medium backdrop-blur-xl transition-all",
              active
                ? "border-brand/60 bg-brand text-white shadow-[0_12px_28px_-10px_rgba(145,71,255,0.9)]"
                : "border-white/15 bg-[#1d1b45] text-white/70 hover:text-white",
            )}
          >
            <Icon className="size-4" aria-hidden="true" />
            {item.label}
          </button>
        );
      })}
    </nav>
  );
}

function WelcomeBar({
  user,
  onCreate,
  onUpgrade,
}: {
  user: UserProfile;
  onCreate: () => void;
  onUpgrade: () => void;
}) {
  return (
    <header className={`${LIGHT_CARD} flex flex-wrap items-center gap-3 px-4 py-3`}>
      <span className="grid size-10 shrink-0 place-items-center rounded-full bg-gradient-to-br from-brand-soft to-glow text-[13px] font-bold text-white shadow-[0_12px_26px_-10px_rgba(145,71,255,0.8)]">
        {initialsOf(user)}
      </span>
      <div className="min-w-0 flex-1">
        <p className="truncate text-[16px] font-semibold tracking-tight">
          Welcome back, <span className="text-brand">{firstNameOf(user)}</span>!
        </p>
        <p className={`truncate text-[13px] ${SOFT_TEXT}`}>{user.email}</p>
      </div>

      <span
        className={cn(
          "hidden rounded-full border px-2.5 py-1 text-[11px] font-semibold uppercase tracking-wide sm:inline-block",
          user.planTier === "PAID"
            ? "border-emerald-200 bg-emerald-50 text-emerald-700"
            : "border-ink/10 bg-ink/[0.04] text-[#5b4779]",
        )}
      >
        {user.planTier} plan
      </span>

      {user.planTier !== "PAID" && (
        <Button
          variant="outline"
          onClick={onUpgrade}
          className="hidden border-purple-300/60 bg-gradient-to-r from-[#9147ff]/20 to-[#d946ef]/20 text-[#6d28d9] shadow-[0_8px_20px_-10px_rgba(168,85,247,0.55)] backdrop-blur-sm transition-all hover:-translate-y-0.5 hover:bg-purple-100/40 hover:from-[#9147ff]/30 hover:to-[#d946ef]/30 hover:text-[#581c87] sm:inline-flex"
        >
          <Sparkles className="size-4 text-brand" aria-hidden="true" />
          Upgrade
        </Button>
      )}
      <Button variant="gradient" onClick={onCreate}>
        <Plus className="size-4" aria-hidden="true" />
        <span className="hidden sm:inline">New link</span>
        <span className="sm:hidden">New</span>
      </Button>
    </header>
  );
}

/* -------------------------------------------------------------------------- */
/* Stat cards                                                                  */
/* -------------------------------------------------------------------------- */

function StatCards({
  summary,
  days,
  totals,
  series,
  loading,
  expiringThisWeek,
  analyticsOpen,
  onToggleAnalytics,
  selectedLabel,
}: {
  summary: UsageSummary;
  days: number;
  totals: { clicks: number; covered: number };
  series: Pick<DailyClicks, 'day' | 'clicks'>[];
  loading: boolean;
  expiringThisWeek: number;
  analyticsOpen: boolean;
  onToggleAnalytics: () => void;
  selectedLabel: string | null;
}) {
  const stats: {
    label: string;
    value: string;
    icon: React.ComponentType<{ className?: string }>;
    tile: string;
    trend?: boolean;
  }[] = [
    {
      label: "Active links",
      value: summary.activeLinks.toLocaleString(),
      icon: Link2,
      tile: "bg-gradient-to-br from-[#9147ff] to-[#d946ef] text-white shadow-[0_10px_22px_-8px_rgba(217,70,239,0.7)]",
      trend: true,
    },
    {
      label: "Expiring in 7 days",
      value: expiringThisWeek.toLocaleString(),
      icon: Clock,
      tile: "bg-gradient-to-br from-[#c026d3] to-[#e879f9] text-white shadow-[0_10px_22px_-8px_rgba(217,70,239,0.65)]",
    },
  ];

  return (
    <div className="flex flex-col gap-3">
      <div className="grid grid-cols-2 gap-3">
      {stats.map((stat) => {
        const Icon = stat.icon;
        return (
          <div key={stat.label} className={cn(LIGHT_CARD, "flex items-center gap-3 px-4 py-3.5")}>
            <span className={cn("grid size-10 shrink-0 place-items-center rounded-xl", stat.tile)}>
              <Icon className="size-[18px]" aria-hidden="true" />
            </span>
            <div className="min-w-0">
              <p className="text-[12px] text-[#66507f]">{stat.label}</p>
              <p className="mt-0.5 flex items-center gap-1.5 text-[22px] font-bold leading-tight tracking-tight text-[#211232]">
                {stat.value}
                {stat.trend && (
                  <TrendingUp className="size-4 text-emerald-500" aria-hidden="true" />
                )}
              </p>
            </div>
          </div>
        );
      })}
      </div>

      {/* All-links trend fills the column under the info cards. */}
      <div className={cn(LIGHT_CARD, "p-4")}>
        <div className="flex items-start justify-between gap-3">
          <div>
            <p className="text-[13px] font-semibold text-[#211232]">Clicks trend</p>
            <p className="mt-0.5 text-[11px] text-[#66507f]">
              {totals.covered === summary.totalLinks ? "All links" : "Available links"} · last {days} days
            </p>
          </div>
          <div className="flex shrink-0 items-start gap-4 text-right">
            <div>
              <p className="text-[10px] font-medium uppercase tracking-[0.12em] text-[#66507f]">
                Visits
              </p>
              <p className="text-[17px] font-bold leading-tight text-[#211232]">
                {loading || !totals.covered ? "—" : totals.clicks.toLocaleString()}
              </p>
            </div>
            <div>
              <p className="text-[10px] font-medium uppercase tracking-[0.12em] text-[#66507f]">
                Links
              </p>
              <p className="text-[17px] font-bold leading-tight text-[#211232]">
                {loading ? "—" : `${totals.covered}/${summary.totalLinks}`}
              </p>
            </div>
          </div>
        </div>

        {loading ? (
          <div className="mt-3 h-[132px] animate-pulse rounded-xl bg-purple-300/25" />
        ) : (
          <div className="mt-3 [&_svg]:h-[132px] [&_svg]:w-full">
            <ClickChart series={series} days={days} tone="light" />
          </div>
        )}
      </div>

      {/* Click to reveal/hide the analytics cards further below. */}
      <button
        type="button"
        onClick={onToggleAnalytics}
        aria-expanded={analyticsOpen}
        className="group flex w-full items-center gap-3 rounded-2xl border border-dashed border-purple-400/60 bg-white/45 px-4 py-3.5 text-left backdrop-blur-sm transition-all duration-300 hover:-translate-y-0.5 hover:border-brand/70 hover:bg-white/70 hover:shadow-[0_16px_36px_-16px_rgba(168,85,247,0.55)]"
      >
        <span className="grid size-10 shrink-0 place-items-center rounded-xl bg-gradient-to-br from-[#9147ff] to-[#d946ef] text-white shadow-[0_10px_22px_-8px_rgba(217,70,239,0.65)]">
          <BarChart3 className="size-5" aria-hidden="true" />
        </span>
        <span className="min-w-0 flex-1">
          <span className="block text-[14px] font-semibold text-[#211232]">
            {analyticsOpen ? "Hide analytics" : "Show analytics"}
          </span>
          <span className="block truncate text-[12px] text-[#66507f]">
            {selectedLabel
              ? `Stats, chart & more for ${selectedLabel}`
              : "Stats, chart & more for your links"}
          </span>
        </span>
        <ChevronDown
          className={cn(
            "size-5 shrink-0 text-[#7c3aed] transition-transform duration-300",
            analyticsOpen && "rotate-180",
          )}
          aria-hidden="true"
        />
      </button>
    </div>
  );
}

/* -------------------------------------------------------------------------- */
/* Chart + top links                                                           */
/* -------------------------------------------------------------------------- */

function ChartCard({
  link,
  analytics,
  days,
  loading,
  error,
  now,
  rangePicker,
}: {
  link: ShortenedLink | null;
  analytics: LinkAnalytics | undefined;
  days: number;
  loading: boolean;
  error: string | null;
  now: number;
  rangePicker: React.ReactNode;
}) {
  if (!link) return null;
  const left = timeLeft(link, now);

  return (
    <article id="chart-card" className={cn(LIGHT_CARD, "h-full scroll-mt-28 overflow-hidden")}>
      <header className="flex flex-wrap items-start justify-between gap-3 border-b border-ink/[0.07] px-4 py-3.5">
        <div className="min-w-0">
          <div className="flex flex-wrap items-center gap-x-3 gap-y-1">
            <a
              href={link.shortUrl}
              target="_blank"
              rel="noopener noreferrer"
              className="truncate text-[16px] font-semibold tracking-tight transition-colors hover:text-brand"
            >
              {prettyShortUrl(link)}
            </a>
            <StatusBadge status={link.effectiveStatus} />
          </div>
          <p className={`mt-1 truncate text-[13px] ${SOFT_TEXT}`} title={link.destinationUrl}>
            {link.destinationUrl}
          </p>
          <p className="mt-1.5 flex flex-wrap items-center gap-x-3 text-[12px] text-[#5b4779]">
            <span className="inline-flex items-center gap-1">
              <CalendarClock className="size-3.5" aria-hidden="true" />
              Created {relativeTime(link.createdAt)}
            </span>
            <span
              className={cn(
                "inline-flex items-center gap-1 font-medium",
                left.urgent && left.expiresAt ? "text-rose-600" : left.soon ? "text-amber-600" : "text-[#5b4779]",
              )}
              title={left.expiresAt ?? undefined}
            >
              <Clock className="size-3.5" aria-hidden="true" />
              {left.label}
            </span>
          </p>
        </div>

        <div className="flex shrink-0 flex-wrap items-center gap-4">
          {analytics && (
            <>
              <Metric label="Clicks" value={analytics.totalClicks} />
              <Metric label="Unique" value={analytics.uniqueClicks} />
            </>
          )}
          {rangePicker}
          <a
            href={link.shortUrl}
            target="_blank"
            rel="noopener noreferrer"
            className="grid size-9 place-items-center rounded-lg border border-purple-300/60 bg-white/50 text-[#7c3aed] backdrop-blur-sm transition-all hover:border-brand/60 hover:bg-white/75 hover:text-brand"
            title="Open short link"
            aria-label="Open short link"
          >
            <ArrowUpRight className="size-4" aria-hidden="true" />
          </a>
        </div>
      </header>

      <div className="px-4 py-4">
        {loading ? (
          <div
            className="h-[216px] animate-pulse rounded-xl bg-ink/[0.04]"
            aria-busy="true"
            aria-label="Loading click chart"
          />
        ) : error ? (
          <p
            role="alert"
            className="rounded-xl border border-rose-200 bg-rose-50 px-4 py-3 text-[13px] text-rose-700"
          >
            {error}
          </p>
        ) : analytics && analytics.totalClicks === 0 ? (
          <div className="grid h-[168px] place-items-center text-center">
            <div>
              <span className="mx-auto grid size-11 place-items-center rounded-2xl bg-gradient-to-br from-[#8b5cf6] to-[#d946ef] text-white shadow-[0_12px_26px_-10px_rgba(217,70,239,0.65)]">
                <MousePointerClick className="size-5" aria-hidden="true" />
              </span>
              <p className="mt-3 text-[14px] font-medium text-[#211232]">
                No clicks in the last {days} days
              </p>
              <p className={`mt-1 text-[12px] ${SOFT_TEXT}`}>
                Share your link — visits will chart here straight away.
              </p>
            </div>
          </div>
        ) : analytics ? (
          <ClickChart series={analytics.series} days={days} tone="light" />
        ) : (
          <p className={`py-10 text-center text-[13px] ${SOFT_TEXT}`}>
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
      <p className="text-[10px] font-medium uppercase tracking-[0.14em] text-[#66507f]">{label}</p>
      <p className="text-lg font-semibold tracking-tight">{value.toLocaleString()}</p>
    </div>
  );
}

function TopLinks({
  entries,
  totalClicks,
  loading,
  selectedId,
  onSelect,
}: {
  entries: { link: ShortenedLink; clicks: number }[];
  totalClicks: number;
  loading: boolean;
  selectedId: number | null;
  onSelect: (id: number) => void;
}) {
  const peak = Math.max(1, ...entries.map((entry) => entry.clicks));

  return (
    <section aria-labelledby="top-links-heading" className={cn(LIGHT_CARD, "flex h-full flex-col p-4")}>
      <div className="flex items-baseline justify-between gap-3">
        <h2 id="top-links-heading" className="text-[16px] font-semibold tracking-tight">
          Top links
        </h2>
        <span className={`text-[12px] ${SOFT_TEXT}`}>
          {loading ? "last window" : `by clicks · last window`}
        </span>
      </div>

      {entries.length === 0 ? (
        <p className={`mt-4 text-[13px] ${SOFT_TEXT}`}>{loading ? "Loading…" : "Ranking unavailable."}</p>
      ) : (
        <ul className="mt-4 space-y-2">
          {entries.map(({ link, clicks }) => {
            const share = totalClicks > 0 ? Math.round((clicks / totalClicks) * 100) : 0;
            const active = link.id === selectedId;
            return (
              <li key={link.id}>
                <button
                  type="button"
                  onClick={() => onSelect(link.id)}
                  aria-pressed={active}
                  className={cn(
                    "w-full rounded-2xl border px-3.5 py-3 text-left transition-all",
                    active
                      ? "border-brand/40 bg-brand/[0.06] shadow-[0_0_0_1px_rgba(145,71,255,0.25)]"
                      : "border-ink/[0.07] bg-white/55 backdrop-blur-sm hover:border-brand/30 hover:bg-white/75",
                  )}
                >
                  <span className="flex items-center gap-2.5">
                    <span className="grid size-7 shrink-0 place-items-center rounded-lg bg-gradient-to-br from-[#9147ff] to-[#d946ef] text-white">
                      <TrendingUp className="size-3.5" aria-hidden="true" />
                    </span>
                    <span className="min-w-0 flex-1 truncate text-[13px] font-medium">
                      {prettyShortUrl(link)}
                    </span>
                    <span className="shrink-0 text-[13px] font-semibold tabular-nums">
                      {loading ? "—" : clicks.toLocaleString()}
                    </span>
                  </span>
                  <span className="mt-2 flex items-center gap-2">
                    <span className="h-1 flex-1 overflow-hidden rounded-full bg-ink/[0.07]">
                      <span
                        className="block h-full rounded-full bg-gradient-to-r from-brand to-glow transition-[width] duration-500"
                        style={{ width: `${(clicks / peak) * 100}%` }}
                      />
                    </span>
                    <span className={`w-8 shrink-0 text-right text-[11px] tabular-nums ${SOFT_TEXT}`}>
                      {loading ? "" : `${share}%`}
                    </span>
                  </span>
                </button>
              </li>
            );
          })}
        </ul>
      )}
    </section>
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
      className="flex items-center gap-1 rounded-xl border border-ink/10 bg-ink/[0.04] p-1"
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
                : "text-[#5b4779] hover:bg-white/70 hover:text-ink",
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
/* Create a link                                                               */
/* -------------------------------------------------------------------------- */

function CreateLinkCard({ onCreated }: { onCreated: (link: ShortenedLink) => void }) {
  const { openUpgrade } = useAuth();
  const [url, setUrl] = React.useState("");
  const [phase, setPhase] = React.useState<"idle" | "loading" | "success">("idle");
  const [error, setError] = React.useState<string | null>(null);
  const [result, setResult] = React.useState<ShortenedLink | null>(null);
  const [copied, setCopied] = React.useState(false);
  const [copyFailed, setCopyFailed] = React.useState(false);

  const reset = () => {
    setCopyFailed(false);
    setCopied(false);
    setResult(null);
    setPhase("idle");
    setUrl("");
    setError(null);
  };

  const handleCopy = async () => {
    if (!result) return;
    const ok = await copyToClipboard(result.shortUrl);
    setCopyFailed(!ok);
    if (ok) {
      setCopied(true);
      window.setTimeout(() => setCopied(false), 1800);
    }
  };

  const handleSubmit = async (event: React.FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    if (phase === "loading") return;

    const normalized = normalizeUrl(url);
    if (!normalized) {
      setError(
        url.trim() === ""
          ? "Paste a URL to shorten."
          : "That doesn't look like a valid URL. Include http:// or https://.",
      );
      return;
    }

    setError(null);
    setPhase("loading");
    try {
      const link = await shortenUrl({
        url: normalized,
        ...readOptions(event.currentTarget),
      });
      setResult(link);
      setPhase("success");
      onCreated(link);
    } catch (cause) {
      setPhase("idle");
      if (cause instanceof ApiError && cause.code === "PLAN_REQUIRED") openUpgrade("plan");
      setError(cause instanceof ApiError ? cause.message : "Could not shorten the link.");
    }
  };

  return (
    <section
      id="create-link"
      aria-labelledby="create-heading"
      className={cn(LIGHT_CARD, "scroll-mt-28 p-4 sm:p-5")}
    >
      <div className="flex items-center gap-3">
        <span className="grid size-10 shrink-0 place-items-center rounded-xl bg-gradient-to-br from-[#8b5cf6] to-[#c084fc] text-white shadow-[0_10px_22px_-8px_rgba(168,85,247,0.65)]">
          <Plus className="size-5" aria-hidden="true" />
        </span>
        <div>
          <h2 id="create-heading" className="text-[16px] font-semibold tracking-tight">
            Create a link
          </h2>
          <p className={`text-[12px] ${SOFT_TEXT}`}>Shorten a URL — it lands in your list instantly.</p>
        </div>
      </div>

      {phase === "success" && result ? (
        <div className="mt-4 flex flex-col gap-4 rounded-2xl border border-emerald-300/60 bg-emerald-50/70 p-4 backdrop-blur-sm lg:flex-row lg:items-center">
          <div className="min-w-0 flex-1">
            <p className="flex items-center gap-2 text-[13px] font-medium text-emerald-700">
              <span className="grid size-5 place-items-center rounded-full bg-emerald-500 text-white">
                <Check className="size-3" strokeWidth={3} aria-hidden="true" />
              </span>
              Your short link is ready
            </p>
            <p aria-live="polite" className="mt-2 break-all text-[18px] font-semibold tracking-tight text-[#211232]">
              <a href={result.shortUrl} target="_blank" rel="noreferrer" className="hover:underline">{stripProtocol(result.shortUrl)}</a>
            </p>
            <p className={`mt-0.5 truncate text-[12px] ${SOFT_TEXT}`} title={result.destinationUrl}>
              →{" "}
              {result.destinationUrl.length > 35
                ? `${result.destinationUrl.slice(0, 35)}...`
                : result.destinationUrl}
            </p>
            {copyFailed && <p role="alert" className="text-sm text-rose-700">Clipboard blocked. Copy the link above manually.</p>}
          </div>
          <div className="flex shrink-0 flex-wrap gap-2">
            <Button
              variant={copied ? "default" : "gradient"}
              onClick={handleCopy}
              className={cn(copied && "bg-emerald-600 hover:bg-emerald-600")}
            >
              {copied ? (
                <>
                  <Check className="size-4" aria-hidden="true" /> Copied
                </>
              ) : (
                <>
                  <Copy className="size-4" aria-hidden="true" /> Copy
                </>
              )}
            </Button>
            <QrCodeDialog id={result.id}
              url={result.shortUrl}
              label={result.shortCode}
              triggerClassName="grid h-10 min-w-10 place-items-center rounded-xl border border-purple-300/60 bg-white/60 px-4 text-[#7c3aed] backdrop-blur-sm transition-all hover:-translate-y-0.5 hover:border-brand/60 hover:bg-white/80"
            />
            <button
              type="button"
              onClick={reset}
              className="inline-flex h-10 items-center rounded-xl border border-purple-300/60 bg-gradient-to-r from-[#9147ff]/18 to-[#d946ef]/18 px-4 text-sm font-medium text-[#6d28d9] backdrop-blur-sm transition-all hover:-translate-y-0.5 hover:from-[#9147ff]/28 hover:to-[#d946ef]/28 hover:text-[#581c87]"
            >
              Create another
            </button>
          </div>
        </div>
      ) : (
        <form
          onSubmit={handleSubmit}
          noValidate
          className="mt-4 grid items-start gap-3 lg:grid-cols-[minmax(0,1fr)_auto]"
        >
          <div className="grid min-w-0 gap-1.5">
            <label htmlFor="create-url" className="text-[13px] font-medium text-[#211232]/80">
              Destination URL
            </label>
            <div className="relative">
              <Link2
                className="pointer-events-none absolute left-3.5 top-1/2 size-4 -translate-y-1/2 text-[#8a76ad]"
                aria-hidden="true"
              />
              <input
                id="create-url"
                value={url}
                onChange={(event) => {
                  setUrl(event.target.value);
                  if (error) setError(null);
                }}
                placeholder="https://example.com/a/very/long/page"
                autoComplete="url"
                inputMode="url"
                spellCheck={false}
                aria-invalid={Boolean(error)}
                disabled={phase === "loading"}
                className={cn(
                  "h-10 w-full rounded-xl border border-purple-300/50 bg-[#EFE6FD]/70 pl-10 pr-3.5 text-sm text-[#211232] outline-none transition-all placeholder:text-[#8a76ad] hover:border-purple-400/60 focus:bg-white/85 focus:outline-none focus:ring-2 disabled:opacity-50",
                  error
                    ? "border-rose-400 focus:border-rose-400 focus:ring-rose-200"
                    : "focus:border-brand/60 focus:ring-brand/25",
                )}
              />
            </div>
            {error && (
              <p role="alert" className="text-[12px] text-rose-600">
                {error}
              </p>
            )}
          </div>

          <div className="grid gap-1.5">
            {/* Spacer aligning the button with the inputs on wide screens. */}
            <span
              aria-hidden="true"
              className="hidden text-[13px] leading-[18px] select-none lg:block"
            >
              &nbsp;
            </span>
            <Button
              type="submit"
              variant="gradient"
              disabled={phase === "loading"}
              className="h-10 w-full px-6 lg:w-auto"
            >
              {phase === "loading" ? (
                <>
                  <Loader2 className="size-4 animate-spin" aria-hidden="true" /> Creating…
                </>
              ) : (
                <>
                  <Link2 className="size-4" aria-hidden="true" /> Shorten URL
                </>
              )}
            </Button>
          </div>
          <LinkOptions light />
        </form>
      )}
    </section>
  );
}

/* -------------------------------------------------------------------------- */
/* Expiring soon + plan usage                                                  */
/* -------------------------------------------------------------------------- */

function ExpiringSoonCard({ links, now }: { links: ShortenedLink[]; now: number }) {
  return (
    <section aria-labelledby="expiring-heading" className={cn(LIGHT_CARD, "flex h-full flex-col p-4")}>
      <div className="flex items-center gap-3">
        <span className="grid size-10 shrink-0 place-items-center rounded-xl bg-gradient-to-br from-[#c026d3] to-[#e879f9] text-white shadow-[0_10px_22px_-8px_rgba(217,70,239,0.65)]">
          <Clock className="size-5" aria-hidden="true" />
        </span>
        <div>
          <h2 id="expiring-heading" className="text-[16px] font-semibold tracking-tight">
            Expiring soon
          </h2>
          <p className={`text-[12px] ${SOFT_TEXT}`}>Soonest deadlines first.</p>
        </div>
      </div>

      {links.length === 0 ? (
        <div className="mt-4 flex flex-1 items-center gap-2.5 rounded-2xl border border-dashed border-ink/15 bg-ink/[0.02] px-4 py-3.5">
          <CalendarCheck className="mt-0.5 size-4 shrink-0 text-emerald-600" aria-hidden="true" />
          <p className={`text-[13px] leading-relaxed ${SOFT_TEXT}`}>
            No active links have an upcoming expiration.
          </p>
        </div>
      ) : (
        <ul className="mt-4 space-y-2">
          {links.slice(0, 4).map((link) => {
            const left = timeLeft(link, now);
            return (
              <li
                key={link.id}
                className="flex items-center gap-3 rounded-2xl border border-ink/[0.07] bg-white/55 px-3.5 py-3 backdrop-blur-sm"
              >
                <span className="min-w-0 flex-1">
                  <span className="block truncate text-[13px] font-medium">
                    {prettyShortUrl(link)}
                  </span>
                  <span className={`block truncate text-[11px] ${SOFT_TEXT}`}>
                    {new Date(link.expiresAt as string).toLocaleDateString(undefined, {
                      month: "short",
                      day: "numeric",
                      year: "numeric",
                    })}
                  </span>
                </span>
                <span
                  className={cn(
                    "shrink-0 rounded-full px-2 py-0.5 text-[11px] font-semibold tabular-nums",
                    left.urgent
                      ? "bg-rose-50 text-rose-600"
                      : left.soon
                        ? "bg-amber-50 text-amber-700"
                        : "bg-ink/[0.05] text-[#5b4779]",
                  )}
                >
                  {left.label}
                </span>
              </li>
            );
          })}
        </ul>
      )}
    </section>
  );
}

function PlanUsageCard({
  user,
  summary,
  onUpgrade,
}: {
  user: UserProfile;
  summary: UsageSummary | null;
  onUpgrade: () => void;
}) {
  const isPaid = user.planTier === "PAID";
  const usedPct = summary
    ? Math.min(100, (summary.totalLinks / Math.max(1, summary.maxLinks)) * 100)
    : 0;

  return (
    <section aria-labelledby="plan-heading" className={cn(LIGHT_CARD, "h-full p-4")}>
      <div className="flex items-center gap-3">
        <span className="grid size-10 shrink-0 place-items-center rounded-xl bg-gradient-to-br from-[#9147ff] to-[#d946ef] text-white shadow-[0_10px_22px_-8px_rgba(217,70,239,0.7)]">
          <Sparkles className="size-5" aria-hidden="true" />
        </span>
        <div>
          <h2 id="plan-heading" className="text-[16px] font-semibold tracking-tight">
            Plan &amp; usage
          </h2>
          <p className={`text-[12px] ${SOFT_TEXT}`}>
            {isPaid ? "Paid plan — thank you!" : "Free plan limits."}
          </p>
        </div>
        <span
          className={cn(
            "ml-auto rounded-full border px-2.5 py-1 text-[11px] font-bold uppercase tracking-wide",
            isPaid
              ? "border-emerald-200 bg-emerald-50 text-emerald-700"
              : "border-ink/10 bg-ink/[0.04] text-[#5b4779]",
          )}
        >
          {user.planTier}
        </span>
      </div>

      {summary && (
        <>
          <div className="mt-4">
            <div className="flex items-baseline justify-between text-[13px]">
              <span className="font-medium">Links used</span>
              <span className={SOFT_TEXT}>
                {summary.totalLinks} of {summary.maxLinks < 0 ? "Unlimited" : summary.maxLinks}
              </span>
            </div>
            {summary.maxLinks > 0 && <div
              role="progressbar"
              aria-valuemin={0}
              aria-valuemax={summary.maxLinks}
              aria-valuenow={summary.totalLinks}
              aria-label={`${summary.totalLinks} of ${summary.maxLinks} links used`}
              className="mt-1.5 h-2 overflow-hidden rounded-full bg-ink/[0.07]"
            >
              <div
                className="h-full rounded-full bg-gradient-to-r from-brand to-glow transition-[width] duration-500"
                style={{ width: `${usedPct}%` }}
              />
            </div>}
          </div>

          <dl className="mt-4 grid grid-cols-3 gap-2 text-center">
            <PlanFigure label="Created (30d)" value={summary.createdLast30Days} />
            <PlanFigure label="Aliases" value={summary.customAliases} />
            <PlanFigure label="Expired" value={summary.expiredLinks} />
          </dl>
        </>
      )}

      {isPaid ? (
        <p className="mt-4 flex items-center gap-2 rounded-xl border border-emerald-200 bg-emerald-50 px-3.5 py-2.5 text-[13px] font-medium text-emerald-700">
          <BadgeCheck className="size-4 shrink-0" aria-hidden="true" />
          Paid plan active
        </p>
      ) : (
        <Button variant="gradient" className="mt-4 w-full" onClick={onUpgrade}>
          <Sparkles className="size-4" aria-hidden="true" />
          Upgrade for aliases &amp; breakdowns
        </Button>
      )}
    </section>
  );
}

function PlanFigure({ label, value }: { label: string; value: number }) {
  return (
    <div className="rounded-xl border border-ink/[0.07] bg-white/55 px-2 py-2.5 backdrop-blur-sm">
      <dd className="text-lg font-semibold tracking-tight tabular-nums">{value}</dd>
      <dt className="mt-0.5 truncate text-[11px] text-[#5b4779]">{label}</dt>
    </div>
  );
}

/* -------------------------------------------------------------------------- */
/* Links list                                                                  */
/* -------------------------------------------------------------------------- */

function LinkList({
  onChange, onAnalytics,
  links,
  rows,
  selectedId,
  days,
  loading,
  onSelect,
}: {
  links: ShortenedLink[];
  onChange: (message: string) => void;
  onAnalytics: (id: number) => void;
  rows: Record<number, LinkAnalytics>;
  selectedId: number | null;
  days: number;
  loading: boolean;
  onSelect: (id: number) => void;
}) {
  const [query, setQuery] = React.useState("");
  const [copiedId, setCopiedId] = React.useState<number | null>(null);
  const [copyFailed, setCopyFailed] = React.useState(false);
  const [showAll, setShowAll] = React.useState(false);

  const filtered = React.useMemo(() => {
    const needle = query.trim().toLowerCase();
    if (!needle) return links;
    return links.filter(
      (link) =>
        link.shortUrl.toLowerCase().includes(needle) ||
        link.destinationUrl.toLowerCase().includes(needle) ||
        link.shortCode.toLowerCase().includes(needle),
    );
  }, [links, query]);

  // Collapsed by default: just the first two links, arrow reveals the rest.
  const visible = showAll ? filtered : filtered.slice(0, 2);

  const handleCopy = async (link: ShortenedLink) => {
    const ok = await copyToClipboard(link.shortUrl);
    setCopyFailed(!ok);
    if (ok) {
      setCopiedId(link.id);
      window.setTimeout(() => setCopiedId(null), 1800);
    }
  };

  return (
    <section
      id="links-list"
      aria-labelledby="links-heading"
      className={cn(
        LIGHT_CARD,
        "flex scroll-mt-28 flex-col px-4 py-3.5 xl:absolute xl:inset-0",
      )}
    >
      <div className="flex shrink-0 flex-wrap items-center justify-between gap-2">
        <div>
          <h2 id="links-heading" className="text-[18px] font-semibold tracking-tight">
            Your links
          </h2>
          <p className={`text-[13px] ${SOFT_TEXT}`}>
            {links.length} link{links.length === 1 ? "" : "s"} · click one to chart it below
          </p>
        </div>

        <div className="relative w-full sm:w-64">
          <Search
            className="pointer-events-none absolute left-3 top-1/2 size-4 -translate-y-1/2 text-[#8a76ad]"
            aria-hidden="true"
          />
          <input
            value={query}
            onChange={(event) => {
              setQuery(event.target.value);
              setShowAll(false);
            }}
            placeholder="Search links…"
            aria-label="Search links"
            spellCheck={false}
            className={cn(
              "h-9 w-full rounded-xl border bg-white/70 pl-9 pr-3 text-sm text-[#211232] outline-none transition-all placeholder:text-[#8a76ad] focus:ring-2",
              LIGHT_INPUT,
            )}
          />
        </div>
      </div>

      {copyFailed && <p role="alert" className="mt-2 shrink-0 text-sm text-rose-700">Clipboard blocked. Open link details to copy the URL manually.</p>}
      {filtered.length === 0 ? (
        <p className={`mt-4 flex flex-1 items-center justify-center rounded-2xl border border-dashed border-ink/15 px-4 py-6 text-center text-[13px] ${SOFT_TEXT}`}>
          {links.length === 0
            ? "No links yet — create your first one above."
            : `No links match “${query.trim()}”.`}
        </p>
      ) : (
        <>
        <ul
          className={cn(
            "mt-3 min-h-0 space-y-2 p-0.5 xl:flex-1 xl:overflow-y-auto",
            showAll && "max-h-[320px] overflow-y-auto pr-1.5 xl:max-h-none",
          )}
        >
          {visible.map((link) => {
            const analytics = rows[link.id];
            const active = link.id === selectedId;
            const copied = copiedId === link.id;

            return (
              <li
                key={link.id}
                className={cn(
                  "flex items-center gap-2.5 rounded-2xl border px-3 py-2 transition-all",
                  active
                    ? "border-brand/40 bg-brand/[0.05] shadow-[0_0_0_1px_rgba(145,71,255,0.25)]"
                    : "border-ink/[0.07] bg-white/55 backdrop-blur-sm hover:border-brand/30 hover:bg-white/75",
                )}
              >
                <button
                  type="button"
                  onClick={() => onSelect(link.id)}
                  aria-pressed={active}
                  className="min-w-0 flex-1 text-left"
                >
                  <span className="flex items-center gap-2">
                    <span className="min-w-0 truncate text-[15px] font-semibold tracking-tight">
                      {prettyShortUrl(link)}
                    </span>
                    <StatusBadge status={link.effectiveStatus} />
                    {link.customAlias && (
                      <span className="shrink-0 rounded-full bg-brand/12 px-2 py-0.5 text-[11px] font-medium text-brand">
                        Custom alias
                      </span>
                    )}
                  </span>

                  <span className="mt-1 flex items-center gap-3">
                    <span className="min-w-0 flex-1">
                      <span className={`block truncate text-[13px] ${SOFT_TEXT}`} title={link.destinationUrl}>
                        {link.destinationUrl}
                      </span>
                      <span className="mt-1 flex flex-wrap items-center gap-x-4 gap-y-1 text-[12px] text-[#5b4779]">
                        <span className="inline-flex shrink-0 items-center gap-1.5 whitespace-nowrap">
                          <MousePointerClick className="size-3.5 text-[#66507f]" aria-hidden="true" />
                          <strong className="font-semibold text-[#211232]">
                            {loading ? "—" : (analytics?.totalClicks ?? "—")}
                          </strong>
                          clicks
                        </span>
                        <span className="inline-flex shrink-0 items-center gap-1.5 whitespace-nowrap">
                          <Users className="size-3.5 text-[#66507f]" aria-hidden="true" />
                          <strong className="font-semibold text-[#211232]">
                            {loading ? "—" : (analytics?.uniqueClicks ?? "—")}
                          </strong>
                          unique
                        </span>
                      </span>
                    </span>

                    <span className="hidden shrink-0 2xl:block" aria-hidden={loading || !analytics}>
                      {loading || !analytics ? (
                        <span className="block h-[30px] w-32 animate-pulse rounded-md bg-ink/[0.05]" />
                      ) : (
                        <ClickChart series={analytics.series} days={days} compact tone="light" />
                      )}
                    </span>
                  </span>
                </button>

                <div className="flex shrink-0 flex-col gap-1.5">
                  <button
                    type="button"
                    onClick={() => void handleCopy(link)}
                    aria-label={`Copy ${prettyShortUrl(link)}`}
                    title={copied ? "Copied!" : "Copy short link"}
                    className={cn(
                      "grid size-8 shrink-0 place-items-center rounded-lg border transition-all",
                      copied
                        ? "border-emerald-300 bg-emerald-50 text-emerald-600"
                        : "border-purple-300/60 bg-white/50 text-[#7c3aed] backdrop-blur-sm hover:border-brand/60 hover:bg-white/75 hover:text-brand",
                    )}
                  >
                    {copied ? (
                      <Check className="size-3.5" aria-hidden="true" />
                    ) : (
                      <Copy className="size-3.5" aria-hidden="true" />
                    )}
                  </button>
                  <LinkActions
                    link={link}
                    onChange={onChange}
                    onAnalytics={onAnalytics}
                    triggerClassName="size-8"
                  />
                </div>
              </li>
            );
          })}
        </ul>

        {filtered.length > 2 && (
          <div className="mt-2.5 flex shrink-0 justify-center">
            <button
              type="button"
              onClick={() => setShowAll((value) => !value)}
              aria-expanded={showAll}
              className="inline-flex items-center gap-1.5 rounded-full border border-purple-300/60 bg-white/55 px-4 py-1.5 text-[13px] font-medium text-[#6d28d9] backdrop-blur-sm transition-all hover:-translate-y-0.5 hover:border-brand/60 hover:bg-white/80 hover:text-[#581c87]"
            >
              {showAll ? "Show less" : "Show all"}
              <ChevronDown
                className={cn("size-4 transition-transform duration-300", showAll && "rotate-180")}
                aria-hidden="true"
              />
            </button>
          </div>
        )}

        </>
      )}

    </section>
  );
}

/**
 * The selected link's numbers as a line of four cards *below* the links
 * section — they swap (with a fade) whenever a different link is picked.
 */
function SelectedLinkStrip({
  link,
  analytics,
  days,
  loading,
  now,
}: {
  link: ShortenedLink;
  analytics: LinkAnalytics | undefined;
  days: number;
  loading: boolean;
  now: number;
}) {
  const left = timeLeft(link, now);

  const cards: {
    icon: React.ComponentType<{ className?: string }>;
    tile: string;
    label: string;
    value: string;
    sub: string;
    valueClassName?: string;
  }[] = [
    {
      icon: MousePointerClick,
      tile: "bg-gradient-to-br from-[#9147ff] to-[#d946ef] text-white",
      label: "Total clicks",
      value: loading ? "—" : (analytics?.totalClicks ?? "—").toLocaleString(),
      sub: `Last ${days} days`,
    },
    {
      icon: Users,
      tile: "bg-gradient-to-br from-[#a855f7] to-[#ec4899] text-white",
      label: "Unique visits",
      value: loading ? "—" : (analytics?.uniqueClicks ?? "—").toLocaleString(),
      sub: analytics ? `${analytics.uniqueWindowSeconds / 3600}h visit window` : "Per-link estimate",
    },
    {
      icon: CalendarClock,
      tile: "bg-gradient-to-br from-[#8b5cf6] to-[#c084fc] text-white",
      label: "Created",
      value: relativeTime(link.createdAt),
      sub: formatDate(link.createdAt),
    },
    {
      icon: Clock,
      tile: "bg-gradient-to-br from-[#c026d3] to-[#e879f9] text-white",
      label: "Expires",
      value: left.label,
      sub: left.expiresAt ? formatDate(left.expiresAt) : "No expiry scheduled",
      valueClassName:
        left.urgent && left.expiresAt
          ? "text-rose-600"
          : left.soon
            ? "text-amber-600"
            : undefined,
    },
  ];

  return (
    <motion.section
      key={link.id}
      aria-label="Selected link details"
      initial={{ opacity: 0, y: 8 }}
      animate={{ opacity: 1, y: 0 }}
      transition={{ duration: 0.25, ease: "easeOut" }}
    >
      <div className="mb-2.5 flex flex-wrap items-center gap-x-2.5 gap-y-1 px-0.5">
        <p className="text-[11px] font-semibold uppercase tracking-[0.12em] text-white/60">
          Selected link
        </p>
        <p className="min-w-0 truncate text-[13px] font-medium text-white">
          {prettyShortUrl(link)}
        </p>
        <StatusBadge status={link.effectiveStatus} />
      </div>

      <div className="grid gap-3 sm:grid-cols-2 xl:grid-cols-4">
        {cards.map((card) => {
          const Icon = card.icon;
          return (
            <div
              key={card.label}
              className={cn(LIGHT_CARD, "flex items-center gap-3 px-4 py-3.5")}
            >
              <span
                className={cn(
                  "grid size-10 shrink-0 place-items-center rounded-xl shadow-[0_10px_22px_-8px_rgba(168,85,247,0.6)]",
                  card.tile,
                )}
              >
                <Icon className="size-[18px]" aria-hidden="true" />
              </span>
              <div className="min-w-0">
                <p className="truncate text-[12px] text-[#66507f]">{card.label}</p>
                <p
                  className={cn(
                    "truncate text-[20px] font-bold leading-tight tracking-tight text-[#211232]",
                    card.valueClassName,
                  )}
                  title={card.value}
                >
                  {card.value}
                </p>
                <p className="truncate text-[11px] text-[#7a6896]">{card.sub}</p>
              </div>
            </div>
          );
        })}
      </div>
    </motion.section>
  );
}

function StatusBadge({ status }: { status?: string }) {
  if (!status) return null;

  const tone =
    status === "ACTIVE"
      ? "border-emerald-200 bg-emerald-50 text-emerald-700"
      : status === "EXPIRED"
        ? "border-amber-200 bg-amber-50 text-amber-700"
        : status === "DISABLED"
          ? "border-slate-200 bg-slate-100 text-slate-600"
          : "border-rose-200 bg-rose-50 text-rose-700";

  const label = status.charAt(0) + status.slice(1).toLowerCase();

  return (
    <span
      className={cn(
        "inline-flex shrink-0 items-center gap-1.5 rounded-full border px-2 py-0.5 text-[11px] font-semibold",
        tone,
      )}
    >
      <span className="size-1.5 rounded-full bg-current" aria-hidden="true" />
      {label}
    </span>
  );
}

function EmptyWorkspace() {
  return (
    <div className={cn(LIGHT_CARD, "grid place-items-center px-8 py-10 text-center")}>
      <span className="grid size-12 place-items-center rounded-2xl bg-gradient-to-br from-[#9147ff] to-[#d946ef] text-white shadow-[0_12px_26px_-10px_rgba(217,70,239,0.7)]">
        <Link2 className="size-6" aria-hidden="true" />
      </span>
      <p className="mt-4 text-[17px] font-semibold text-[#211232]">No links yet</p>
      <p className={`mx-auto mt-1.5 max-w-md text-[13px] leading-relaxed ${SOFT_TEXT}`}>
        Create your first short link in the panel above — its clicks will be
        charted here as soon as people visit it.
      </p>
    </div>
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
  allowed,
  days,
  advanced,
  error,
  linkLabel,
  onUpgrade,
}: {
  allowed: boolean;
  days: number;
  advanced: AdvancedAnalytics | null;
  error: string | null;
  linkLabel: string | null;
  onUpgrade: () => void;
}) {
  if (!allowed) {
    return (
      <section aria-labelledby="advanced-heading">
        <div className={cn(LIGHT_CARD, "border-brand/30 p-6")}>
          <div className="flex flex-wrap items-start justify-between gap-4">
            <div className="max-w-xl">
              <h2
                id="advanced-heading"
                className="flex items-center gap-2 text-[18px] font-semibold tracking-tight"
              >
                <Lock className="size-4 text-brand" aria-hidden="true" />
                Advanced breakdowns
              </h2>
              <p className={`mt-1.5 text-sm leading-relaxed ${SOFT_TEXT}`}>
                Country, device, operating system, browser and referrer
                breakdowns are unavailable on your current plan.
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
                className="rounded-xl border border-dashed border-ink/15 bg-ink/[0.02] px-3 py-3 text-center text-[13px] text-[#66507f]"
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
      <div className="flex flex-wrap items-end justify-between gap-3">
        <div>
          <h2 id="advanced-heading" className="text-[20px] font-semibold tracking-tight text-white">
            Advanced breakdowns
          </h2>
          <p className="mt-0.5 text-sm text-white/70">
            {linkLabel ? <>For <span className="font-medium text-white">{linkLabel}</span> · </> : null}
            Last {days} days
          </p>
        </div>
      </div>

      {error && (
        <p
          role="alert"
          className="mt-4 rounded-xl border border-rose-200 bg-rose-50 px-4 py-3 text-[13px] text-rose-700"
        >
          {error}
        </p>
      )}

      {!error && !advanced && (
        <div className="mt-4 flex items-center gap-2 text-sm text-white/80">
          <Loader2 className="size-4 animate-spin" aria-hidden="true" />
          Loading breakdowns…
        </div>
      )}

      {advanced && (
        <div className="mt-4 grid gap-4 sm:grid-cols-2 lg:grid-cols-3 xl:grid-cols-5">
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
    <div className={cn(LIGHT_CARD, "p-4")}>
      <h3 className="text-[10px] font-medium uppercase tracking-[0.14em] text-[#66507f]">{label}</h3>

      {entries.length === 0 ? (
        <p className={`mt-3 text-[13px] ${SOFT_TEXT}`}>No data yet</p>
      ) : (
        <ul className="mt-3 space-y-2">
          {entries.slice(0, 5).map((entry) => (
            <li key={entry.value}>
              <div className="flex items-baseline justify-between gap-2">
                <span className="truncate text-[13px] text-[#211232]/80" title={entry.value}>
                  {entry.value}
                </span>
                <span className="shrink-0 text-[12px] text-[#5b4779] tabular-nums">
                  {entry.clicks.toLocaleString()}
                </span>
              </div>
              <div className="mt-1 h-1 overflow-hidden rounded-full bg-ink/[0.07]">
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
