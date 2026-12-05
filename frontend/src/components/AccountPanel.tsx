"use client";

import * as React from "react";
import {
  BadgeCheck,
  KeyRound,
  Loader2,
  Lock,
  Save,
  UserRound,
} from "lucide-react";

import {
  ApiError,
  changePassword,
  formatDate,
  updateProfile,
  type UserProfile,
} from "@/services/api";
import { useAuth } from "@/components/AuthProvider";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { cn } from "@/lib/utils";

/**
 * Account section of the dashboard: what the backend holds, plus the two
 * forms that change it.
 *
 * Both forms submit for real. The backend does not map these routes yet
 * (`AuthController` exposes only register / login / refresh / logout / me), so
 * a save today comes back as `405` / `404` and that reply is what appears —
 * the form never reports a change that was not written.
 */
export default function AccountPanel({ user }: { user: UserProfile }) {
  return (
    <section
      id="account"
      aria-labelledby="account-heading"
      className="scroll-mt-24"
    >
      <div className="flex flex-wrap items-end justify-between gap-4 border-b border-hairline pb-5">
        <div>
          <span className="rounded-full border border-hairline bg-white/[0.05] px-3 py-1 text-[11px] font-medium uppercase tracking-[0.14em] text-muted">
            Settings
          </span>
          <h2
            id="account-heading"
            className="mt-3 text-[26px] font-semibold tracking-[-0.025em] text-paper sm:text-[30px]"
          >
            Account
          </h2>
        </div>
        <p className="max-w-md text-sm text-muted">
          Your account as the backend holds it. Saving a change sends it to the
          server and shows the server&apos;s own reply.
        </p>
      </div>

      {/* ------------------------------------- read-only facts ---------- */}
      <dl className="mt-6 grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
        <Fact label="Email" value={user.email} />
        <Fact
          label="Display name"
          value={user.displayName?.trim() || "Not set"}
        />
        <Fact label="Role" value={user.role} />
        <Fact label="Plan" value={user.planTier} highlight />
        <Fact
          label="Email verified"
          value={user.emailVerified ? "Verified" : "Not verified"}
        />
        <Fact label="Member since" value={formatDate(user.createdAt)} />
      </dl>

      <div className="mt-6 grid gap-4 lg:grid-cols-2">
        <ProfileForm user={user} />
        <PasswordForm />
      </div>
    </section>
  );
}

function Fact({
  label,
  value,
  highlight = false,
}: {
  label: string;
  value: string;
  highlight?: boolean;
}) {
  return (
    <div className="rounded-2xl border border-hairline bg-white/[0.03] px-4 py-3.5 backdrop-blur-xl">
      <dt className="text-[10px] font-medium uppercase tracking-[0.14em] text-muted/60">
        {label}
      </dt>
      <dd
        className={cn(
          "mt-1 truncate text-sm font-medium",
          highlight ? "text-brand-soft" : "text-paper",
        )}
        title={value}
      >
        {value}
      </dd>
    </div>
  );
}

/* -------------------------------------------------------------------------- */
/* Profile                                                                     */
/* -------------------------------------------------------------------------- */

function ProfileForm({ user }: { user: UserProfile }) {
  const { updateUser } = useAuth();

  const [displayName, setDisplayName] = React.useState(user.displayName ?? "");
  const [email, setEmail] = React.useState(user.email);
  const [error, setError] = React.useState<string | null>(null);
  const [saved, setSaved] = React.useState(false);
  const [submitting, setSubmitting] = React.useState(false);

  const dirty =
    displayName.trim() !== (user.displayName ?? "").trim() ||
    email.trim() !== user.email;

  const handleSubmit = async (event: React.FormEvent) => {
    event.preventDefault();
    if (submitting || !dirty) return;

    setError(null);
    setSaved(false);
    setSubmitting(true);
    try {
      /* Only a profile the backend itself returned is adopted, so the navbar
         chip and these fields pick the change up without a reload. */
      const profile = await updateProfile({ email, displayName });
      updateUser(profile);
      setSaved(true);
    } catch (cause) {
      setError(
        cause instanceof ApiError
          ? cause.message
          : "Your profile could not be updated.",
      );
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <form
      onSubmit={handleSubmit}
      noValidate
      className="rounded-2xl border border-hairline bg-white/[0.03] p-5 backdrop-blur-xl"
    >
      <h3 className="flex items-center gap-2 text-sm font-semibold text-paper">
        <UserRound className="size-4 text-brand-soft" aria-hidden="true" />
        Profile
      </h3>

      <div className="mt-4 grid gap-4">
        <div className="grid gap-1.5">
          <Label htmlFor="profile-name">
            Display name{" "}
            <span className="font-normal text-muted/70">(optional)</span>
          </Label>
          <Input
            id="profile-name"
            autoComplete="name"
            maxLength={80}
            placeholder="Alex"
            value={displayName}
            onChange={(event) => {
              setDisplayName(event.target.value);
              setSaved(false);
            }}
          />
        </div>

        <div className="grid gap-1.5">
          <Label htmlFor="profile-email">Email</Label>
          <Input
            id="profile-email"
            type="email"
            inputMode="email"
            autoComplete="email"
            placeholder="you@example.com"
            value={email}
            onChange={(event) => {
              setEmail(event.target.value);
              setSaved(false);
            }}
            required
          />
        </div>
      </div>

      {error && (
        <p
          role="alert"
          className="mt-4 rounded-xl border border-rose-400/30 bg-rose-500/10 px-3.5 py-3 text-[13px] leading-relaxed text-rose-200"
        >
          {error}
        </p>
      )}

      {saved && !error && (
        <p
          role="status"
          className="mt-4 rounded-xl border border-emerald-400/30 bg-emerald-500/10 px-3.5 py-3 text-[13px] text-emerald-200"
        >
          Profile saved.
        </p>
      )}

      <div className="mt-4 flex items-center gap-3">
        <Button
          type="submit"
          variant="gradient"
          disabled={submitting || !dirty}
        >
          {submitting && <Loader2 className="size-4 animate-spin" />}
          <Save className="size-4" aria-hidden="true" />
          Save changes
        </Button>
        {!dirty && (
          <span className="text-[12px] text-muted/70">Nothing to save yet</span>
        )}
      </div>
    </form>
  );
}

/* -------------------------------------------------------------------------- */
/* Password                                                                    */
/* -------------------------------------------------------------------------- */

function PasswordForm() {
  const [currentPassword, setCurrentPassword] = React.useState("");
  const [newPassword, setNewPassword] = React.useState("");
  const [confirmPassword, setConfirmPassword] = React.useState("");
  const [error, setError] = React.useState<string | null>(null);
  const [saved, setSaved] = React.useState(false);
  const [submitting, setSubmitting] = React.useState(false);

  const ready =
    currentPassword.length > 0 && newPassword.length > 0 && !submitting;

  const handleSubmit = async (event: React.FormEvent) => {
    event.preventDefault();
    if (!ready) return;

    setError(null);
    setSaved(false);

    if (newPassword !== confirmPassword) {
      setError("Both new passwords must match.");
      return;
    }

    setSubmitting(true);
    try {
      await changePassword(currentPassword, newPassword);
      setCurrentPassword("");
      setNewPassword("");
      setConfirmPassword("");
      setSaved(true);
    } catch (cause) {
      setError(
        cause instanceof ApiError
          ? cause.message
          : "Your password could not be changed.",
      );
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <form
      onSubmit={handleSubmit}
      noValidate
      className="rounded-2xl border border-hairline bg-white/[0.03] p-5 backdrop-blur-xl"
    >
      <h3 className="flex items-center gap-2 text-sm font-semibold text-paper">
        <KeyRound className="size-4 text-brand-soft" aria-hidden="true" />
        Password
      </h3>

      <div className="mt-4 grid gap-4">
        <div className="grid gap-1.5">
          <Label htmlFor="password-current">Current password</Label>
          <Input
            id="password-current"
            type="password"
            autoComplete="current-password"
            placeholder="••••••••"
            value={currentPassword}
            onChange={(event) => {
              setCurrentPassword(event.target.value);
              setSaved(false);
            }}
            required
          />
        </div>

        <div className="grid gap-1.5">
          <div className="flex items-baseline justify-between gap-3">
            <Label htmlFor="password-new">New password</Label>
            <span className="text-[12px] text-muted/70">8–72 characters</span>
          </div>
          <Input
            id="password-new"
            type="password"
            autoComplete="new-password"
            placeholder="••••••••"
            minLength={8}
            maxLength={72}
            value={newPassword}
            onChange={(event) => {
              setNewPassword(event.target.value);
              setSaved(false);
            }}
            required
          />
        </div>

        <div className="grid gap-1.5">
          <Label htmlFor="password-confirm">Confirm new password</Label>
          <Input
            id="password-confirm"
            type="password"
            autoComplete="new-password"
            placeholder="••••••••"
            minLength={8}
            maxLength={72}
            value={confirmPassword}
            onChange={(event) => {
              setConfirmPassword(event.target.value);
              setSaved(false);
            }}
            required
          />
        </div>
      </div>

      {error && (
        <p
          role="alert"
          className="mt-4 rounded-xl border border-rose-400/30 bg-rose-500/10 px-3.5 py-3 text-[13px] leading-relaxed text-rose-200"
        >
          {error}
        </p>
      )}

      {saved && !error && (
        <p
          role="status"
          className="mt-4 flex items-start gap-2 rounded-xl border border-emerald-400/30 bg-emerald-500/10 px-3.5 py-3 text-[13px] text-emerald-200"
        >
          <BadgeCheck className="mt-0.5 size-4 shrink-0" aria-hidden="true" />
          Password changed.
        </p>
      )}

      <div className="mt-4 flex items-center gap-3">
        <Button type="submit" variant="outline" disabled={!ready}>
          {submitting && <Loader2 className="size-4 animate-spin" />}
          <Lock className="size-4" aria-hidden="true" />
          Change password
        </Button>
      </div>
    </form>
  );
}
