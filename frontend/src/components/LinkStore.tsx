"use client";

import * as React from "react";

import {
  deleteLink,
  listRecentLinks,
  shortenUrl,
  ApiError,
  type ShortenRequest,
  type ShortenedLink,
} from "@/services/api";
import { useAuth } from "@/components/AuthProvider";

interface LinkStoreValue {
  links: ShortenedLink[];
  /** `true` while the initial list is being fetched. */
  isLoading: boolean;
  /** Set when the initial fetch fails, so the UI can explain itself. */
  loadError: string | null;
  /** The backend answered `401` — listing links requires an account. */
  needsAuth: boolean;
  /** Prepend a link the backend just created. */
  add: (link: ShortenedLink) => void;
  remove: (id: number) => Promise<void>;
  refresh: () => Promise<void>;
}

const LinkStoreContext = React.createContext<LinkStoreValue | null>(null);

const RECENT_LIMIT = 6;

export function LinkStoreProvider({ children }: { children: React.ReactNode }) {
  const { user } = useAuth();
  return <AccountLinks key={user?.id ?? "guest"}>{children}</AccountLinks>;
}

function AccountLinks({ children }: { children: React.ReactNode }) {
  const [links, setLinks] = React.useState<ShortenedLink[]>([]);
  const [isLoading, setIsLoading] = React.useState(true);
  const [loadError, setLoadError] = React.useState<string | null>(null);
  const [needsAuth, setNeedsAuth] = React.useState(false);

  const { status } = useAuth();

  /**
   * Applies one outcome of `GET /api/v1/links`. Shared by the first load, by
   * every session change and by the "Try again" button.
   *
   * Written as a promise chain rather than an `async` function so the effect
   * that kicks it off never sets state synchronously.
   */
  const read = React.useCallback((): Promise<void> => {
    if (status !== "authenticated") {
      return Promise.resolve().then(() => {
        setNeedsAuth(true);
        setIsLoading(false);
      });
    }
    return listRecentLinks(RECENT_LIMIT)
      .then((items) => {
        setLinks(items);
        setNeedsAuth(false);
        setLoadError(null);
      })
      .catch((error: unknown) => {
        if (error instanceof ApiError && error.code === "AUTH_REQUIRED") {
          setLinks([]);
          setNeedsAuth(true);
          setLoadError(null);
          return;
        }
        setLoadError(
          error instanceof ApiError ? error.message : "Could not load your links.",
        );
      })
      .finally(() => {
        setIsLoading(false);
      });
  }, [status]);

  /* The list is whatever the backend says the caller owns, so it is re-read
     whenever the session changes — including on first paint, once the refresh
     cookie has been resolved, so a signed-in user never sees the signed-out
     card flash past. */
  React.useEffect(() => {
    if (status === "loading") return;
    void read();
  }, [status, read]);

  const add = React.useCallback((link: ShortenedLink) => {
    setLinks((current) =>
      current.some((item) => item.id === link.id)
        ? current
        : [link, ...current].slice(0, RECENT_LIMIT),
    );
  }, []);

  const remove = React.useCallback(async (id: number) => {
    await deleteLink(id);
    setLinks((current) => current.filter((item) => item.id !== id));
  }, []);

  const value = React.useMemo(
    () => ({ links, isLoading, loadError, needsAuth, add, remove, refresh: read }),
    [links, isLoading, loadError, needsAuth, add, remove, read],
  );

  return (
    <LinkStoreContext.Provider value={value}>
      {children}
    </LinkStoreContext.Provider>
  );
}

/** Read the store. Must be used under `<LinkStoreProvider>`. */
export function useLinks(): LinkStoreValue {
  const context = React.useContext(LinkStoreContext);
  if (!context) {
    throw new Error("useLinks must be used inside a <LinkStoreProvider>");
  }
  return context;
}

/** Convenience re-export so components only import from one place. */
export type { ShortenedLink, ShortenRequest };
export { shortenUrl, ApiError };
