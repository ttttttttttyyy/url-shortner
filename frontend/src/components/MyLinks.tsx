"use client";

import { useCallback, useState, type FormEvent } from "react";
import { BarChart3, Copy, Ellipsis, ExternalLink, Pencil, Trash2 } from "lucide-react";
import {
  copyToClipboard,
  DASHBOARD_PAGE_SIZE,
  deleteLink,
  errorMessage,
  fetchDashboard,
  getLink,
  loadOwnedLinks,
  prettyShortUrl,
  updateLink,
  type LinkDetail,
  type OwnerStatus,
  type ShortenedLink,
} from "@/services/api";
import { useResource } from "@/lib/useResource";
import { cn } from "@/lib/utils";
import LinkOptions, { readOptions } from "./LinkOptions";
import QrCodeDialog from "./QrCodeDialog";
import { action, Confirm, Failure, field, glass, Pagination } from "./Workspace";
import { Button } from "./ui/button";
import { Dialog, DialogContent, DialogDescription, DialogTitle, DialogTrigger } from "./ui/dialog";

type Actions = {
  onChange: (notice: string) => void;
  onAnalytics: (id: number) => void;
};

function LinkEditor({ link, onChange }: Pick<Actions, "onChange"> & { link: LinkDetail }) {
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  async function save(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const form = event.currentTarget;
    const changes = readOptions(form, link);
    const url = String(new FormData(form).get("url")).trim();
    if (url !== link.destinationUrl) changes.url = url;
    if (!Object.keys(changes).length) return setError("Make a change before saving.");
    setBusy(true);
    try {
      await updateLink(link.id, changes);
      onChange("Link updated.");
    } catch (reason) {
      setError(errorMessage(reason));
      setBusy(false);
    }
  }
  return (
    <form onSubmit={save} className="mt-5 grid gap-4">
      <label className="text-sm">
        Destination URL
        <input
          className="mt-1 w-full rounded-xl border border-hairline bg-white/5 p-3"
          required
          name="url"
          defaultValue={link.destinationUrl}
        />
      </label>
      <LinkOptions link={link} />
      {error && (
        <p role="alert" className="text-sm text-rose-300">
          {error}
        </p>
      )}
      <Button variant="gradient" disabled={busy}>
        {busy ? "Saving…" : "Save changes"}
      </Button>
    </form>
  );
}

export function LinkActions({
  link,
  onChange,
  onAnalytics,
  triggerClassName,
}: Actions & { link: ShortenedLink; triggerClassName?: string }) {
  const [mode, setMode] = useState<"menu" | "edit" | "delete" | null>(null);
  const [message, setMessage] = useState("");
  const [busy, setBusy] = useState(false);
  const load = useCallback(() => getLink(link.id), [link.id]);
  const { data, error, reload } = useResource(mode ? load : null);
  const changed = (notice: string) => {
    setMode(null);
    onChange(notice);
  };
  async function toggle() {
    if (!data || data.status === "BLOCKED") return;
    const active = data.status === "DISABLED";
    setBusy(true);
    try {
      const updated = await updateLink(data.id, { active });
      changed(`Link status: ${updated.effectiveStatus.toLowerCase()}.`);
    } catch (reason) {
      setMessage(errorMessage(reason));
    } finally {
      setBusy(false);
    }
  }
  return (
    <Dialog
      open={!!mode}
      onOpenChange={(open) => {
        setMessage("");
        setMode(open ? "menu" : null);
      }}
    >
      <DialogTrigger asChild>
        <button
          className={cn(
            "grid size-9 shrink-0 place-items-center rounded-lg border border-purple-300/50 bg-white/60 text-[#6d28d9] hover:bg-white",
            triggerClassName,
          )}
          aria-label={`Actions for ${link.shortCode}`}
        >
          <Ellipsis className="size-5" />
        </button>
      </DialogTrigger>
      <DialogContent>
        <DialogTitle>{mode === "edit" ? "Edit link" : "Link details & actions"}</DialogTitle>
        <DialogDescription className="mt-2 break-all">
          {data?.shortUrl ?? link.shortUrl}
        </DialogDescription>
        {error ? (
          <Failure error={error} retry={reload} />
        ) : !data ? (
          <p role="status">Loading details…</p>
        ) : mode === "edit" ? (
          <LinkEditor link={data} onChange={changed} />
        ) : (
          <>
            <div className="my-4 space-y-2 rounded-xl bg-white/5 p-4 text-sm">
              <p className="break-all">{data.destinationUrl}</p>
              <p>
                {data.effectiveStatus} ·{" "}
                {data.passwordProtected ? "Password protected" : "No password"}
              </p>
              <p>Created {new Date(data.createdAt).toLocaleString()}</p>
              {data.updatedAt && <p>Updated {new Date(data.updatedAt).toLocaleString()}</p>}
              <p>
                {data.expiresAt
                  ? `Expires ${new Date(data.expiresAt).toLocaleString()}`
                  : "Never expires"}
              </p>
            </div>
            <div className="grid grid-cols-2 gap-2 [&_svg]:size-4">
              <Button variant="subtle" asChild>
                <a href={data.shortUrl} target="_blank" rel="noreferrer">
                  <ExternalLink /> Open
                </a>
              </Button>
              <Button
                variant="subtle"
                onClick={async () =>
                  setMessage(
                    (await copyToClipboard(data.shortUrl)) ? "Copied." : "Clipboard blocked.",
                  )
                }
              >
                <Copy /> Copy
              </Button>
              <Button variant="subtle" onClick={() => setMode("edit")}>
                <Pencil /> Edit
              </Button>
              <QrCodeDialog
                id={link.id}
                url={data.shortUrl}
                label={data.shortCode}
                showLabel
                triggerClassName="flex items-center justify-center gap-2 rounded-xl bg-white/5 text-sm hover:bg-white/10"
              />
              <Button
                variant="subtle"
                onClick={() => {
                  setMode(null);
                  onAnalytics(data.id);
                }}
              >
                <BarChart3 /> Analytics
              </Button>
              <Button
                variant="subtle"
                disabled={busy || data.status === "BLOCKED"}
                onClick={toggle}
              >
                {busy
                  ? "Saving…"
                  : data.status === "BLOCKED"
                    ? "Blocked"
                    : data.status === "DISABLED"
                      ? "Activate"
                      : "Disable"}
              </Button>
              <Button
                className="col-span-2 text-rose-300"
                variant="outline"
                onClick={() => setMode("delete")}
              >
                <Trash2 /> Delete
              </Button>
            </div>
            <p className="mt-2 text-sm" role="status">
              {message}
            </p>
            {mode === "delete" && (
              <Confirm
                title="Delete link"
                description={`Remove ${data.shortUrl}? It will stop redirecting and the code stays reserved.`}
                close={() => setMode("menu")}
                confirm={async () => {
                  await deleteLink(link.id);
                  onChange("Link deleted.");
                }}
              />
            )}
          </>
        )}
      </DialogContent>
    </Dialog>
  );
}

type Filter = OwnerStatus | "EXPIRED" | "";

export default function MyLinks({ onChange, onAnalytics }: Actions) {
  const [page, setPage] = useState(0);
  const [filter, setFilter] = useState<Filter>("");
  const [query, setQuery] = useState("");
  const search = query.trim().toLowerCase();
  // Spring filters stored statuses. EXPIRED is derived only for ACTIVE rows.
  const scan = !!search || filter === "EXPIRED" || filter === "ACTIVE";
  const loadPage = useCallback(
    () =>
      fetchDashboard(
        DASHBOARD_PAGE_SIZE,
        page,
        filter === "BLOCKED" || filter === "DISABLED" ? filter : undefined,
      ),
    [filter, page],
  );
  const remote = useResource(scan ? null : loadPage);
  const loadMatches = useCallback(
    (signal: AbortSignal) =>
      loadOwnedLinks(signal, filter === "EXPIRED" ? "ACTIVE" : filter || undefined),
    [filter],
  );
  const all = useResource(scan ? loadMatches : null);
  const { loading, error, reload } = scan ? all : remote;
  const matches = all.data?.items.filter(
    (link) =>
      (!filter || link.effectiveStatus === filter) &&
      [link.shortUrl, link.destinationUrl].some((value) => value.toLowerCase().includes(search)),
  );
  const size = DASHBOARD_PAGE_SIZE;
  const items = matches?.slice(page * size, (page + 1) * size) ?? remote.data?.items;
  const pages = matches ? Math.ceil(matches.length / size) : (remote.data?.totalPages ?? 0);
  const [feedback, setFeedback] = useState("");
  return (
    <section className={glass}>
      <h2 className="text-lg font-semibold">My Links</h2>
      <div className="my-4 grid gap-2 sm:flex">
        <input
          className={`${field} flex-1`}
          type="search"
          aria-label="Search all links"
          placeholder="Search all links…"
          value={query}
          onChange={(e) => {
            setQuery(e.target.value);
            setPage(0);
          }}
        />
        <select
          className={field}
          aria-label="Link status"
          value={filter}
          onChange={(e) => {
            setFilter(e.target.value as Filter);
            setPage(0);
          }}
        >
          <option value="">All statuses</option>
          {["ACTIVE", "DISABLED", "EXPIRED", "BLOCKED"].map((value) => (
            <option key={value}>{value}</option>
          ))}
        </select>
      </div>
      <p role="status" className="text-sm">
        {feedback}
      </p>
      {loading ? (
        <p role="status">Loading links…</p>
      ) : error ? (
        <Failure error={error} retry={reload} />
      ) : (
        <>
          {!items?.length && <p>No links found.</p>}
          <ul className="divide-y divide-purple-300/50">
            {items?.map((link) => (
              <li key={link.id} className="flex flex-wrap items-center gap-3 py-4 text-sm">
                <div className="min-w-0 basis-full sm:flex-1">
                  <a
                    className="break-all font-semibold text-purple-800 hover:underline"
                    href={link.shortUrl}
                    target="_blank"
                    rel="noreferrer"
                  >
                    {prettyShortUrl(link)}
                  </a>
                  <p className="truncate text-[#5b4779]" title={link.destinationUrl}>
                    {link.destinationUrl}
                  </p>
                  <p className="mt-1 text-xs">
                    {link.effectiveStatus} ·{" "}
                    {link.expiresAt
                      ? `Expires ${new Date(link.expiresAt).toLocaleString()}`
                      : "Never expires"}
                  </p>
                </div>
                <button
                  className={action}
                  onClick={async () =>
                    setFeedback(
                      (await copyToClipboard(link.shortUrl))
                        ? `Copied ${link.shortCode}.`
                        : "Clipboard blocked.",
                    )
                  }
                >
                  Copy
                </button>
                <QrCodeDialog
                  id={link.id}
                  url={link.shortUrl}
                  label={link.shortCode}
                  triggerClassName={action}
                />
                <LinkActions
                  link={link}
                  onAnalytics={onAnalytics}
                  onChange={(notice) => {
                    setFeedback(notice);
                    if (
                      page &&
                      items.length === 1 &&
                      (filter || search || notice === "Link deleted.")
                    )
                      setPage(page - 1);
                    reload();
                    onChange(notice);
                  }}
                />
              </li>
            ))}
          </ul>
          <Pagination page={page} pages={pages} onPage={setPage} />
        </>
      )}
    </section>
  );
}
