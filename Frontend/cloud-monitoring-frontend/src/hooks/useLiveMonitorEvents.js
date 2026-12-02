import { useCallback, useEffect, useRef, useState } from "react";
import { securityApi } from "../services/securityApi";
import { subscribeToMonitorEvents } from "../services/liveEvents";

/**
 * Keeps the newest `limit` monitoring events up to date in real time.
 * - Loads the latest events from the REST API first (and again after a reconnect,
 *   so nothing missed while offline is lost from view).
 * - Then adds new events pushed by the backend, newest first, without duplicates.
 * - Never keeps more than `limit` events in memory.
 * - Optional `filter(event)` hides events you don't want to show
 *   (e.g. routine resource snapshots). Pass a function defined outside the
 *   component so it doesn't change on every render.
 */
const SHOW_ALL = () => true;

export function useLiveMonitorEvents(limit = 20, filter = SHOW_ALL) {
  const [events, setEvents] = useState([]);
  const [status, setStatus] = useState("connecting");
  const [lastEventAt, setLastEventAt] = useState(null);
  const [receivedCount, setReceivedCount] = useState(0);
  const limitRef = useRef(limit);
  const filterRef = useRef(filter);

  const merge = useCallback((incoming) => {
    setEvents((current) => {
      const byId = new Map();
      for (const event of [...incoming.filter(filterRef.current), ...current]) {
        if (event && !byId.has(event.id)) byId.set(event.id, event);
      }
      return [...byId.values()]
        .sort((a, b) => new Date(b.timestamp) - new Date(a.timestamp))
        .slice(0, limitRef.current);
    });
  }, []);

  const loadLatest = useCallback(async () => {
    try {
      // When a filter is used, ask the backend to skip routine noise too,
      // so the first load isn't empty on a busy machine.
      const data = await securityApi.getMonitoringEvents(
        0,
        Math.max(limitRef.current, 50),
        {},
        { notable: filterRef.current !== SHOW_ALL }
      );
      merge(data.events || []);
    } catch {
      // the stream status already tells the user if the backend is down
    }
  }, [merge]);

  useEffect(() => {
    loadLatest();

    const unsubscribe = subscribeToMonitorEvents({
      onStatus: setStatus,
      onReconnect: loadLatest,
      onEvents: (newEvents, count) => {
        merge([...newEvents].reverse());
        setReceivedCount((n) => n + count);
        setLastEventAt(new Date());
      },
    });

    return unsubscribe;
  }, [loadLatest, merge]);

  return { events, status, lastEventAt, receivedCount };
}
