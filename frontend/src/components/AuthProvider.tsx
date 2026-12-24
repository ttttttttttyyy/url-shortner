"use client";

import * as React from "react";

import {
  getPlan,
  getProfile,
  onSessionRotation,
  type AccountPlan,
  loginAccount,
  logoutAccount,
  refreshSession,
  registerAccount,
  setAccessToken,
  verifyEmail,
  type AuthSession,
  type SignUpInput,
  type UserProfile,
} from "@/services/api";
import AuthModal from "@/components/AuthModal";
import UpgradeModal from "@/components/UpgradeModal";
import { useResource } from "@/lib/useResource";

/** `loading` = the refresh cookie is still being checked on first paint. */
export type AuthStatus = "loading" | "authenticated" | "anonymous";

export type AuthMode = "signin" | "signup" | "forgot";

/** Why the auth dialog was opened, so it can explain itself. */
export type AuthIntent = "nav" | "alias" | "track" | "links" | "dashboard";

interface AuthContextValue {
  status: AuthStatus;
  user: UserProfile | null;
  plan?: AccountPlan;
  planError?: string;
  reloadPlan: () => void;
  syncSubscription: (userId: number) => Promise<void>;
  signIn: (email: string, password: string) => Promise<void>;
  /** Creates the account and sends a code; it does not sign the user in. */
  signUp: (input: SignUpInput) => Promise<void>;
  /** Exchanges the sign-up code for a session and closes the dialog. */
  verifySignUp: (email: string, code: string) => Promise<void>;
  signOut: () => Promise<void>;
  /** Adopt a profile the backend just returned, after a successful save. */
  updateUser: (profile: UserProfile) => void;

  authMode: AuthMode | null;
  authIntent: AuthIntent;
  openAuth: (mode: AuthMode, intent?: AuthIntent) => void;
  closeAuth: () => void;

  upgradeReason: string | null;
  openUpgrade: (reason: string) => void;
  closeUpgrade: () => void;
}

const AuthContext = React.createContext<AuthContextValue | null>(null);

export function AuthProvider({ children }: { children: React.ReactNode }) {
  const [status, setStatus] = React.useState<AuthStatus>("loading");
  const [user, setUser] = React.useState<UserProfile | null>(null);
  const [expiresAt, setExpiresAt] = React.useState<number | null>(null);

  const [authMode, setAuthMode] = React.useState<AuthMode | null>(null);
  const [authIntent, setAuthIntent] = React.useState<AuthIntent>("nav");
  const [upgradeReason, setUpgradeReason] = React.useState<string | null>(null);
  const readPlan = React.useMemo(() => (user ? () => getPlan() : null), [user]);
  const { data: plan, error: planError, reload: reloadPlan } = useResource(readPlan);

  /* ------------------------------ session ------------------------------- */

  const adopt = React.useCallback((session: AuthSession) => {
    setAccessToken(session.accessToken);
    setUser(session.user);
    setStatus("authenticated");
    setExpiresAt(Date.now() + session.expiresIn * 1000);
  }, []);

  const drop = React.useCallback(() => {
    setUpgradeReason(null);
    setAccessToken(null);
    setUser(null);
    setStatus("anonymous");
    setExpiresAt(null);
  }, []);

  const renew = React.useCallback(async () => {
    const session = await refreshSession();
    if (session) adopt(session);
    else drop();
  }, [adopt, drop]);

  React.useEffect(
    () =>
      onSessionRotation((session) => {
        if (session) adopt(session);
        else drop();
      }),
    [adopt, drop],
  );

  const syncSubscription = React.useCallback(
    async (userId: number) => {
      const session = await refreshSession();
      if (!session) {
        drop();
        throw new Error("Sign in again to confirm your subscription.");
      }
      adopt(session);
      const [profile, subscription] = await Promise.all([getProfile(), getPlan()]);
      if (
        profile.id !== userId ||
        session.user.id !== userId ||
        session.user.planTier !== "PAID" ||
        profile.planTier !== "PAID" ||
        !subscription.active ||
        subscription.plan !== "PAID"
      ) {
        throw new Error(
          "Your payment was captured. Your paid plan is awaiting confirmation. Check again shortly.",
        );
      }
      setUser(profile);
    },
    [adopt, drop],
  );

  /* Rotate the access token shortly before it expires instead of letting a
     later request fail with a 401. */
  React.useEffect(() => {
    if (expiresAt === null) return;
    const delay = Math.max(1000, expiresAt - Date.now() - 30_000);
    const id = window.setTimeout(() => void renew(), delay);
    return () => window.clearTimeout(id);
  }, [expiresAt, renew]);

  /* First paint: recover the session from the HttpOnly refresh cookie. */
  React.useEffect(() => {
    let cancelled = false;
    void refreshSession().then((session) => {
      if (cancelled) return;
      if (session) adopt(session);
      else drop();
    });
    return () => {
      cancelled = true;
    };
  }, [adopt, drop]);

  /* ------------------------------- actions ----------------------------- */

  const signIn = React.useCallback(
    async (email: string, password: string) => {
      adopt(await loginAccount(email, password));
      setAuthMode(null);
    },
    [adopt],
  );

  const signUp = React.useCallback(async (input: SignUpInput) => {
    await registerAccount(input);
  }, []);

  const verifySignUp = React.useCallback(
    async (email: string, code: string) => {
      adopt(await verifyEmail(email, code));
      setAuthMode(null);
    },
    [adopt],
  );

  const signOut = React.useCallback(async () => {
    await logoutAccount();
    drop();
  }, [drop]);

  /* Only called with a profile the backend itself returned, so the chip and
     the account panel pick up a change without a page reload. */
  const updateUser = React.useCallback((profile: UserProfile) => {
    setUser(profile);
  }, []);

  /* -------------------------------- dialogs ---------------------------- */

  const openAuth = React.useCallback((mode: AuthMode, intent: AuthIntent = "nav") => {
    setAuthMode(mode);
    setAuthIntent(intent);
  }, []);

  const closeAuth = React.useCallback(() => setAuthMode(null), []);
  const openUpgrade = React.useCallback((reason: string) => setUpgradeReason(reason), []);
  const closeUpgrade = React.useCallback(() => setUpgradeReason(null), []);

  const value = React.useMemo<AuthContextValue>(
    () => ({
      status,
      user,
      plan,
      planError,
      reloadPlan,
      syncSubscription,
      signIn,
      signUp,
      verifySignUp,
      signOut,
      updateUser,
      authMode,
      authIntent,
      openAuth,
      closeAuth,
      upgradeReason,
      openUpgrade,
      closeUpgrade,
    }),
    [
      status,
      user,
      plan,
      planError,
      reloadPlan,
      syncSubscription,
      signIn,
      signUp,
      verifySignUp,
      signOut,
      updateUser,
      authMode,
      authIntent,
      openAuth,
      closeAuth,
      upgradeReason,
      openUpgrade,
      closeUpgrade,
    ],
  );

  return (
    <AuthContext.Provider value={value}>
      {children}
      <AuthModal />
      <UpgradeModal />
    </AuthContext.Provider>
  );
}

export function useAuth(): AuthContextValue {
  const context = React.useContext(AuthContext);
  if (!context) throw new Error("useAuth must be used inside an <AuthProvider>");
  return context;
}
