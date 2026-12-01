// Live monitoring events from the backend (Server-Sent Events).
//
// We use fetch() instead of the browser's EventSource because EventSource
// cannot send the Authorization header, and we don't want the JWT in the URL.
// The connection reconnects by itself with a growing delay (1s -> 30s max).

const API_BASE_URL =
  import.meta.env.VITE_API_BASE_URL || "http://localhost:8080";

function getToken() {
  return (
    sessionStorage.getItem("token") ||
    sessionStorage.getItem("jwtToken") ||
    localStorage.getItem("token") ||
    ""
  );
}

/**
 * Open the live stream.
 *   onEvents(eventsArray, totalCount)  new events, newest last
 *   onStatus(status)                   "connecting" | "live" | "offline" | "unauthorized"
 *   onReconnect()                      called after a reconnect, so the caller can
 *                                      re-fetch anything missed while offline
 * Returns a function that closes the stream.
 */
export function subscribeToMonitorEvents({ onEvents, onStatus, onReconnect }) {
  let stopped = false;
  let controller = null;
  let retryDelay = 1000;
  let retryTimer = null;
  let connectedBefore = false;

  async function connect() {
    if (stopped) return;

    const token = getToken();
    if (!token) {
      onStatus?.("unauthorized");
      return;
    }

    controller = new AbortController();
    onStatus?.("connecting");

    try {
      const response = await fetch(`${API_BASE_URL}/api/monitor/events/stream`, {
        headers: {
          Accept: "text/event-stream",
          Authorization: `Bearer ${token}`,
        },
        signal: controller.signal,
      });

      if (response.status === 401 || response.status === 403) {
        onStatus?.("unauthorized");
        return; // don't retry with a bad or expired token
      }

      if (!response.ok || !response.body) {
        throw new Error(`HTTP ${response.status}`);
      }

      const reader = response.body
        .pipeThrough(new TextDecoderStream())
        .getReader();

      let buffer = "";

      while (!stopped) {
        const { value, done } = await reader.read();
        if (done) break;

        buffer += value.replace(/\r\n/g, "\n");

        // SSE messages are separated by a blank line
        let boundary;
        while ((boundary = buffer.indexOf("\n\n")) !== -1) {
          const rawMessage = buffer.slice(0, boundary);
          buffer = buffer.slice(boundary + 2);
          handleMessage(rawMessage);
        }
      }

      throw new Error("Stream closed");
    } catch (error) {
      if (stopped || error.name === "AbortError") return;

      onStatus?.("offline");
      retryTimer = setTimeout(connect, retryDelay);
      retryDelay = Math.min(retryDelay * 2, 30000);
    }
  }

  function handleMessage(rawMessage) {
    let name = "message";
    const dataLines = [];

    for (const line of rawMessage.split("\n")) {
      if (line.startsWith("event:")) name = line.slice(6).trim();
      else if (line.startsWith("data:")) dataLines.push(line.slice(5).replace(/^ /, ""));
    }

    if (name === "connected") {
      retryDelay = 1000;
      onStatus?.("live");
      if (connectedBefore) onReconnect?.();
      connectedBefore = true;
      return;
    }

    if (name === "monitor-events" && dataLines.length) {
      try {
        const payload = JSON.parse(dataLines.join("\n"));
        onEvents?.(payload.events || [], payload.count || 0);
      } catch {
        // ignore a malformed message rather than breaking the stream
      }
    }
    // "heartbeat" messages just keep the connection alive
  }

  connect();

  return () => {
    stopped = true;
    clearTimeout(retryTimer);
    controller?.abort();
  };
}
