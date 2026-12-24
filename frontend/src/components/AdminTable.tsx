"use client";

import { useCallback, useState, type ReactNode } from "react";
import { ExternalLink } from "lucide-react";
import {
  auditActions,
  getAdminPage,
  getReportedLink,
  moderationStatuses,
  normalizeUrl,
  publicShortUrl,
  reportStatuses,
  setAdminStatus,
  type AdminFilter,
  type AdminRows,
} from "@/services/api";
import { useResource } from "@/lib/useResource";
import { useAuth } from "./AuthProvider";
import { Button } from "./ui/button";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogHeader,
  DialogTitle,
  DialogTrigger,
} from "./ui/dialog";
import { action, Confirm, Failure, field, glass, Pagination } from "./Workspace";

interface Change {
  title: string;
  description: string;
  save: () => Promise<unknown>;
}

function Filters({
  section,
  apply,
}: {
  section: keyof AdminRows;
  apply: (value: AdminFilter) => void;
}) {
  const [by, setBy] = useState<"action" | "actorId" | "targetType">("action");
  if (section === "users") return null;
  if (section !== "audit") {
    const statuses = section === "links" ? moderationStatuses : reportStatuses;
    return (
      <select
        aria-label="Filter by status"
        className={field}
        onChange={(e) => apply({ status: e.target.value })}
      >
        <option value="">All statuses</option>
        {statuses.map((value) => (
          <option key={value}>{value}</option>
        ))}
      </select>
    );
  }
  // AuditServiceImpl.search selects exactly one criterion.
  return (
    <form
      className="flex max-w-full flex-wrap gap-2"
      onSubmit={(e) => {
        e.preventDefault();
        apply({ [by]: String(new FormData(e.currentTarget).get("value")).trim() });
      }}
      onReset={() => {
        setBy("action");
        apply({});
      }}
    >
      <select
        value={by}
        aria-label="Filter by"
        className={field}
        onChange={(e) => {
          setBy(e.target.value as typeof by);
          apply({});
        }}
      >
        <option value="action">Action</option>
        <option value="actorId">Actor ID</option>
        <option value="targetType">Target type</option>
      </select>
      {by === "actorId" ? (
        <input
          name="value"
          aria-label="Actor ID"
          placeholder="Actor ID"
          className={field}
          inputMode="numeric"
          pattern="[1-9][0-9]*"
          maxLength={19}
          required
        />
      ) : (
        <select
          key={by}
          name="value"
          aria-label={by === "action" ? "Action" : "Target type"}
          className={`${field} max-w-full`}
        >
          <option value="">All</option>
          {(by === "action" ? auditActions : ["USER", "LINK", "REPORT", "SUBSCRIPTION"]).map(
            (item) => (
              <option key={item} value={item}>
                {item.replaceAll("_", " ")}
              </option>
            ),
          )}
        </select>
      )}
      <button className={action}>Apply</button>
      <button type="reset" className={action}>
        Reset
      </button>
    </form>
  );
}

function Table<K extends keyof AdminRows>({
  section,
  title,
  headings,
  cells,
}: {
  section: K;
  title: string;
  headings: string[];
  cells: (row: AdminRows[K], ask: (change: Change) => void) => ReactNode[];
}) {
  const [page, setPage] = useState(0);
  const [filter, setFilter] = useState<AdminFilter>({});
  const [change, setChange] = useState<Change | null>(null);
  const [notice, setNotice] = useState("");
  const load = useCallback(() => getAdminPage(section, page, filter), [section, page, filter]);
  const { data, error, reload } = useResource(load);
  return (
    <section className={glass}>
      <div className="mb-4 flex flex-wrap items-center justify-between gap-3">
        <h2 className="text-lg font-semibold">
          {title} {data && `· ${data.total.toLocaleString()}`}
        </h2>
        <Filters
          section={section}
          apply={(value) => {
            setPage(0);
            setFilter(value);
            setNotice("");
          }}
        />
      </div>
      <p role="status" className="text-sm text-green-900">
        {notice}
      </p>
      {error ? (
        <Failure error={error} retry={reload} />
      ) : !data ? (
        <p role="status">Loading…</p>
      ) : (
        <>
          {!data.items.length ? (
            <p>No entries found.</p>
          ) : (
            <div
              className="overflow-x-auto rounded-xl border border-white/60"
              tabIndex={0}
              role="region"
              aria-label={title}
            >
              <table className="w-full min-w-[660px] text-left text-sm">
                <caption className="sr-only">{title}</caption>
                <thead className="bg-white/60 text-[#5b4779]">
                  <tr>
                    {headings.map((heading) => (
                      <th key={heading} scope="col" className="p-3 font-medium">
                        {heading}
                      </th>
                    ))}
                  </tr>
                </thead>
                <tbody className="divide-y divide-purple-300/40 bg-white/30">
                  {data.items.map((row) => (
                    <tr key={row.id} className="hover:bg-white/40">
                      {cells(row, setChange).map((cell, i) => (
                        <td
                          key={headings[i]}
                          className="max-w-64 break-words p-3 align-top [overflow-wrap:anywhere]"
                        >
                          {cell}
                        </td>
                      ))}
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
          <Pagination page={page} pages={data.pages} onPage={setPage} />
        </>
      )}
      {change && (
        <Confirm
          title={change.title}
          description={change.description}
          close={() => setChange(null)}
          confirm={async () => {
            await change.save();
            setNotice(`${change.title} · Saved.`);
            // Mutation endpoints always return unfiltered page zero.
            if (page && filter.status && data?.items.length === 1) setPage(page - 1);
            else reload();
          }}
        />
      )}
    </section>
  );
}

const time = (value: string) => new Date(value).toLocaleString();

export function Users() {
  const { user } = useAuth();
  return (
    <Table
      section="users"
      title="User management"
      headings={["Account", "Role", "Status", "Joined", "Actions"]}
      cells={(row, ask) => {
        const enable = row.status === "DISABLED";
        const title = enable ? "Enable account" : "Disable account";
        return [
          <div key="account">
            <strong>
              #{row.id} {row.displayName}
            </strong>
            <br />
            {row.email}
          </div>,
          row.role,
          row.status,
          time(row.createdAt),
          user?.id === row.id ? (
            "Your account"
          ) : (
            <button
              key="change"
              className={action}
              onClick={() =>
                ask({
                  title,
                  description: `${title} for ${row.email}?`,
                  save: () => setAdminStatus("users", row.id, enable ? "ACTIVE" : "DISABLED"),
                })
              }
            >
              {enable ? "Enable" : "Disable"}
            </button>
          ),
        ];
      }}
    />
  );
}

export function Moderation() {
  return (
    <Table
      section="links"
      title="Link moderation"
      headings={["Link", "Owner", "Destination", "Status", "Dates", "Actions"]}
      cells={(row, ask) => {
        const restore = row.status === "BLOCKED";
        const url = publicShortUrl(row.shortCode);
        return [
          <div key="url">
            #{row.id}
            <br />
            <a className="text-purple-800 underline" href={url} target="_blank" rel="noreferrer">
              {url}
            </a>
          </div>,
          row.ownerId === null ? "Guest" : `#${row.ownerId}`,
          row.destinationUrl,
          row.status,
          <div key="dates">
            Created {time(row.createdAt)}
            {row.expiresAt && <p>Expires {time(row.expiresAt)}</p>}
          </div>,
          row.status === "DELETED" ? (
            "—"
          ) : (
            <button
              key="change"
              className={action}
              onClick={() =>
                ask({
                  title: restore ? "Restore link" : "Block link",
                  description: `${url} will be set to ${restore ? "ACTIVE" : "BLOCKED"}.`,
                  save: () => setAdminStatus("links", row.id, restore ? "ACTIVE" : "BLOCKED"),
                })
              }
            >
              {restore ? "Restore" : "Block"}
            </button>
          ),
        ];
      }}
    />
  );
}

function ReportedLink({ report }: { report: AdminRows["reports"] }) {
  const [open, setOpen] = useState(false);
  const [confirming, setConfirming] = useState(false);
  const load = useCallback(
    (signal: AbortSignal) => getReportedLink(report.linkId, signal),
    [report.linkId],
  );
  const { data: link, error, reload } = useResource(open ? load : null);
  const destination = link && normalizeUrl(link.destinationUrl);

  return (
    <Dialog open={open} onOpenChange={setOpen}>
      <DialogTrigger asChild>
        <button className={`${action} mt-2`}>Review link</button>
      </DialogTrigger>
      <DialogContent className="space-y-4 text-sm text-paper">
        <DialogHeader>
          <DialogTitle>Reported link #{report.linkId}</DialogTitle>
          <DialogDescription>
            Report #{report.id} · {report.reason}
          </DialogDescription>
        </DialogHeader>
        {error ? (
          <Failure error={error} retry={reload} />
        ) : !link ? (
          <p role="status">Finding reported link…</p>
        ) : (
          <>
            <div className="space-y-2 rounded-xl border border-hairline bg-white/5 p-3">
              <p className="break-all font-medium">{publicShortUrl(link.shortCode)}</p>
              <p role="status" className="text-brand-soft">
                {link.status === "BLOCKED" ? "Link blocked" : link.status}
              </p>
              <p className="text-muted">Current destination</p>
              <bdi dir="ltr" className="block break-all">
                {destination ? new URL(destination).href : link.destinationUrl}
              </bdi>
            </div>
            {destination ? (
              <>
                <p className="text-amber-200">
                  This site may be unsafe. Open it only in a safe browsing environment.
                </p>
                <Button asChild variant="outline" className="w-full">
                  <a href={destination} target="_blank" rel="noopener noreferrer">
                    Open destination <ExternalLink className="size-4" aria-hidden="true" />
                    <span className="sr-only">in a new tab</span>
                  </a>
                </Button>
              </>
            ) : (
              <p>This destination cannot be opened here.</p>
            )}
            {link.status !== "BLOCKED" && link.status !== "DELETED" && (
              <Button
                className="w-full bg-rose-700 hover:bg-rose-600"
                onClick={() => setConfirming(true)}
              >
                Block link
              </Button>
            )}
            {confirming && (
              <Confirm
                title="Block link"
                description={`Stop redirects for ${publicShortUrl(link.shortCode)}? The report status will stay unchanged.`}
                close={() => setConfirming(false)}
                confirm={async () => {
                  await setAdminStatus("links", link.id, "BLOCKED");
                  reload();
                }}
              />
            )}
          </>
        )}
      </DialogContent>
    </Dialog>
  );
}

export function Reports() {
  return (
    <Table
      section="reports"
      title="Abuse reports"
      headings={["Report", "Reason & details", "Submitted", "Status", "Actions"]}
      cells={(row, ask) => [
        <div key="link">
          <p>
            #{row.id} · Link #{row.linkId}
          </p>
          <ReportedLink report={row} />
        </div>,
        <div key="details">
          <strong>{row.reason}</strong>
          {row.details && (
            <details>
              <summary className="cursor-pointer">Details</summary>
              <p className="whitespace-pre-wrap">{row.details}</p>
            </details>
          )}
        </div>,
        time(row.createdAt),
        <div key="status">
          {row.status}
          {row.resolvedAt && (
            <p>
              {time(row.resolvedAt)} · #{row.resolvedBy}
            </p>
          )}
        </div>,
        row.status !== "OPEN" ? (
          "—"
        ) : (
          <div key="actions" className="flex flex-wrap gap-2">
            {(["RESOLVED", "DISMISSED"] as const).map((status) => {
              const label = status === "RESOLVED" ? "Resolve" : "Dismiss";
              return (
                <button
                  className={action}
                  key={status}
                  onClick={() =>
                    ask({
                      title: `${label} report`,
                      description: `Report #${row.id} for link #${row.linkId}: ${row.reason}. This does not change the link status.`,
                      save: () => setAdminStatus("reports", row.id, status),
                    })
                  }
                >
                  {label}
                </button>
              );
            })}
          </div>
        ),
      ]}
    />
  );
}

export function Audit() {
  return (
    <Table
      section="audit"
      title="Audit history"
      headings={["Action", "Actor", "Target", "Details", "Time"]}
      cells={(row) => [
        row.action.replaceAll("_", " "),
        row.actorId === null ? "—" : `#${row.actorId}`,
        `${row.targetType} ${row.targetId === null ? "" : `#${row.targetId}`}`,
        row.details || "—",
        time(row.occurredAt),
      ]}
    />
  );
}
