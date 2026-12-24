"use client";

import * as React from "react";
import { AnimatePresence, motion, useReducedMotion } from "framer-motion";
import { Dialog, DialogContent, DialogTitle, DialogDescription, DialogTrigger } from "./ui/dialog";
import { Check, Link2, Loader2, QrCode } from "lucide-react";

import { buildQrCode, getQr, copyToClipboard, stripProtocol } from "@/services/api";
import { Button } from "@/components/ui/button";

interface QrCodeDialogProps {
  /** Absolute short link to encode. */
  url: string;
  id?: number;
  showLabel?: boolean;
  /** Human label, e.g. "gh-repo". */
  label?: string;
  triggerClassName?: string;
}

/**
 * Renders a QR code for a short link. Shared by the shortener panel and the
 * recent-links list so the behaviour is identical in both places.
 */
export default function QrCodeDialog({
  url,
  label,
  triggerClassName,
  id,
  showLabel,
}: QrCodeDialogProps) {
  const [open, setOpen] = React.useState(false);
  const [dataUrl, setDataUrl] = React.useState<string | null>(null);
  const [failed, setFailed] = React.useState(false);
  const [copied, setCopied] = React.useState(false);
  const [copyFailed, setCopyFailed] = React.useState(false);
  const reduceMotion = useReducedMotion();

  React.useEffect(() => {
    if (!open) return;
    let cancelled = false;

    let blob: string | undefined;
    (id ? getQr(id) : buildQrCode(url))
      .then((result) => {
        if (id) blob = result;
        if (!cancelled) setDataUrl(result);
        else if (blob) URL.revokeObjectURL(blob);
      })
      .catch(() => {
        if (!cancelled) setFailed(true);
      });

    return () => {
      cancelled = true;
      if (blob) URL.revokeObjectURL(blob);
    };
  }, [open, url, id]);

  const handleCopy = async () => {
    const ok = await copyToClipboard(url);
    setCopyFailed(!ok);
    if (ok) {
      setCopied(true);
      window.setTimeout(() => setCopied(false), 1800);
    }
  };

  return (
    <Dialog open={open} onOpenChange={setOpen}>
      <DialogTrigger asChild>
        <button
          type="button"
          onClick={() => {
            setDataUrl(null);
            setFailed(false);
            setCopied(false);
            setCopyFailed(false);
          }}
          aria-label={`Show QR code for ${stripProtocol(url)}`}
          className={triggerClassName}
        >
          <QrCode className="size-4" />
          {showLabel && "QR code"}
        </button>
      </DialogTrigger>
      <DialogContent className="glass glow-edge max-w-sm">
        <AnimatePresence>
          <motion.div
            initial={reduceMotion ? { opacity: 0 } : { opacity: 0, scale: 0.94, y: 18 }}
            animate={{ opacity: 1, scale: 1, y: 0 }}
            exit={reduceMotion ? { opacity: 0 } : { opacity: 0, scale: 0.96, y: 10 }}
            transition={{ duration: 0.28, ease: [0.22, 1, 0.36, 1] }}
          >
            <div className="flex items-center gap-2.5">
              <span className="grid size-9 place-items-center rounded-lg bg-brand/15 text-brand-soft">
                <QrCode className="size-4" />
              </span>
              <div>
                <DialogTitle className="text-sm">Scan to open</DialogTitle>
                <DialogDescription className="break-all text-xs">
                  {label ?? stripProtocol(url)}
                </DialogDescription>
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
            {copyFailed && (
              <p role="alert" className="mt-2 text-sm text-rose-200">
                Clipboard blocked. Copy the URL above manually.
              </p>
            )}
            {dataUrl && (
              <a
                className="mt-3 block text-center text-sm text-brand-soft underline"
                href={dataUrl}
                download={`${label || "shortly"}.png`}
              >
                Download PNG
              </a>
            )}
          </motion.div>
        </AnimatePresence>
      </DialogContent>
    </Dialog>
  );
}
