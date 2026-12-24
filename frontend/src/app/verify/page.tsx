"use client";

import { Suspense, useState, type FormEvent } from "react";
import { useSearchParams } from "next/navigation";
import Link from "next/link";
import { Eye, EyeOff } from "lucide-react";
import { ApiError, errorMessage, verifyLink } from "@/services/api";
import { Input } from "@/components/ui/input";
import { Button } from "@/components/ui/button";
import PublicCard from "@/components/PublicCard";

function PasswordGate() {
  const code = useSearchParams().get("code") ?? "";
  const [visible, setVisible] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  if (!/^[A-Za-z0-9_-]{1,32}$/.test(code))
    return <p>Open your protected short link to continue.</p>;

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const password = String(new FormData(event.currentTarget).get("password"));
    if (!password.trim()) return setError("Enter the link password.");
    setBusy(true);
    setError("");
    try {
      const { redirectUrl } = await verifyLink(code, password);
      window.location.replace(redirectUrl);
    } catch (reason) {
      setError(
        reason instanceof ApiError && reason.status === 401
          ? "Incorrect link password. Try again."
          : errorMessage(reason),
      );
      setBusy(false);
    }
  }
  return (
    <>
      <form onSubmit={submit} className="space-y-4">
        <label htmlFor="link-password" className="break-all">
          Password for /{code}
        </label>
        <div className="relative mt-2">
          <Input
            id="link-password"
            type={visible ? "text" : "password"}
            name="password"
            className="pr-12"
            autoComplete="off"
            maxLength={128}
            required
          />
          <button
            type="button"
            className="absolute inset-y-0 right-3"
            aria-label={visible ? "Hide password" : "Show password"}
            onClick={() => setVisible(!visible)}
          >
            {visible ? <EyeOff className="size-5" /> : <Eye className="size-5" />}
          </button>
        </div>
        {error && (
          <p className="text-rose-200" role="alert">
            {error}
          </p>
        )}
        <Button className="w-full" variant="gradient" disabled={busy}>
          {busy ? "Verifying…" : "Continue"}
        </Button>
      </form>
      <Link className="block text-sm text-brand-soft underline" href={`/report?code=${code}`}>
        Report this link
      </Link>
    </>
  );
}

export default function Verify() {
  return (
    <PublicCard title="Password required">
      <Suspense fallback="Loading…">
        <PasswordGate />
      </Suspense>
    </PublicCard>
  );
}
