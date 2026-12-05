"use client";

import * as React from "react";
import { Loader2 } from "lucide-react";

import { ApiError, type SignUpInput } from "@/services/api";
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

const HEADING: Record<AuthMode, string> = {
  signin: "Welcome back",
  signup: "Create your account",
};

const DEFAULT_COPY: Record<AuthMode, string> = {
  signin: "Sign in to keep every link you make in one account.",
  signup: "A free account keeps your links, clicks and settings in one place.",
};

/** Extra sentence shown when the dialog was opened for a specific reason. */
const INTENT_COPY: Partial<Record<AuthIntent, string>> = {
  alias: "Sign in first — then you can put your own name in a short link.",
  track: "Sign in to track and manage your links.",
  links: "Sign in to see the links saved to your account.",
  dashboard: "Sign in to open your dashboard and see how your links perform.",
};

/**
 * Pop-up sign in / sign up. Mounted once by `<AuthProvider>` and opened from
 * the navbar or from a gated control.
 */
export default function AuthModal() {
  const { authMode, authIntent, closeAuth } = useAuth();

  return (
    <Dialog
      open={authMode !== null}
      onOpenChange={(open) => {
        if (!open) closeAuth();
      }}
    >
      <DialogContent>
        <DialogHeader>
          <DialogTitle>
            {authMode === "signup" ? HEADING.signup : HEADING.signin}
          </DialogTitle>
          <DialogDescription>
            {authIntent === "nav"
              ? authMode === "signup"
                ? DEFAULT_COPY.signup
                : DEFAULT_COPY.signin
              : (INTENT_COPY[authIntent] ?? DEFAULT_COPY.signin)}
          </DialogDescription>
        </DialogHeader>

        {/* Keyed by mode so switching between sign in and sign up resets
            every field instead of carrying values across. */}
        {authMode && <AuthForm key={authMode} mode={authMode} />}
      </DialogContent>
    </Dialog>
  );
}

function AuthForm({ mode }: { mode: AuthMode }) {
  const { signIn, signUp, openAuth, authIntent } = useAuth();

  const [email, setEmail] = React.useState("");
  const [password, setPassword] = React.useState("");
  const [displayName, setDisplayName] = React.useState("");
  const [error, setError] = React.useState<string | null>(null);
  const [submitting, setSubmitting] = React.useState(false);

  const isSignUp = mode === "signup";

  const handleSubmit = async (event: React.FormEvent) => {
    event.preventDefault();
    if (submitting) return;

    setError(null);
    setSubmitting(true);
    try {
      if (isSignUp) {
        const input: SignUpInput = { email, password, displayName };
        await signUp(input);
      } else {
        await signIn(email, password);
      }
    } catch (cause) {
      setError(
        cause instanceof ApiError
          ? cause.message
          : "Something went wrong. Please try again.",
      );
      setSubmitting(false);
    }
  };

  return (
    <form onSubmit={handleSubmit} className="mt-5" noValidate>
      <div className="grid gap-4">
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

        {isSignUp && (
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

        <div className="grid gap-1.5">
          <div className="flex items-baseline justify-between gap-3">
            <Label htmlFor="auth-password">Password</Label>
            <span className="text-[12px] text-muted/70">8–72 characters</span>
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
      </div>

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
        disabled={submitting}
      >
        {submitting && <Loader2 className="size-4 animate-spin" />}
        {isSignUp ? "Create account" : "Sign in"}
      </Button>

      <p className="mt-5 text-center text-[13px] text-muted">
        {isSignUp ? "Already have an account?" : "Don't have an account?"}{" "}
        <button
          type="button"
          onClick={() => openAuth(isSignUp ? "signin" : "signup", authIntent)}
          className="font-medium text-brand-soft underline-offset-4 transition-colors hover:underline"
        >
          {isSignUp ? "Sign in" : "Sign up"}
        </button>
      </p>
    </form>
  );
}
