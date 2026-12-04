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
  const [links, setLinks] = React.useState<ShortenedLink[]>([]);
  const [isLoading, setIsLoading] = React.useState(true);
  const [loadError, setLoadError] = React.useState<string | null>(null);
  const [needsAuth, setNeedsAuth] = React.useState(false);

  /** Applies one outcome of `GET /api/v1/links`, shared by load and refresh. */
  const read = React.useCallback(async () => {
    try {
      const items = await listRecentLinks(RECENT_LIMIT);
      setLinks(items);
      setNeedsAuth(false);
      setLoadError(null);
    } catch (error) {
      if (error instanceof ApiError && error.code === "AUTH_REQUIRED") {
        setLinks([]);
        setNeedsAuth(true);
        setLoadError(null);
      } else {
        setLoadError(
          error instanceof ApiError ? error.message : "Could not load your links.",
        );
      }
    } finally {
      setIsLoading(false);
    }
  }, []);

  React.useEffect(() => {
    let cancelled = false;

    listRecentLinks(RECENT_LIMIT)
      .then((items) => {
        if (cancelled) return;
        setLinks(items);
        setNeedsAuth(false);
        setLoadError(null);
      })
      .catch((error: unknown) => {
        if (cancelled) return;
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
        if (cancelled) return;
        setIsLoading(false);
      });

    return () => {
      cancelled = true;
    };
  }, []);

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
