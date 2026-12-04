"use client";

import * as React from "react";
import { AnimatePresence, motion, useReducedMotion } from "framer-motion";
import { Loader2, QrCode, X } from "lucide-react";

import { buildQrCode, copyToClipboard, stripProtocol } from "@/services/api";
import { Button } from "@/components/ui/button";
import { Check, Link2 } from "lucide-react";

interface QrCodeDialogProps {
  /** Absolute short link to encode. */
  url: string;
  /** Human label, e.g. "gh-repo". */
  label?: string;
  triggerClassName?: string;
}

/**
 * Renders a QR code for a short link. Shared by the shortener panel and the
 * recent-links list so the behaviour is identical in both places.
 */
export default function QrCodeDialog({ url, label, triggerClassName }: QrCodeDialogProps) {
  const [open, setOpen] = React.useState(false);
  const [dataUrl, setDataUrl] = React.useState<string | null>(null);
  const [failed, setFailed] = React.useState(false);
  const [copied, setCopied] = React.useState(false);
  const closeRef = React.useRef<HTMLButtonElement>(null);
  const reduceMotion = useReducedMotion();

  React.useEffect(() => {
    if (!open) return;
    let cancelled = false;

    buildQrCode(url)
      .then((result) => {
        if (!cancelled) setDataUrl(result);
      })
      .catch(() => {
        if (!cancelled) setFailed(true);
      });

    return () => {
      cancelled = true;
    };
  }, [open, url]);

  React.useEffect(() => {
    if (!open) return;

    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key === "Escape") setOpen(false);
    };
    document.addEventListener("keydown", onKeyDown);
    document.body.style.overflow = "hidden";
    closeRef.current?.focus();

    return () => {
      document.removeEventListener("keydown", onKeyDown);
      document.body.style.overflow = "";
    };
  }, [open]);

  const handleCopy = async () => {
    const ok = await copyToClipboard(url);
    if (ok) {
      setCopied(true);
      window.setTimeout(() => setCopied(false), 1800);
    }
  };

  return (
    <>
      <button
        type="button"
        onClick={() => {
          setDataUrl(null);
          setFailed(false);
          setCopied(false);
          setOpen(true);
        }}
        aria-label={`Show QR code for ${stripProtocol(url)}`}
        className={triggerClassName}
      >
        <QrCode className="size-4" />
      </button>

      <AnimatePresence>
        {open && (
          <div className="fixed inset-0 z-[100] flex items-center justify-center p-4">
            <motion.div
              initial={{ opacity: 0 }}
              animate={{ opacity: 1 }}
              exit={{ opacity: 0 }}
              transition={{ duration: 0.22 }}
              className="absolute inset-0 bg-ink/80 backdrop-blur-md"
              onClick={() => setOpen(false)}
              aria-hidden="true"
            />

            <motion.div
              role="dialog"
              aria-modal="true"
              aria-label={`QR code for ${label ?? "short link"}`}
              initial={reduceMotion ? { opacity: 0 } : { opacity: 0, scale: 0.94, y: 18 }}
              animate={{ opacity: 1, scale: 1, y: 0 }}
              exit={reduceMotion ? { opacity: 0 } : { opacity: 0, scale: 0.96, y: 10 }}
              transition={{ duration: 0.28, ease: [0.22, 1, 0.36, 1] }}
              className="glass glow-edge relative w-full max-w-sm rounded-2xl p-6"
            >
              <button
                ref={closeRef}
                type="button"
                onClick={() => setOpen(false)}
                aria-label="Close QR code"
                className="absolute right-4 top-4 grid size-9 place-items-center rounded-lg text-muted transition-colors hover:bg-white/10 hover:text-paper"
              >
                <X className="size-4" />
              </button>

              <div className="flex items-center gap-2.5">
                <span className="grid size-9 place-items-center rounded-lg bg-brand/15 text-brand-soft">
                  <QrCode className="size-4" />
                </span>
                <div>
                  <p className="text-sm font-semibold text-paper">Scan to open</p>
                  <p className="text-xs text-muted">{label ?? stripProtocol(url)}</p>
                </div>
              </div>

              <div className="mt-5 grid aspect-square place-items-center rounded-xl border border-hairline bg-white p-4">
                {dataUrl ? (
                  // eslint-disable-next-line @next/next/no-img-element
                  <img
                    src={dataUrl}
                    alt={`QR code for ${url}`}
                    className="h-full w-full object-contain"
                  />
                ) : failed ? (
                  <p className="px-4 text-center text-sm text-muted">
                    The QR code could not be generated for this link.
                  </p>
                ) : (
                  <span className="flex flex-col items-center gap-2 text-sm text-muted">
                    <Loader2 className="size-5 animate-spin text-brand-soft" />
                    Generating…
                  </span>
                )}
              </div>

              <div className="mt-4 truncate rounded-lg border border-hairline bg-white/[0.04] px-3 py-2 text-center text-xs text-muted">
                {stripProtocol(url)}
              </div>

              <Button
                variant={copied ? "subtle" : "gradient"}
                className="mt-3 w-full"
                onClick={handleCopy}
              >
                {copied ? (
                  <>
                    <Check className="size-4" /> Copied
                  </>
                ) : (
                  <>
                    <Link2 className="size-4" /> Copy link
                  </>
                )}
              </Button>
            </motion.div>
          </div>
        )}
      </AnimatePresence>
    </>
  );
}
