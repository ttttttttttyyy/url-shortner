"use client";

import { useState } from "react";
import { errorMessage } from "@/services/api";
import { Button } from "./ui/button";
import { Dialog, DialogContent, DialogTitle, DialogDescription, DialogFooter } from "./ui/dialog";

export const glass =
  "rounded-2xl border border-white/60 bg-gradient-to-br from-[#F8F2FF]/95 via-[#E9DCFA]/90 to-[#C8AFEA]/90 p-5 text-[#211232] shadow-[0_20px_50px_-20px_rgba(124,58,237,0.38)] backdrop-blur-xl";
export const field =
  "min-w-0 rounded-xl border border-purple-300/50 bg-white/75 px-3 py-2 text-sm text-[#211232] focus:border-brand";
export const action =
  "inline-flex items-center justify-center gap-2 rounded-lg border border-purple-300/60 bg-white/60 px-3 py-2 text-sm font-medium text-[#6d28d9] transition hover:bg-white disabled:opacity-50";

export function Pagination({
  page,
  pages,
  onPage,
}: {
  page: number;
  pages: number;
  onPage: (n: number) => void;
}) {
  if (pages <= 1 && !page) return null;
  return (
    <nav
      aria-label="Pages"
      className="mt-4 flex flex-wrap items-center justify-between gap-2 text-sm"
    >
      <button className={action} disabled={!page} onClick={() => onPage(page - 1)}>
        Previous
      </button>
      <span>
        Page {page + 1} of {Math.max(pages, 1)}
      </span>
      <button className={action} disabled={page + 1 >= pages} onClick={() => onPage(page + 1)}>
        Next
      </button>
    </nav>
  );
}

export function Failure({ error, retry }: { error: string; retry: () => void }) {
  return (
    <p role="alert" className="rounded-xl bg-rose-50 p-3 text-sm text-rose-800">
      {error}{" "}
      <button className="underline" onClick={retry}>
        Try again
      </button>
    </p>
  );
}

export function Confirm({
  title,
  description,
  confirm,
  close,
}: {
  title: string;
  description: string;
  confirm: () => Promise<void>;
  close: () => void;
}) {
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  async function submit() {
    setBusy(true);
    setError("");
    try {
      await confirm();
      close();
    } catch (cause) {
      setError(errorMessage(cause));
      setBusy(false);
    }
  }
  return (
    <Dialog
      open
      onOpenChange={(open) => {
        if (!open && !busy) close();
      }}
    >
      <DialogContent>
        <DialogTitle>{title}?</DialogTitle>
        <DialogDescription className="mt-2 break-words">{description}</DialogDescription>
        {error && (
          <p className="mt-3 text-sm text-rose-300" role="alert">
            {error}
          </p>
        )}
        <DialogFooter>
          <Button variant="outline" disabled={busy} onClick={close}>
            Cancel
          </Button>
          <Button variant="gradient" disabled={busy} onClick={submit}>
            {busy ? "Saving…" : title}
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
