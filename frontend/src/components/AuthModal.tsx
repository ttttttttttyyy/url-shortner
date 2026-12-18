"use client";

import * as React from "react";
import { ArrowLeft, Loader2, MailCheck } from "lucide-react";

import {
  ApiError,
  confirmPasswordReset,
  requestPasswordReset,
  resendPasswordReset,
  resendVerificationCode,
  type SignUpInput,
} from "@/services/api";
import { useAuth, type AuthIntent, type AuthMode } from "@/components/AuthProvider";
import { Button } from "@/components/ui/button";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { VerificationCodeInput } from "@/components/ui/verification-code-input";

const HEADING: Record<AuthMode, string> = {
  signin: "Welcome back",
  signup: "Create your account",
  forgot: "Reset your password",
};

const DEFAULT_COPY: Record<AuthMode, string> = {
  signin: "Sign in to keep every link you make in one account.",
  signup: "A free account keeps your links, clicks and settings in one place.",
  forgot: "We'll email you a 6-digit code to set a new password.",
};

/** Extra sentence shown when the dialog was opened for a specific reason. */
const INTENT_COPY: Partial<Record<AuthIntent, string>> = {
  alias: "Sign in first — then you can put your own name in a short link.",
  track: "Sign in to track and manage your links.",
  links: "Sign in to see the links saved to your account.",
  dashboard: "Sign in to open your dashboard and see how your links perform.",
};

type Step = "credentials" | "code" | "request" | "confirm" | "done";

/**
 * Pop-up sign in / sign up / password reset. Mounted once by `<AuthProvider>`
 * and opened from the navbar or from a gated control.
 */
export default function AuthModal() {
  const { authMode, authIntent, closeAuth } = useAuth();
  const mode: AuthMode = authMode ?? "signin";

  return (
    <Dialog
      open={authMode !== null}
      onOpenChange={(open) => {
        if (!open) closeAuth();
      }}
    >
      <DialogContent>
        <DialogHeader>
          <DialogTitle>{HEADING[mode]}</DialogTitle>
          <DialogDescription>
            {authIntent === "nav" || mode === "forgot"
              ? DEFAULT_COPY[mode]
              : (INTENT_COPY[authIntent] ?? DEFAULT_COPY[mode])}
          </DialogDescription>
        </DialogHeader>

        {/* Keyed by mode so switching flows resets every field instead of
            carrying values across. */}
        {authMode && <AuthForm key={authMode} mode={authMode} />}
      </DialogContent>
    </Dialog>
  );
}

function AuthForm({ mode }: { mode: AuthMode }) {
  const { signIn, signUp, verifySignUp, openAuth, authIntent } = useAuth();

  const [step, setStep] = React.useState<Step>(
    mode === "forgot" ? "request" : "credentials",
  );
  const [email, setEmail] = React.useState("");
  const [password, setPassword] = React.useState("");
  const [displayName, setDisplayName] = React.useState("");
  const [code, setCode] = React.useState("");
  const [newPassword, setNewPassword] = React.useState("");
  const [confirmPassword, setConfirmPassword] = React.useState("");
  const [error, setError] = React.useState<string | null>(null);
  // Only a rejected code turns the boxes red — not e.g. a password mismatch.
  const [codeInvalid, setCodeInvalid] = React.useState(false);
  const [info, setInfo] = React.useState<string | null>(null);
  const [submitting, setSubmitting] = React.useState(false);
  const [sending, setSending] = React.useState(false);

  const isSignUp = mode === "signup";
  const isForgot = mode === "forgot";
  const showCredentials = step === "credentials";
  const showSignupCode = isSignUp && step === "code";
  const showResetRequest = isForgot && step === "request";
  const showResetConfirm = isForgot && step === "confirm";

  const failure = (cause: unknown, fallback: string) => {
    setError(
      cause instanceof ApiError ? cause.message : fallback,
    );
  };

  const handleSubmit = async (event: React.FormEvent) => {
    event.preventDefault();
    if (submitting) return;

    setError(null);
    setInfo(null);
    setSubmitting(true);
    try {
      if (showCredentials && isSignUp) {
        const input: SignUpInput = { email, password, displayName };
        await signUp(input);
        setPassword("");
        setCode("");
        setCodeInvalid(false);
        setStep("code");
      } else if (showCredentials) {
        await signIn(email, password);
      } else if (showSignupCode) {
        await verifySignUp(email, code);
      } else if (showResetRequest) {
        await requestPasswordReset(email);
        setStep("confirm");
        setInfo(
          "If an account exists for that email, a 6-digit code is on its way.",
        );
      } else if (showResetConfirm) {
        if (newPassword !== confirmPassword) {
          setError("Both new passwords must match.");
          return;
        }
        await confirmPasswordReset({ email, code, newPassword });
        setCode("");
        setNewPassword("");
        setConfirmPassword("");
        setStep("done");
      }
    } catch (cause) {
      if (showSignupCode || showResetConfirm) setCodeInvalid(true);
      failure(cause, "Something went wrong. Please try again.");
    } finally {
      setSubmitting(false);
    }
  };

  const handleResend = async (kind: "signup" | "reset") => {
    if (sending) return;
    setError(null);
    setInfo(null);
    setSending(true);
    try {
      if (kind === "signup") await resendVerificationCode(email);
      else await resendPasswordReset(email);
      setInfo("A fresh code has been sent.");
    } catch (cause) {
      setCodeInvalid(true);
      failure(cause, "Could not resend the code.");
    } finally {
      setSending(false);
    }
  };

  if (step === "done") {
    return (
      <div className="mt-5">
        <p
          role="status"
          className="rounded-xl border border-emerald-400/30 bg-emerald-500/10 px-3.5 py-3 text-[13px] text-emerald-200"
        >
          Password reset. Sign in with your new password.
        </p>
        <Button
          type="button"
          variant="gradient"
          className="mt-5 w-full"
          onClick={() => openAuth("signin", authIntent)}
        >
          Back to sign in
        </Button>
      </div>
    );
  }

  return (
    <form onSubmit={handleSubmit} className="mt-5" noValidate>
      <div className="grid gap-4">
        {showCredentials && (
          <div className="grid gap-1.5">
            <Label htmlFor="auth-email">Email</Label>
            <Input
              id="auth-email"
              type="email"
              inputMode="email"
              autoComplete="email"
              placeholder="you@example.com"
              value={email}
              onChange={(event) => setEmail(event.target.value)}
              required
            />
          </div>
        )}

        {showCredentials && isSignUp && (
          <div className="grid gap-1.5">
            <Label htmlFor="auth-name">
              Your name{" "}
              <span className="font-normal text-muted/70">(optional)</span>
            </Label>
            <Input
              id="auth-name"
              autoComplete="name"
              maxLength={80}
              placeholder="Alex"
              value={displayName}
              onChange={(event) => setDisplayName(event.target.value)}
            />
          </div>
        )}

        {showCredentials && (
          <div className="grid gap-1.5">
            <div className="flex items-baseline justify-between gap-3">
              <Label htmlFor="auth-password">Password</Label>
              {isSignUp ? (
                <span className="text-[12px] text-muted/70">8–72 characters</span>
              ) : (
                <button
                  type="button"
                  onClick={() => openAuth("forgot")}
                  className="text-[12px] font-medium text-brand-soft underline-offset-4 transition-colors hover:underline"
                >
                  Forgot password?
                </button>
              )}
            </div>
            <Input
              id="auth-password"
              type="password"
              autoComplete={isSignUp ? "new-password" : "current-password"}
              placeholder="••••••••"
              value={password}
              onChange={(event) => setPassword(event.target.value)}
              minLength={isSignUp ? 8 : undefined}
              maxLength={72}
              required
            />
          </div>
        )}

        {showSignupCode && (
          <div className="grid min-w-0 gap-4">
            <div className="flex min-w-0 gap-3.5 rounded-2xl border border-brand/25 bg-brand/[0.08] px-4 py-3.5">
              <span className="grid size-10 shrink-0 place-items-center rounded-full border border-brand/30 bg-brand/15 text-brand-soft">
                <MailCheck className="size-5" aria-hidden="true" />
              </span>
              <div className="min-w-0">
                <p className="text-sm font-medium text-paper">
                  Check your email
                </p>
                <p className="mt-1 text-[13px] leading-relaxed text-muted">
                  We sent a 6-digit code to{" "}
                  <span className="font-medium break-all text-paper">
                    {email.trim()}
                  </span>
                  . Enter it below to finish creating your account.
                </p>
              </div>
            </div>

            <div className="grid min-w-0 gap-2">
              <div className="flex items-baseline justify-between gap-3">
                <Label htmlFor="auth-code">Verification code</Label>
                <span className="text-[12px] text-muted/70">
                  You can paste the whole code
                </span>
              </div>
              <VerificationCodeInput
                id="auth-code"
                value={code}
                onChange={(value) => {
                  setCode(value);
                  setCodeInvalid(false);
                  if (error) setError(null);
                }}
                disabled={submitting}
                invalid={codeInvalid}
                autoFocus
              />
            </div>

            <button
              type="button"
              onClick={() => {
                setStep("credentials");
                setError(null);
                setInfo(null);
                setCodeInvalid(false);
              }}
              className="inline-flex items-center gap-1.5 justify-self-start text-[13px] font-medium text-muted underline-offset-4 transition-colors hover:text-paper hover:underline"
            >
              <ArrowLeft className="size-3.5" aria-hidden="true" />
              Use a different email
            </button>
          </div>
        )}

        {showResetRequest && (
          <div className="grid gap-1.5">
            <Label htmlFor="auth-email">Email</Label>
            <Input
              id="auth-email"
              type="email"
              inputMode="email"
              autoComplete="email"
              placeholder="you@example.com"
              value={email}
              onChange={(event) => setEmail(event.target.value)}
              required
            />
          </div>
        )}

        {showResetConfirm && (
          <>
            <div className="grid min-w-0 gap-2">
              <Label htmlFor="auth-reset-code">Verification code</Label>
              <VerificationCodeInput
                id="auth-reset-code"
                value={code}
                onChange={(value) => {
                  setCode(value);
                  setCodeInvalid(false);
                  if (error) setError(null);
                }}
                disabled={submitting}
                invalid={codeInvalid}
                autoFocus
              />
            </div>

            <div className="grid gap-1.5">
              <div className="flex items-baseline justify-between gap-3">
                <Label htmlFor="auth-new-password">New password</Label>
                <span className="text-[12px] text-muted/70">8–72 characters</span>
              </div>
              <Input
                id="auth-new-password"
                type="password"
                autoComplete="new-password"
                placeholder="••••••••"
                minLength={8}
                maxLength={72}
                value={newPassword}
                onChange={(event) => setNewPassword(event.target.value)}
                required
              />
            </div>

            <div className="grid gap-1.5">
              <Label htmlFor="auth-confirm-password">Confirm new password</Label>
              <Input
                id="auth-confirm-password"
                type="password"
                autoComplete="new-password"
                placeholder="••••••••"
                minLength={8}
                maxLength={72}
                value={confirmPassword}
                onChange={(event) => setConfirmPassword(event.target.value)}
                required
              />
            </div>
          </>
        )}
      </div>

      {info && (
        <p
          role="status"
          className="mt-4 rounded-xl border border-sky-400/30 bg-sky-500/10 px-3.5 py-3 text-[13px] text-sky-100"
        >
          {info}
        </p>
      )}

      {error && (
        <p
          role="alert"
          className="mt-4 rounded-xl border border-rose-400/30 bg-rose-500/10 px-3.5 py-3 text-[13px] text-rose-200"
        >
          {error}
        </p>
      )}

      <Button
        type="submit"
        variant="gradient"
        className="mt-5 w-full"
        disabled={
          submitting ||
          ((showSignupCode || showResetConfirm) && code.length < 6)
        }
      >
        {submitting && <Loader2 className="size-4 animate-spin" />}
        {showCredentials && isSignUp
          ? "Create account"
          : showCredentials
            ? "Sign in"
            : showSignupCode
              ? "Verify & sign in"
              : showResetRequest
                ? "Send reset code"
                : "Reset password"}
      </Button>

      {(showSignupCode || showResetConfirm) && (
        <div className="mt-3 text-center">
          <button
            type="button"
            onClick={() => void handleResend(showSignupCode ? "signup" : "reset")}
            disabled={sending}
            className="text-[13px] font-medium text-brand-soft underline-offset-4 transition-colors hover:underline disabled:opacity-50"
          >
            {sending ? "Sending…" : "Resend code"}
          </button>
        </div>
      )}

      <p className="mt-5 text-center text-[13px] text-muted">
        {isForgot ? (
          <>
            Remembered it?{" "}
            <button
              type="button"
              onClick={() => openAuth("signin", authIntent)}
              className="font-medium text-brand-soft underline-offset-4 transition-colors hover:underline"
            >
              Sign in
            </button>
          </>
        ) : (
          <>
            {isSignUp ? "Already have an account?" : "Don't have an account?"}{" "}
            <button
              type="button"
              onClick={() => openAuth(isSignUp ? "signin" : "signup", authIntent)}
              className="font-medium text-brand-soft underline-offset-4 transition-colors hover:underline"
            >
              {isSignUp ? "Sign in" : "Sign up"}
            </button>
          </>
        )}
      </p>
    </form>
  );
}
