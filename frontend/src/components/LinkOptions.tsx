"use client";

import { useState } from "react";
import { Lock } from "lucide-react";
import { useAuth } from "@/components/AuthProvider";
import {
  expiryLimit,
  MAX_ALIAS,
  SHORT_DOMAIN,
  type LinkDetail,
  type UpdateLinkRequest,
} from "@/services/api";

function localTime(iso?: string | null) {
  if (!iso) return "";
  const date = new Date(iso);
  return new Date(date.getTime() - date.getTimezoneOffset() * 60000).toISOString().slice(0, 16);
}

export function readOptions(form: HTMLFormElement, link?: LinkDetail): UpdateLinkRequest {
  const fields = new FormData(form);
  const changes: UpdateLinkRequest = {};
  const alias = String(fields.get("alias") ?? "").trim();
  const password = String(fields.get("password") ?? "");
  const expiry = String(fields.get("expiry") ?? "");
  if (alias && alias !== link?.shortCode) changes.alias = alias;
  if (fields.has("clearPassword")) changes.clearPassword = true;
  else if (password) changes.password = password;
  // Preserve sub-minute precision when an existing expiry was untouched.
  if (expiry !== localTime(link?.expiresAt)) {
    if (expiry) changes.expiresAt = new Date(expiry).toISOString();
    else changes.clearExpiry = true;
  }
  return changes;
}

export default function LinkOptions({
  light = false,
  link,
}: {
  light?: boolean;
  link?: LinkDetail;
}) {
  const { user, plan, planError, reloadPlan, openUpgrade } = useAuth();
  const [clear, setClear] = useState(false);
  const features = plan?.entitlements;
  const input = `mt-1 block h-10 w-full min-w-0 rounded-xl border px-3 text-sm disabled:opacity-60 ${
    light
      ? "border-purple-300/50 bg-white/70 text-[#211232]"
      : "border-hairline bg-white/5 text-paper [color-scheme:dark]"
  }`;
  const fields = (
    <div
      className={`grid min-w-0 gap-4 text-[13px] ${link ? "" : light ? "mt-3 sm:grid-cols-2 xl:grid-cols-3" : "mt-3"}`}
    >
      <label className="min-w-0">
        Custom alias · {SHORT_DOMAIN}/
        <input
          name="alias"
          className={input}
          disabled={!features?.customAliases}
          placeholder={features?.customAliases ? "Optional" : "Locked"}
          defaultValue={link?.shortCode}
          autoCapitalize="none"
          autoComplete="off"
          spellCheck={false}
          maxLength={MAX_ALIAS}
        />
        <span className="text-xs opacity-80">
          1–{MAX_ALIAS} letters or digits; - and _ allowed inside.
        </span>
      </label>
      <label className="min-w-0">
        Expires at · local time
        <input
          className={input}
          name="expiry"
          type="datetime-local"
          defaultValue={localTime(link?.expiresAt)}
        />
        <span className="text-xs opacity-80">
          Within {expiryLimit(!user)} days.{link?.expiresAt ? " Clear to remove." : ""}
        </span>
      </label>
      <div className="min-w-0">
        <label>
          {link?.passwordProtected ? "Change password" : "Password protection"}
          <input
            className={input}
            type="password"
            name="password"
            autoComplete="new-password"
            maxLength={128}
            disabled={clear || !features?.passwordProtection}
            placeholder={
              !features?.passwordProtection
                ? "Locked"
                : link?.passwordProtected
                  ? "Keep current password"
                  : "Optional"
            }
          />
        </label>
        {link?.passwordProtected ? (
          <label className="mt-2 flex items-center gap-2">
            <input
              type="checkbox"
              name="clearPassword"
              checked={clear}
              onChange={(e) => setClear(e.target.checked)}
            />
            Remove password
          </label>
        ) : (
          <span className="text-xs opacity-80">
            {link ? "Maximum 128 bytes" : "At least 8 characters · up to 128 bytes"}
          </span>
        )}
      </div>
      {planError ? (
        <p role="alert" className="col-span-full">
          {planError}{" "}
          <button type="button" className="underline" onClick={reloadPlan}>
            Retry plan check
          </button>
        </p>
      ) : user && !plan ? (
        <p role="status">Checking plan…</p>
      ) : (
        (!features?.customAliases || !features.passwordProtection) && (
          <button
            type="button"
            className="col-span-full flex items-center gap-2 text-left font-medium underline"
            onClick={() => openUpgrade("plan")}
          >
            <Lock className="size-3.5" /> Compare plans &amp; upgrade
          </button>
        )
      )}
    </div>
  );
  if (link) return fields;
  return (
    <details className="col-span-full min-w-0 flex-1">
      <summary className="cursor-pointer py-2 text-sm font-medium">Advanced options</summary>
      {fields}
    </details>
  );
}
