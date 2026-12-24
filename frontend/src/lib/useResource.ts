"use client";

import { useCallback, useEffect, useState } from "react";
import { errorMessage } from "@/services/api";

/** Pass a stable function (or null to pause). Never display the previous
 * account, filter or date range while its replacement is loading. */
export function useResource<T>(load: ((signal: AbortSignal) => Promise<T>) | null) {
  const [retry, setRetry] = useState(0);
  const reload = useCallback(() => setRetry((n) => n + 1), []);
  const [result, setResult] = useState<{
    load: typeof load;
    retry: number;
    data?: T;
    error?: string;
  }>();

  useEffect(() => {
    if (!load) return;
    const controller = new AbortController();
    const { signal } = controller;
    void load(signal).then(
      (data) => {
        if (!signal.aborted) setResult({ load, retry, data });
      },
      (reason) => {
        if (!signal.aborted) setResult({ load, retry, error: errorMessage(reason) });
      },
    );
    return () => controller.abort();
  }, [load, retry]);

  const current = result?.load === load && result.retry === retry ? result : undefined;
  return {
    data: current?.data,
    error: current?.error,
    loading: Boolean(load && !current),
    reload,
  };
}
