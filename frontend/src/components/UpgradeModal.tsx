"use client";

import { useState } from "react";
import { Check, Sparkles } from "lucide-react";
import { useResource } from "@/lib/useResource";
import { errorMessage, getPlans, startCheckout } from "@/services/api";
import { useAuth } from "./AuthProvider";
import { Failure } from "./Workspace";
import { Button } from "./ui/button";
import { Dialog, DialogContent, DialogDescription, DialogHeader, DialogTitle } from "./ui/dialog";

export default function UpgradeModal() {
  const { upgradeReason, closeUpgrade } = useAuth();
  const [busy, setBusy] = useState(false);
  return (
    <Dialog
      open={!!upgradeReason}
      onOpenChange={(open) => {
        if (!open && !busy) closeUpgrade();
      }}
    >
      <DialogContent className="max-w-xl border-white/60 bg-gradient-to-br from-[#F8F2FF] via-[#E9DCFA] to-[#C8AFEA] p-6 text-[#211232] shadow-[0_30px_80px_-20px_rgba(88,28,135,0.55)] sm:p-8 [&>button]:text-[#66507f]">
        <DialogHeader>
          <DialogTitle className="flex items-center gap-2 text-[#211232]">
            <Sparkles className="text-brand" /> Choose your tier
          </DialogTitle>
          <DialogDescription className="text-[#5b4779]">
            Compare features and complete your upgrade securely with PayPal.
          </DialogDescription>
        </DialogHeader>
        <Plans busy={busy} setBusy={setBusy} />
      </DialogContent>
    </Dialog>
  );
}

function Plans({ busy, setBusy }: { busy: boolean; setBusy: (value: boolean) => void }) {
  const { user, plan, openAuth, closeUpgrade, planError, reloadPlan } = useAuth();
  const catalogue = useResource(getPlans);
  const [error, setError] = useState("");
  async function checkout() {
    if (!user) {
      closeUpgrade();
      openAuth("signin");
      return;
    }
    setBusy(true);
    setError("");
    try {
      await startCheckout(user.id);
    } catch (cause) {
      setError(errorMessage(cause));
      setBusy(false);
    }
  }
  if (catalogue.error) return <Failure error={catalogue.error} retry={catalogue.reload} />;
  if (planError) return <Failure error={planError} retry={reloadPlan} />;
  if (!catalogue.data || (user && !plan)) return <p role="status">Loading plans…</p>;
  return (
    <>
      <div className="mt-6 grid gap-4 sm:grid-cols-2">
        {catalogue.data.plans.map((offer) => (
          <div
            key={offer.plan}
            className={`flex flex-col rounded-2xl border p-5 ${offer.plan === "FREE" ? "border-purple-300/40 bg-white/55" : "border-brand/50 bg-gradient-to-b from-brand/20 to-glow/10"}`}
          >
            <h3 className="text-sm font-semibold">
              {offer.plan} {plan?.plan === offer.plan && "· Current plan"}
            </h3>
            <p className="my-3 text-xl font-bold">
              {offer.currency} {offer.amount}
            </p>
            <ul className="flex-1 space-y-2 text-sm">
              {offer.features.map((feature) => (
                <li className="flex gap-2" key={feature}>
                  <Check className="mt-0.5 size-4 shrink-0 rounded-full bg-brand p-0.5 text-white" />{" "}
                  {feature}
                </li>
              ))}
            </ul>
            {offer.plan === "PAID" && plan?.plan !== "PAID" && (
              <Button className="mt-5 px-2" variant="gradient" disabled={busy} onClick={checkout}>
                {busy ? "Opening PayPal…" : user ? "Pay with PayPal" : "Sign in to upgrade"}
              </Button>
            )}
          </div>
        ))}
      </div>
      {error && (
        <p role="alert" className="mt-4 rounded-xl bg-rose-50 p-3 text-sm text-rose-800">
          {error}
        </p>
      )}
    </>
  );
}
