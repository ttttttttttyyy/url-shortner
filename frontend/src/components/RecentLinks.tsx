"use client";

import * as React from "react";
import { AnimatePresence, motion, useReducedMotion } from "framer-motion";
import { Check, Copy, Link2, Loader2, Trash2 } from "lucide-react";

import {
  copyToClipboard,
  formatDate,
  prettyShortUrl,
  relativeTime,
  type ShortenedLink,
} from "@/services/api";
import { useLinks } from "@/components/LinkStore";
import { Confirm } from "./Workspace";
import QrCodeDialog from "@/components/QrCodeDialog";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { cn } from "@/lib/utils";

/** Recently created links. Reads straight from the shared link store. */
export default function RecentLinks() {
  const { links, isLoading, loadError, needsAuth, remove, refresh } = useLinks();
  const reduceMotion = useReducedMotion();

  const [target, setTarget] = React.useState<ShortenedLink | null>(null);
  const [copiedId, setCopiedId] = React.useState<number | null>(null);
  const [deletingId, setDeletingId] = React.useState<number | null>(null);
  const [deleteError, setDeleteError] = React.useState<string | null>(null);

  const handleCopy = async (link: ShortenedLink) => {
    const ok = await copyToClipboard(link.shortUrl);
    if (!ok) {
      setDeleteError("Your browser blocked the clipboard.");
      return;
    }
    setCopiedId(link.id);
    window.setTimeout(() => setCopiedId((id) => (id === link.id ? null : id)), 1800);
  };

  const handleDelete = async (link: ShortenedLink) => {
    setDeletingId(link.id);
    setDeleteError(null);
    try {
      await remove(link.id);
    } finally {
      setDeletingId(null);
    }
  };

  return (
    <section
      id="analytics"
      aria-labelledby="recent-heading"
      className="relative mx-auto w-full max-w-7xl scroll-mt-24 px-5 pb-24 sm:px-8"
    >
      <div className="flex flex-wrap items-end justify-between gap-4 border-b border-hairline pb-5">
        <div>
          <Badge>Your workspace</Badge>
          <h2
            id="recent-heading"
            className="mt-3 text-[28px] font-semibold tracking-[-0.025em] text-paper sm:text-[34px]"
          >
            Recent links
          </h2>
        </div>

        <div className="flex flex-wrap items-center gap-3">
          <p className="text-sm text-muted">
            {isLoading
              ? "Loading…"
              : links.length > 0
                ? `${links.length} link${links.length === 1 ? "" : "s"}`
                : needsAuth
                  ? "Sign in to see your links"
                  : "Nothing to show yet"}
          </p>
        </div>
      </div>

      {deleteError && (
        <p
          role="alert"
          className="mt-4 rounded-xl border border-rose-400/30 bg-rose-500/10 px-4 py-3 text-[13px] text-rose-200"
        >
          {deleteError}
        </p>
      )}

      {/* --------------------------------- loading ------------------------ */}
      {isLoading && (
        <ul className="mt-6 space-y-3" aria-busy="true">
          {[0, 1, 2].map((row) => (
            <li
              key={row}
              className="h-[92px] animate-pulse rounded-2xl border border-hairline bg-white/[0.03]"
            />
          ))}
        </ul>
      )}

      {/* ---------------------------------- error ------------------------- */}
      {!isLoading && !needsAuth && loadError && (
        <div className="mt-6 rounded-2xl border border-hairline bg-white/[0.03] p-8 text-center">
          <p className="text-sm text-muted">{loadError}</p>
          <Button variant="outline" className="mt-4" onClick={() => void refresh()}>
            Try again
          </Button>
        </div>
      )}

      {/* --------------------------- sign-in required -------------------- */}
      {!isLoading && !loadError && needsAuth && links.length === 0 && (
        <div className="mt-6 rounded-2xl border border-dashed border-hairline bg-white/[0.02] p-10 text-center">
          <span className="mx-auto grid size-11 place-items-center rounded-xl bg-brand/15 text-brand-soft">
            <Link2 className="size-5" />
          </span>
          <p className="mt-4 text-sm font-medium text-paper">
            Your links live in your account
          </p>
          <p className="mx-auto mt-1.5 max-w-md text-[13px] text-muted">
            Sign in before shortening to manage your links later. Guest links
            are available here until you leave this page.
          </p>
        </div>
      )}

      {/* --------------------------------- empty -------------------------- */}
      {!isLoading && !loadError && !needsAuth && links.length === 0 && (
        <div className="mt-6 rounded-2xl border border-dashed border-hairline bg-white/[0.02] p-10 text-center">
          <span className="mx-auto grid size-11 place-items-center rounded-xl bg-brand/15 text-brand-soft">
            <Link2 className="size-5" />
          </span>
          <p className="mt-4 text-sm font-medium text-paper">No links yet</p>
          <p className="mx-auto mt-1.5 max-w-sm text-[13px] text-muted">
            Shorten your first URL above and it will show up here with its
            creation date and destination.
          </p>
        </div>
      )}

      {/* ---------------------------------- list -------------------------- */}
      {!isLoading && !loadError && links.length > 0 && (
        <ul className="mt-6 space-y-3">
          <AnimatePresence initial={false} mode="popLayout">
            {links.map((link) => {
              const copied = copiedId === link.id;
              const deleting = deletingId === link.id;

              return (
                <motion.li
                  key={link.id}
                  layout
                  initial={reduceMotion ? { opacity: 0 } : { opacity: 0, y: 14 }}
                  animate={{ opacity: 1, y: 0 }}
                  exit={
                    reduceMotion
                      ? { opacity: 0 }
                      : { opacity: 0, x: -24, height: 0, marginTop: 0 }
                  }
                  transition={{ duration: 0.3, ease: [0.22, 1, 0.36, 1] }}
                  className="group overflow-hidden rounded-2xl border border-hairline bg-white/[0.03] px-4 py-4 backdrop-blur-xl transition-all duration-300 hover:border-brand/35 hover:bg-white/[0.055] sm:px-5"
                >
                  <div className="flex flex-col gap-4 lg:flex-row lg:items-center">
                    {/* Identity */}
                    <div className="min-w-0 flex-1">
                      <div className="flex flex-wrap items-center gap-x-3 gap-y-1">
                        <a
                          href={link.shortUrl}
                          target="_blank"
                          rel="noopener noreferrer"
                          className="truncate text-[15px] font-semibold tracking-tight text-paper transition-colors hover:text-brand-soft"
                        >
                          {prettyShortUrl(link)}
                        </a>
                        <span
                          className={cn(
                            "rounded-full px-2 py-0.5 text-[11px] font-medium",
                            link.effectiveStatus === "ACTIVE"
                              ? "bg-brand/15 text-brand-soft"
                              : link.effectiveStatus
                                ? "bg-amber-400/15 text-amber-200"
                                : "hidden",
                          )}
                        >
                          {link.effectiveStatus ?? ""}
                        </span>
                      </div>

                      <p
                        className="mt-1 truncate text-[13px] text-muted"
                        title={link.destinationUrl}
                      >
                        {link.destinationUrl}
                      </p>
                    </div>

                    {/* Meta */}
                    <div className="flex shrink-0 flex-wrap items-center gap-x-6 gap-y-2 lg:justify-end">
                      <Meta label="Created" value={relativeTime(link.createdAt)} />
                      <Meta
                        label="Expires"
                        value={
                          link.expiresAt ? new Date(link.expiresAt).toLocaleString() : "Never"
                        }
                      />
                      <time
                        dateTime={link.createdAt}
                        className="hidden text-[13px] text-muted/70 xl:block"
                      >
                        {formatDate(link.createdAt)}
                      </time>
                    </div>

                    {/* Actions */}
                    <div className="flex shrink-0 items-center gap-2 lg:pl-2">
                      <ActionButton
                        label={copied ? "Copied" : "Copy short link"}
                        onClick={() => void handleCopy(link)}
                        disabled={deleting}
                        className={cn(
                          copied &&
                            "border-emerald-400/40 bg-emerald-400/10 text-emerald-300",
                        )}
                      >
                        {copied ? <Check className="size-4" /> : <Copy className="size-4" />}
                      </ActionButton>

                      <QrCodeDialog id={needsAuth ? undefined : link.id}
                        url={link.shortUrl}
                        label={link.shortCode}
                        triggerClassName="grid size-9 place-items-center rounded-lg border border-hairline bg-white/[0.04] text-muted transition-all hover:border-white/25 hover:bg-white/[0.09] hover:text-paper focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-brand-soft"
                      />

                      <ActionButton
                        label={
                          needsAuth ? "Sign in to delete this link" : "Delete link"
                        }
                        onClick={() => setTarget(link)}
                        disabled={deleting || needsAuth}
                        className="hover:border-rose-400/40 hover:bg-rose-500/10 hover:text-rose-300"
                      >
                        {deleting ? (
                          <Loader2 className="size-4 animate-spin" />
                        ) : (
                          <Trash2 className="size-4" />
                        )}
                      </ActionButton>
                    </div>
                  </div>
                </motion.li>
              );
            })}
          </AnimatePresence>
        </ul>
      )}
      {target && <Confirm title="Delete link" description={`Remove ${target.shortUrl}? Its code will stay reserved.`} confirm={() => handleDelete(target)} close={() => setTarget(null)} />}
    </section>
  );
}

function Meta({ label, value }: { label: string; value: string }) {
  return (
    <div className="min-w-[74px]">
      <dt className="text-[10px] font-medium uppercase tracking-[0.14em] text-muted/60">
        {label}
      </dt>
      <dd className="mt-0.5 text-sm font-medium text-paper">{value}</dd>
    </div>
  );
}

function ActionButton({
  label,
  children,
  className,
  ...props
}: React.ButtonHTMLAttributes<HTMLButtonElement> & { label: string }) {
  return (
    <button
      type="button"
      title={label}
      aria-label={label}
      className={cn(
        "grid size-9 place-items-center rounded-lg border border-hairline bg-white/[0.04] text-muted transition-all",
        "hover:border-white/25 hover:bg-white/[0.09] hover:text-paper",
        "focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-brand-soft",
        "disabled:pointer-events-none disabled:opacity-50",
        className,
      )}
      {...props}
    >
      {children}
    </button>
  );
}
