"use client";

import { Suspense, useState, type FormEvent } from "react";
import { useRouter, useSearchParams } from "next/navigation";
import GoBackButton from "@/components/GoBackButton";
import { useAuth } from "@/components/AuthProvider";
import { errorMessage, reportLink, reportReasons } from "@/services/api";
import { Input } from "@/components/ui/input";
import { Button } from "@/components/ui/button";
import PublicCard from "@/components/PublicCard";

function ReportForm() {
  const router = useRouter();
  const code = useSearchParams().get("code") ?? "";
  const { status } = useAuth();
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");
  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const values = new FormData(event.currentTarget);
    setBusy(true);
    setError("");
    try {
      const result = await reportLink(
        String(values.get("link")),
        String(values.get("reason")),
        String(values.get("details")),
      );
      setNotice(
        result.status === "ALREADY_REPORTED"
          ? "We already received a report for this link from your network in the last 24 hours."
          : "Thank you. Your report has been submitted for review.",
      );
    } catch (cause) {
      setError(errorMessage(cause));
    } finally {
      setBusy(false);
    }
  }
  if (notice) {
    return (
      <div className="grid gap-4">
        <p role="status">{notice}</p>
        <Button
          type="button"
          variant="gradient"
          onClick={() => {
            if (code) router.replace("/report", { scroll: false });
            setNotice("");
          }}
        >
          Send another report
        </Button>
      </div>
    );
  }
  return (
    <form onSubmit={submit} className="grid gap-4 text-sm">
      <label>
        Shortly URL or code
        <Input
          key={code}
          className="mt-1"
          name="link"
          required
          defaultValue={code}
          autoCapitalize="none"
          spellCheck={false}
        />
      </label>
      <label>
        Reason
        <select
          className="mt-1 block w-full rounded-xl border border-hairline bg-surface p-3"
          name="reason"
          required
          defaultValue=""
        >
          <option disabled value="">
            Choose a reason
          </option>
          {Object.entries(reportReasons).map(([value, label]) => (
            <option value={value} key={value}>
              {label}
            </option>
          ))}
        </select>
      </label>
      <label>
        Details (optional, up to 1,000 characters)
        <textarea
          className="mt-1 block w-full rounded-xl border border-hairline bg-white/5 p-3"
          name="details"
          rows={4}
          maxLength={1000}
        />
      </label>
      {error && (
        <p role="alert" className="text-rose-200">
          {error}
        </p>
      )}
      <Button variant="gradient" disabled={busy || status === "loading"}>
        {busy ? "Submitting…" : "Submit report"}
      </Button>
    </form>
  );
}

export default function Report() {
  return (
    <PublicCard title="Report a suspicious link" headerAction={<GoBackButton />}>
      <Suspense fallback="Loading…">
        <ReportForm />
      </Suspense>
    </PublicCard>
  );
}
