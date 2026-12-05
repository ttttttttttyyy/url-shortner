"use client";

import * as React from "react";
import { Check, Lock, Sparkles } from "lucide-react";

import { useAuth } from "@/components/AuthProvider";
import { Button } from "@/components/ui/button";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { cn } from "@/lib/utils";

const REASON_COPY: Record<string, string> = {
  alias: "Custom aliases are a paid feature — pick a tier to put your own name in a short link.",
  analytics:
    "Country, device and referrer breakdowns are a paid feature — pick a tier to unlock them.",
};

const PAID_FEATURES = [
  "Custom aliases — your own name in the URL",
  "Country, device and referrer analytics",
  "Password-protected links",
  "Longer link expiry",
];

const FREE_FEATURES = [
  "Random short codes",
  "Every link you make, in one list",
  "Basic click totals",
];

/**
 * "Choose your tier" prompt. Opened when a signed-in account tries to use a
 * paid feature it does not have yet.
 *
 * The backend exposes no checkout endpoint, so choosing a tier says so
 * plainly instead of pretending an upgrade happened.
 */
export default function UpgradeModal() {
  const { user, upgradeReason, closeUpgrade } = useAuth();
  const [checkoutNote, setCheckoutNote] = React.useState(false);

  const isPaid = user?.planTier === "PAID";

  return (
    <Dialog
      open={upgradeReason !== null}
      onOpenChange={(open) => {
        if (!open) {
          closeUpgrade();
          setCheckoutNote(false);
        }
      }}
    >
      <DialogContent className="max-w-lg">
        <DialogHeader>
          <DialogTitle className="flex items-center gap-2">
            <Sparkles className="size-5 text-brand-soft" aria-hidden="true" />
            Choose your tier
          </DialogTitle>
          <DialogDescription>
            {(upgradeReason && REASON_COPY[upgradeReason]) ||
              "Pick a tier to unlock the paid features."}
            {user?.planTier ? ` You are currently on the ${user.planTier} plan.` : ""}
          </DialogDescription>
        </DialogHeader>

        <div className="mt-5 grid gap-3">
          {/* ---------------------------------------------------------- free */}
          <div className="rounded-2xl border border-hairline bg-white/[0.03] p-4">
            <div className="flex items-center justify-between gap-3">
              <span className="text-sm font-semibold text-paper">Free</span>
              <span className="rounded-full bg-white/[0.07] px-2.5 py-1 text-[11px] font-medium text-muted">
                {isPaid ? "Included" : "Your current plan"}
              </span>
            </div>
            <ul className="mt-3 grid gap-1.5">
              {FREE_FEATURES.map((feature) => (
                <li
                  key={feature}
                  className="flex items-start gap-2 text-[13px] text-muted"
                >
                  <Check className="mt-0.5 size-3.5 shrink-0 text-brand-soft" />
                  {feature}
                </li>
              ))}
            </ul>
          </div>

          {/* ---------------------------------------------------------- paid */}
          <div
            className={cn(
              "rounded-2xl border p-4",
              isPaid
                ? "border-brand/35 bg-brand/[0.08]"
                : "border-brand/30 bg-brand/[0.05]",
            )}
          >
            <div className="flex items-center justify-between gap-3">
              <span className="flex items-center gap-2 text-sm font-semibold text-paper">
                <Lock className="size-3.5 text-brand-soft" aria-hidden="true" />
                Paid
              </span>
              <span className="rounded-full bg-brand/20 px-2.5 py-1 text-[11px] font-semibold text-brand-soft">
                {isPaid ? "Active" : "Locked"}
              </span>
            </div>
            <ul className="mt-3 grid gap-1.5">
              {PAID_FEATURES.map((feature) => (
                <li
                  key={feature}
                  className="flex items-start gap-2 text-[13px] text-paper/85"
                >
                  <Check className="mt-0.5 size-3.5 shrink-0 text-brand-soft" />
                  {feature}
                </li>
              ))}
            </ul>

            {!isPaid && (
              <Button
                variant="gradient"
                className="mt-4 w-full"
                onClick={() => setCheckoutNote(true)}
              >
                Choose this tier
              </Button>
            )}
          </div>
        </div>

        {checkoutNote && (
          <p
            role="alert"
            className="mt-4 rounded-xl border border-amber-400/30 bg-amber-400/10 px-3.5 py-3 text-[13px] text-amber-100"
          >
            Billing isn&apos;t connected yet. The backend has no checkout
            endpoint, so a tier can&apos;t be activated from here — custom
            aliases unlock the moment one exists.
          </p>
        )}

        <DialogFooter>
          <Button variant="outline" onClick={closeUpgrade}>
            {checkoutNote ? "Close" : "Maybe later"}
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
