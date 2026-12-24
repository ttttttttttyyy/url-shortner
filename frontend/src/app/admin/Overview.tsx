"use client";

import Link from "next/link";
import {
  ArrowRight,
  ArrowUpRight,
  Clock3,
  Flag,
  Link2,
  MousePointerClick,
  RefreshCw,
  ShieldCheck,
  Users,
  type LucideIcon,
} from "lucide-react";
import { getAdminPage, getMetrics, metricLabels, type AdminRows } from "@/services/api";
import { useResource } from "@/lib/useResource";
import { Failure } from "@/components/Workspace";

type Metrics = Awaited<ReturnType<typeof getMetrics>>;
const panel =
  "rounded-[22px] border border-white/10 bg-gradient-to-br from-[#201e37] to-[#171629] shadow-[0_12px_32px_-20px_#060510]";
const shortcut =
  "inline-flex items-center gap-1.5 text-[13px] font-medium text-violet-300 transition-colors hover:text-white";
const number = (value: number) => value.toLocaleString();

async function loadMetrics() {
  return { metrics: await getMetrics(), updated: new Date() };
}

function loadActivity() {
  return getAdminPage("audit", 0, {}, 5);
}

// Decorative linework, kept separate from the data visualizations.
function Ribbon() {
  return (
    <svg
      aria-hidden="true"
      viewBox="0 0 800 220"
      preserveAspectRatio="none"
      className="pointer-events-none absolute -top-2 right-0 -z-10 h-48 w-3/4 opacity-40 sm:opacity-90"
    >
      <defs>
        <linearGradient id="admin-ribbon">
          <stop stopColor="#a78bfa" stopOpacity="0" />
          <stop offset=".33" stopColor="#8b5cf6" stopOpacity=".48" />
          <stop offset=".55" stopColor="#dfb3ff" stopOpacity=".8" />
          <stop offset=".72" stopColor="#b489ff" stopOpacity=".35" />
          <stop offset="1" stopColor="#7c51fa" stopOpacity="0" />
        </linearGradient>
      </defs>
      <g fill="none" stroke="url(#admin-ribbon)" strokeWidth=".85">
        {Array.from({ length: 36 }, (_, i) => (
          <path
            key={i}
            d={`M0 ${107 + i * 2} C230 ${235 - i * 6}, 310 ${-108 + i * 4}, 475 ${70 + i * 2} S710 ${-24 + i * 1.6}, 800 ${24 + i * 3}`}
          />
        ))}
      </g>
    </svg>
  );
}

function Summary({ metrics }: { metrics: Metrics }) {
  const cards = [
    {
      key: "totalUsers",
      icon: Users,
      color: "bg-violet-400/15 text-violet-300",
      detail: `${number(metrics.activeUsers)} active · ${number(metrics.disabledUsers)} disabled`,
      href: "/admin/users",
    },
    {
      key: "totalLinks",
      icon: Link2,
      color: "bg-teal-400/10 text-teal-300",
      detail: `${number(metrics.blockedLinks)} blocked`,
      href: "/admin/links",
    },
    {
      key: "totalClicks",
      icon: MousePointerClick,
      color: "bg-sky-400/10 text-sky-300",
      detail: `${number(metrics.clicksLast30Days)} in the last 30 days`,
      href: null,
    },
    {
      key: "openReports",
      icon: Flag,
      color: "bg-white/15 text-white",
      detail: metrics.openReports ? "Review reports" : "View reports",
      href: "/admin/reports",
    },
  ] as const;

  return (
    <div className="grid grid-cols-2 gap-3 sm:gap-4 lg:grid-cols-4">
      {cards.map(({ key, icon: Icon, color, detail, href }) => {
        const featured = key === "openReports";
        const style = `relative isolate flex min-w-0 flex-col overflow-hidden p-4 sm:p-5 ${
          featured
            ? "rounded-[22px] border border-violet-300/30 bg-gradient-to-br from-[#8850f2] via-[#7136db] to-[#4f24b3] shadow-[0_14px_45px_-26px_#8240fc]"
            : panel
        }`;
        const content = (
          <>
            {featured && (
              <span
                aria-hidden="true"
                className="absolute -right-16 -bottom-24 -z-10 size-48 rounded-full border border-white/15 shadow-[0_0_0_18px_#ffffff0a,0_0_0_38px_#ffffff0a,0_0_0_60px_#ffffff0a,0_0_0_86px_#ffffff08]"
              />
            )}
            <span
              className={`flex items-center gap-2 text-xs font-medium sm:gap-3 sm:text-sm ${featured ? "text-white" : "text-[#d3d0e5]"}`}
            >
              <span
                className={`grid size-8 shrink-0 place-items-center rounded-xl sm:size-9 ${color}`}
              >
                <Icon aria-hidden="true" className="size-[18px]" />
              </span>
              {metricLabels[key]}
              {href && !featured && (
                <ArrowUpRight
                  aria-hidden="true"
                  className="ml-auto hidden size-4 opacity-60 transition-transform group-hover:translate-x-0.5 group-hover:-translate-y-0.5 sm:block"
                />
              )}
            </span>
            <strong className="mt-4 break-words text-[30px] leading-tight font-semibold tracking-tight tabular-nums sm:text-[36px]">
              {number(metrics[key])}
            </strong>
            <span
              className={`mt-1 flex items-center gap-1 text-xs text-balance sm:text-[13px] ${featured ? "font-medium" : "text-[#b9b6d0]"}`}
            >
              {detail}
              {featured && <ArrowRight aria-hidden="true" className="size-3.5" />}
            </span>
          </>
        );
        return href ? (
          <Link
            key={key}
            href={href}
            className={`${style} group transition hover:-translate-y-0.5 hover:border-violet-300/50`}
          >
            {content}
          </Link>
        ) : (
          <div key={key} className={style}>
            {content}
          </div>
        );
      })}
    </div>
  );
}

function LinkStatus({ metrics }: { metrics: Metrics }) {
  // Spring's ACTIVE count includes expired links. Keep the slices disjoint.
  const active = Math.max(0, metrics.activeLinks - metrics.expiredLinks);
  const groups = [
    { label: "Active", count: active, color: "#a687ff" },
    { label: "Expired", count: metrics.expiredLinks, color: "#fcc078" },
    { label: "Disabled", count: metrics.disabledLinks, color: "#63c8e9" },
    { label: "Blocked", count: metrics.blockedLinks, color: "#ff829e" },
    { label: "Deleted", count: metrics.deletedLinks, color: "#81819e" },
  ];
  const percent = (count: number) => (metrics.totalLinks ? (100 * count) / metrics.totalLinks : 0);
  return (
    <section className={`${panel} flex flex-col p-5 sm:p-6`}>
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h2 className="text-lg font-semibold tracking-tight">Link status</h2>
        <Link className={shortcut} href="/admin/links">
          Manage links <ArrowRight className="size-4" aria-hidden="true" />
        </Link>
      </div>
      <div className="mt-6 flex flex-1 flex-col items-center justify-center gap-6 min-[510px]:flex-row sm:gap-9">
        <div className="relative grid aspect-square w-44 shrink-0 place-items-center sm:w-52 lg:w-[43%]">
          <svg
            viewBox="0 0 120 120"
            aria-hidden="true"
            className="absolute inset-0 size-full -rotate-90"
            fill="none"
            strokeWidth="12"
          >
            <circle cx="60" cy="60" r="52" stroke="#302d49" />
            {groups.map(({ count, color, label }, i) => {
              if (!count) return null;
              const start = percent(groups.slice(0, i).reduce((sum, item) => sum + item.count, 0));
              const size = percent(count);
              const gap = count === metrics.totalLinks ? 0 : Math.min(size * 0.08, 0.8);
              return (
                <circle
                  key={label}
                  cx="60"
                  cy="60"
                  r="52"
                  pathLength="100"
                  stroke={color}
                  strokeDasharray={`${size - gap} 100`}
                  strokeDashoffset={-start}
                />
              );
            })}
          </svg>
          <div className="text-center">
            <p className="text-3xl font-semibold tracking-tight tabular-nums">
              {metrics.totalLinks ? `${+percent(active).toFixed(1)}%` : "—"}
            </p>
            <p className="mt-1 text-[13px] text-[#b9b6d0]">
              {metrics.totalLinks ? "Active" : "No links yet"}
            </p>
          </div>
        </div>
        <dl className="w-full min-w-0 flex-1 divide-y divide-white/[0.07]">
          {groups.map(({ label, count, color }) => (
            <div className="flex items-center justify-between gap-3 py-3 text-sm" key={label}>
              <dt className="flex items-center gap-2.5 text-[#d0cde2]">
                <span className="size-2.5 rounded-full" style={{ backgroundColor: color }} />
                {label}
              </dt>
              <dd className="break-all text-right font-semibold tabular-nums">{number(count)}</dd>
            </div>
          ))}
        </dl>
      </div>
    </section>
  );
}

const activityIcons: Record<string, LucideIcon> = {
  USER: Users,
  LINK: Link2,
  REPORT: Flag,
  SUBSCRIPTION: ShieldCheck,
};

function ActivityRow({ event }: { event: AdminRows["audit"] }) {
  const Icon = activityIcons[event.targetType] ?? ShieldCheck;
  const title = event.action.toLowerCase().replaceAll("_", " ");
  const target = event.targetType.toLowerCase();
  const date = new Date(event.occurredAt);
  return (
    <li className="flex items-center gap-3 py-2.5">
      <span className="grid size-9 shrink-0 place-items-center rounded-full bg-violet-400/10 text-violet-300">
        <Icon className="size-4" aria-hidden="true" />
      </span>
      <div className="min-w-0 flex-1">
        <p className="text-sm font-medium first-letter:uppercase">{title}</p>
        <p className="mt-0.5 text-xs text-[#aba8c3] first-letter:uppercase">
          {target}
          {event.targetId !== null && ` #${event.targetId}`}
        </p>
      </div>
      <time
        dateTime={event.occurredAt}
        title={date.toLocaleString()}
        className="text-right text-xs text-[#b9b6d0] tabular-nums"
      >
        {date.toLocaleDateString(undefined, { month: "short", day: "numeric" })}
        <span className="mt-0.5 block">
          {date.toLocaleTimeString(undefined, { hour: "numeric", minute: "2-digit" })}
        </span>
      </time>
    </li>
  );
}

export default function Overview() {
  const stats = useResource(loadMetrics);
  const activity = useResource(loadActivity);
  const busy = stats.loading || activity.loading;
  return (
    <div className="relative isolate">
      <Ribbon />
      <div className="flex items-center justify-between gap-2 py-7">
        <div>
          <h1 className="text-2xl font-semibold tracking-tight sm:text-[34px] sm:leading-tight">
            Platform overview
          </h1>
          <p
            role="status"
            className="mt-2 flex items-center gap-1.5 text-xs text-[#b9b6d0] sm:text-[13px]"
          >
            <Clock3 className="size-3.5" aria-hidden="true" />
            {stats.data
              ? `Updated ${stats.data.updated.toLocaleTimeString(undefined, { hour: "numeric", minute: "2-digit" })}`
              : stats.loading
                ? "Updating…"
                : "Metrics unavailable"}
          </p>
        </div>
        <button
          className="flex cursor-pointer items-center gap-2 rounded-xl border border-white/15 bg-[#292442]/80 p-3 text-sm font-medium backdrop-blur-md transition hover:bg-[#393056] disabled:cursor-wait sm:px-4"
          disabled={busy}
          aria-label="Refresh overview"
          onClick={() => {
            stats.reload();
            activity.reload();
          }}
        >
          <RefreshCw className={`size-4 ${busy ? "animate-spin" : ""}`} aria-hidden="true" />
          <span className="hidden sm:inline">Refresh</span>
        </button>
      </div>
      {stats.error ? (
        <Failure error={stats.error} retry={stats.reload} />
      ) : stats.data ? (
        <Summary metrics={stats.data.metrics} />
      ) : (
        <div aria-hidden="true" className="grid grid-cols-2 gap-3 sm:gap-4 lg:grid-cols-4">
          {[1, 2, 3, 4].map((i) => (
            <div key={i} className={`${panel} h-40 animate-pulse`} />
          ))}
        </div>
      )}
      <div className={`mt-4 grid gap-4 ${stats.error ? "" : "lg:grid-cols-2"}`}>
        {stats.data ? (
          <LinkStatus metrics={stats.data.metrics} />
        ) : (
          stats.loading && <div className={`${panel} min-h-72 animate-pulse`} />
        )}
        <section className={`${panel} flex flex-col p-5 sm:p-6`}>
          <div className="mb-3 flex flex-wrap items-center justify-between gap-2">
            <h2 className="text-lg font-semibold tracking-tight">Recent activity</h2>
            <Link href="/admin/audit" className={shortcut}>
              View history <ArrowRight className="size-4" aria-hidden="true" />
            </Link>
          </div>
          {activity.error ? (
            <Failure error={activity.error} retry={activity.reload} />
          ) : !activity.data ? (
            <p role="status" className="py-5 text-sm text-muted">
              Loading activity…
            </p>
          ) : activity.data.items.length ? (
            <ul className="divide-y divide-white/[0.07]">
              {activity.data.items.map((event) => (
                <ActivityRow key={event.id} event={event} />
              ))}
            </ul>
          ) : (
            <p className="m-auto py-12 text-sm text-muted">No activity recorded yet.</p>
          )}
        </section>
      </div>
    </div>
  );
}
