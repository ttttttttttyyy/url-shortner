"use client";

import { Suspense, useCallback } from "react";
import { useSearchParams } from "next/navigation";
import Link from "next/link";
import { captureCheckout } from "@/services/api";
import { useResource } from "@/lib/useResource";
import { useAuth } from "@/components/AuthProvider";
import PublicCard from "@/components/PublicCard";
import { Button } from "@/components/ui/button";

function Return() {
  const order = useSearchParams().get("token");
  const { user, status, openAuth, syncSubscription } = useAuth();
  const buyer = user?.id;
  const confirm = useCallback(
    async (signal: AbortSignal) => {
      if (!buyer || !order) return;
      await captureCheckout(order, buyer);
      signal.throwIfAborted();
      await syncSubscription(buyer);
      return true;
    },
    [buyer, order, syncSubscription],
  );
  const payment = useResource(buyer && order ? confirm : null);
  return (
    <PublicCard title={payment.data ? "Paid plan activated" : "PayPal checkout"}>
      {!order ? (
        <p role="alert">Missing PayPal order token. Return from the PayPal approval page.</p>
      ) : status === "loading" ? (
        <p role="status">Restoring your session…</p>
      ) : !user ? (
        <Button onClick={() => openAuth("signin")}>Sign in to finish checkout</Button>
      ) : payment.error ? (
        <>
          <p role="alert" className="text-rose-200">
            {payment.error}
          </p>
          <p className="text-sm text-muted">Check your account before starting another payment.</p>
          <Button onClick={payment.reload}>Retry confirmation</Button>
        </>
      ) : payment.data ? (
        <p role="status">Your payment is confirmed. Your paid features are ready.</p>
      ) : (
        <p role="status">Confirming your payment and subscription…</p>
      )}
      {!payment.loading && (
        <Link href="/dashboard" className="block text-brand-soft underline">
          Go to dashboard
        </Link>
      )}
    </PublicCard>
  );
}

export default function Page() {
  return (
    <Suspense fallback={<p role="status">Loading checkout…</p>}>
      <Return />
    </Suspense>
  );
}
