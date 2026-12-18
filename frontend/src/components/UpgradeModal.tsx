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
 * "Choose your tier" prompt, styled to match the dashboard's pearl-lavender
 * glass cards. Opened when a signed-in account tries to use a paid feature
 * it does not have yet.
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
      <DialogContent className="max-w-xl border-white/60 bg-gradient-to-br from-[#F8F2FF] via-[#E9DCFA] to-[#C8AFEA] p-6 text-[#211232] shadow-[0_30px_80px_-20px_rgba(88,28,135,0.55),inset_0_1px_0_rgba(255,255,255,0.75)] backdrop-blur-xl sm:p-8 [&>button]:text-[#66507f] [&>button:hover]:text-[#211232]">
        <DialogHeader className="gap-2.5">
          <DialogTitle className="flex items-center gap-2.5 text-[#211232]">
            <span className="grid size-10 shrink-0 place-items-center rounded-xl bg-gradient-to-br from-[#9147ff] to-[#d946ef] text-white shadow-[0_10px_22px_-8px_rgba(217,70,239,0.7)]">
              <Sparkles className="size-5" aria-hidden="true" />
            </span>
            Choose your tier
          </DialogTitle>
          <DialogDescription className="text-[#5b4779]">
            {(upgradeReason && REASON_COPY[upgradeReason]) ||
              "Pick a tier to unlock the paid features."}
            {user?.planTier ? ` You are currently on the ${user.planTier} plan.` : ""}
          </DialogDescription>
        </DialogHeader>

        <div className="mt-7 grid items-stretch gap-4 sm:grid-cols-2">
          {/* ---------------------------------------------------------- free */}
          <div className="flex flex-col rounded-2xl border border-purple-300/40 bg-white/55 p-5 backdrop-blur-sm">
            <div className="flex items-center justify-between gap-3">
              <span className="text-sm font-semibold text-[#211232]">Free</span>
              <span className="rounded-full border border-purple-300/50 bg-white/70 px-2 py-0.5 text-[11px] font-medium text-[#66507f]">
                {isPaid ? "Included" : "Current plan"}
              </span>
            </div>
            <ul className="mt-4 flex-1 grid content-start gap-2.5">
              {FREE_FEATURES.map((feature) => (
                <FeatureLine key={feature} muted>
                  {feature}
                </FeatureLine>
              ))}
            </ul>
            {!isPaid && (
              <p className="mt-5 text-center text-[12px] font-medium text-[#7a6896]">
                You&apos;re on this one
              </p>
            )}
          </div>

          {/* ---------------------------------------------------------- paid */}
          <div
            className={cn(
              "flex flex-col rounded-2xl border border-brand/50 bg-gradient-to-b from-[#9147ff]/20 to-[#d946ef]/12 p-5 shadow-[0_18px_40px_-16px_rgba(168,85,247,0.55),inset_0_1px_0_rgba(255,255,255,0.6)] backdrop-blur-sm",
            )}
          >
            <div className="flex items-center justify-between gap-3">
              <span className="flex items-center gap-1.5 text-sm font-semibold text-[#211232]">
                <Lock className="size-3.5 text-brand" aria-hidden="true" />
                Paid
              </span>
              <span
                className={cn(
                  "rounded-full px-2 py-0.5 text-[11px] font-semibold",
                  isPaid
                    ? "bg-emerald-500 text-white"
                    : "bg-gradient-to-r from-[#9147ff] to-[#d946ef] text-white",
                )}
              >
                {isPaid ? "Active" : "Unlock all"}
              </span>
            </div>
            <ul className="mt-4 flex-1 grid content-start gap-2.5">
              {PAID_FEATURES.map((feature) => (
                <FeatureLine key={feature}>{feature}</FeatureLine>
              ))}
            </ul>

            {isPaid ? (
              <p className="mt-5 text-center text-[12px] font-medium text-[#6d28d9]">
                Active on your account
              </p>
            ) : (
              <Button
                variant="gradient"
                className="mt-5 h-11 w-full shadow-[0_14px_30px_-10px_rgba(217,70,239,0.75)]"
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
            className="mt-4 rounded-xl border border-amber-300/70 bg-amber-50/80 px-3.5 py-3 text-[13px] leading-relaxed text-amber-800"
          >
            Billing isn&apos;t connected yet. The backend has no checkout
            endpoint, so a tier can&apos;t be activated from here — custom
            aliases unlock the moment one exists.
          </p>
        )}

        <DialogFooter className="mt-7">
          <Button
            variant="outline"
            onClick={closeUpgrade}
            className="border-purple-300/60 bg-white/55 px-6 text-[#6d28d9] backdrop-blur-sm hover:bg-white/80 hover:text-[#581c87]"
          >
            {checkoutNote ? "Close" : "Maybe later"}
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}

function FeatureLine({
  children,
  muted = false,
}: {
  children: React.ReactNode;
  muted?: boolean;
}) {
  return (
    <li
      className={cn(
        "flex items-start gap-2.5 text-sm leading-relaxed",
        muted ? "text-[#66507f]" : "text-[#211232]/85",
      )}
    >
      <span className="mt-0.5 grid size-4 shrink-0 place-items-center rounded-full bg-gradient-to-br from-[#9147ff] to-[#d946ef]">
        <Check className="size-2.5 text-white" strokeWidth={3.5} aria-hidden="true" />
      </span>
      {children}
    </li>
  );
}
