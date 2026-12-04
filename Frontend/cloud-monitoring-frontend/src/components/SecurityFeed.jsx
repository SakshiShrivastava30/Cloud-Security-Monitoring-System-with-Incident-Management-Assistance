
import { useCallback, useEffect, useState } from "react";
import { securityApi } from "../services/securityApi";

export default function SecurityFeed({ onOpenModule }) {
  const [events, setEvents] = useState([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [lastUpdated, setLastUpdated] = useState(null);

  const fetchEvents = useCallback(async () => {
    try {
      const response = await securityApi.getMonitoringEvents(0, 50);

      const data =
        response?.content ??
        response?.events ??
        response?.data?.content ??
        response?.data?.events ??
        response?.data ??
        response;

      const eventList = Array.isArray(data) ? [...data] : [];

      eventList.sort((a, b) => {
        const dateA = new Date(
          a.eventTimestamp || a.createdAt || a.timestamp || 0
        ).getTime();

        const dateB = new Date(
          b.eventTimestamp || b.createdAt || b.timestamp || 0
        ).getTime();

        return dateB - dateA;
      });

      setEvents(eventList);
      setError("");
      setLastUpdated(new Date());
    } catch (err) {
      console.error("Monitoring events error:", err);
      setError("Unable to fetch live monitoring events.");
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    fetchEvents();

    const interval = setInterval(fetchEvents, 5000);

    return () => clearInterval(interval);
  }, [fetchEvents]);

  const getSeverityColor = (severity) => {
    switch ((severity || "").toUpperCase()) {
      case "CRITICAL":
        return "#ef4444";
      case "HIGH":
        return "#f97316";
      case "MEDIUM":
        return "#eab308";
      case "LOW":
        return "#22c55e";
      default:
        return "#94a3b8";
    }
  };

  const getTime = (event) => {
    const value =
      event.eventTimestamp || event.createdAt || event.timestamp;

    if (!value) return "Time unavailable";

    const date = new Date(value);

    return Number.isNaN(date.getTime())
      ? "Time unavailable"
      : date.toLocaleString();
  };

  return (
    <div className="security-feed">
      <div className="security-feed-header">
        <div>
          <h3>Live Security Feed</h3>
          <p>Real-time system monitoring events</p>
        </div>

        <span
          style={{
            color: "#22c55e",
            fontSize: "12px",
            fontWeight: 600,
          }}
        >
          ● LIVE
        </span>
      </div>

      <div
        style={{
          fontSize: "12px",
          color: "#94a3b8",
          marginBottom: 12,
        }}
      >
        {lastUpdated
          ? `Last updated: ${lastUpdated.toLocaleTimeString()}`
          : "Waiting for events..."}
      </div>

      {loading && <p>Loading monitoring events...</p>}

      {error && (
        <p style={{ color: "#ef4444" }}>
          {error}
          <button onClick={fetchEvents}>Retry</button>
        </p>
      )}

      {!loading && !error && events.length === 0 && (
        <p style={{ color: "#94a3b8" }}>
          No monitoring events received yet.
        </p>
      )}

      <div className="security-feed-list">
        {events.map((event, index) => {
          const severity = event.severity || "UNKNOWN";

          return (
            <div
              key={event.id ?? index}
              className="security-feed-item"
              style={{
                padding: "12px",
                marginBottom: "10px",
                borderLeft: `3px solid ${getSeverityColor(severity)}`,
                background: "rgba(148, 163, 184, 0.06)",
                borderRadius: "6px",
              }}
            >
              <div
                style={{
                  display: "flex",
                  justifyContent: "space-between",
                  gap: "10px",
                }}
              >
                <strong>
                  {event.title ||
                    event.eventType ||
                    event.eventCategory ||
                    "Monitoring Event"}
                </strong>

                <span
                  style={{
                    color: getSeverityColor(severity),
                    fontSize: "11px",
                    fontWeight: 700,
                  }}
                >
                  {severity}
                </span>
              </div>

              <p style={{ margin: "6px 0", fontSize: "13px" }}>
                {event.description ||
                  event.message ||
                  event.eventType ||
                  "Security event detected"}
              </p>

              <div style={{ fontSize: "11px", color: "#94a3b8" }}>
                <span>{event.source || "Unknown source"}</span>
                {" • "}
                <span>{event.username || "Unknown user"}</span>
                {" • "}
                <span>{getTime(event)}</span>
              </div>
            </div>
          );
        })}
      </div>
    </div>
  );
}
