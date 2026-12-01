import { useEffect, useState } from "react";
import { securityApi } from "../services/securityApi";

/**
 * Dashboard numbers from GET /api/dashboard/summary, refreshed every
 * `refreshMs` (default 15 s) so charts and counters stay current.
 */
export function useDashboardSummary(hours = 24, refreshMs = 15000) {
  const [summary, setSummary] = useState(null);
  const [error, setError] = useState("");

  useEffect(() => {
    let cancelled = false;
    let controller = new AbortController();

    async function load() {
      controller.abort();
      controller = new AbortController();
      try {
        const data = await securityApi.getDashboardSummary(hours, {
          signal: controller.signal,
        });
        if (!cancelled) {
          setSummary(data);
          setError("");
        }
      } catch (err) {
        if (!cancelled && err.name !== "AbortError") setError(err.message);
      }
    }

    load();
    const timer = setInterval(load, refreshMs);

    return () => {
      cancelled = true;
      clearInterval(timer);
      controller.abort();
    };
  }, [hours, refreshMs]);

  return { summary, error };
}
