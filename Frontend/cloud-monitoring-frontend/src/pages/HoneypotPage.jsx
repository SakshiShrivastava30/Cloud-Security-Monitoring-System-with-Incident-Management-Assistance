
import { useCallback, useEffect, useMemo, useState } from "react";
import { securityApi } from "../services/securityApi";

const COLORS = {
  CRITICAL: "#ff647c",
  HIGH: "#ff963d",
  MEDIUM: "#facc15",
  LOW: "#38bdf8",
};

function extractRecords(result) {
  if (Array.isArray(result)) return result;

  const records =
    result?.alerts ??
    result?.content ??
    result?.data?.content ??
    result?.data?.alerts ??
    result?.data ??
    [];

  return Array.isArray(records) ? records : [];
}

function formatDate(value) {
  if (!value) return "Time unavailable";

  const date = new Date(value);

  return Number.isNaN(date.getTime())
    ? "Time unavailable"
    : date.toLocaleString("en-IN");
}

function HoneypotPage() {
  const [interactions, setInteractions] = useState([]);
  const [severityFilter, setSeverityFilter] = useState("ALL");
  const [loading, setLoading] = useState(true);
  const [refreshing, setRefreshing] = useState(false);
  const [error, setError] = useState("");
  const [lastUpdated, setLastUpdated] = useState(null);

  const loadInteractions = useCallback(async (isManual = false) => {
    try {
      if (isManual) {
        setRefreshing(true);
      }

      const result = await securityApi.getAlerts();
      const alerts = extractRecords(result);

      const honeypotAlerts = alerts.filter((alert) => {
        const category = String(
          alert.category || alert.eventCategory || ""
        ).toUpperCase();

        const source = String(alert.source || "").toUpperCase();

        const eventType = String(
          alert.eventType || alert.ruleCode || ""
        ).toUpperCase();

        return (
          category === "HONEYPOT" ||
          source === "HONEYPOT_ENDPOINT" ||
          eventType.startsWith("HONEYPOT")
        );
      });

      honeypotAlerts.sort((a, b) => {
        const dateA = new Date(
          a.eventTimestamp || a.createdAt || 0
        ).getTime();

        const dateB = new Date(
          b.eventTimestamp || b.createdAt || 0
        ).getTime();

        return dateB - dateA;
      });

      // Replace old records only after a successful API response.
      setInteractions(honeypotAlerts);
      setError("");
      setLastUpdated(new Date());
    } catch (err) {
      console.error("Honeypot loading error:", err);

      // Do not leave stale records visible after an authorization failure.
      setInteractions([]);
      setError(err.message || "Failed to load honeypot interactions.");
    } finally {
      setLoading(false);
      setRefreshing(false);
    }
  }, []);

  useEffect(() => {
    loadInteractions();

    const interval = setInterval(() => {
      loadInteractions();
    }, 5000);

    return () => clearInterval(interval);
  }, [loadInteractions]);

  const criticalCount = interactions.filter(
    (item) => String(item.severity || "").toUpperCase() === "CRITICAL"
  ).length;

  const highCount = interactions.filter(
    (item) => String(item.severity || "").toUpperCase() === "HIGH"
  ).length;

  const filteredInteractions = useMemo(() => {
    if (severityFilter === "ALL") return interactions;

    return interactions.filter(
      (item) =>
        String(item.severity || "").toUpperCase() === severityFilter
    );
  }, [interactions, severityFilter]);

  const styles = {
    page: {
      minHeight: "100vh",
      background: "#0b1220",
      color: "#f8fafc",
      padding: "30px 4%",
      fontFamily: "inherit",
    },
    heading: {
      fontSize: "36px",
      fontWeight: 750,
      margin: "8px 0",
    },
    subtitle: {
      color: "#94a3b8",
      marginBottom: "34px",
    },
    cards: {
      display: "grid",
      gridTemplateColumns: "repeat(auto-fit,minmax(210px,1fr))",
      gap: "18px",
      marginBottom: "30px",
    },
    card: {
      background: "#131f32",
      border: "1px solid #293950",
      borderRadius: "15px",
      padding: "25px",
    },
    cardLabel: {
      color: "#9db4d0",
      fontSize: "15px",
    },
    cardValue: {
      fontSize: "36px",
      fontWeight: 750,
      marginTop: "15px",
    },
    panel: {
      background: "#111d30",
      border: "1px solid #293950",
      borderRadius: "15px",
      padding: "25px",
      marginTop: "25px",
    },
    muted: {
      color: "#94a3b8",
    },
    button: {
      background: "#17263c",
      color: "#e2e8f0",
      border: "1px solid #344761",
      borderRadius: "9px",
      padding: "10px 15px",
      cursor: "pointer",
    },
  };

  return (
    <div style={styles.page}>
      <div style={{ color: "#479bff", fontWeight: 700, letterSpacing: 2 }}>
        THREAT DECEPTION
      </div>

      <h1 style={styles.heading}>Honeypot Monitoring</h1>

      <p style={styles.subtitle}>
        Track suspicious access attempts against decoy resources.
      </p>

      <div style={styles.cards}>
        <div style={styles.card}>
          <div style={styles.cardLabel}>Total Interactions</div>
          <div style={styles.cardValue}>{interactions.length}</div>
        </div>

        <div style={styles.card}>
          <div style={styles.cardLabel}>Critical Attempts</div>
          <div style={{ ...styles.cardValue, color: COLORS.CRITICAL }}>
            {criticalCount}
          </div>
        </div>

        <div style={styles.card}>
          <div style={styles.cardLabel}>High Severity</div>
          <div style={{ ...styles.cardValue, color: COLORS.HIGH }}>
            {highCount}
          </div>
        </div>

        <div style={styles.card}>
          <div style={styles.cardLabel}>Decoy Endpoints</div>
          <div style={styles.cardValue}>5</div>
        </div>
      </div>

      <div
        style={{
          ...styles.panel,
          background: "#17273d",
          display: "flex",
          justifyContent: "space-between",
          alignItems: "center",
          gap: 15,
          flexWrap: "wrap",
        }}
      >
        <div>
          <strong>Honeypot Detection</strong>
          <p style={styles.muted}>
            Requests to decoy endpoints are recorded as security events.
            Sensitive request bodies are not displayed here.
          </p>
        </div>

        <span style={{ color: "#4ade80" }}>● Feed refresh enabled</span>
      </div>

      <div style={styles.panel}>
        <div
          style={{
            display: "flex",
            justifyContent: "space-between",
            alignItems: "center",
            gap: 15,
            flexWrap: "wrap",
          }}
        >
          <div>
            <h2 style={{ margin: 0 }}>Captured Interactions</h2>
            <p style={styles.muted}>
              Recorded honeypot alerts from the backend.
            </p>
          </div>

          <div style={{ display: "flex", gap: 10 }}>
            <select
              value={severityFilter}
              onChange={(e) => setSeverityFilter(e.target.value)}
              style={styles.button}
            >
              <option value="ALL">All Severities</option>
              <option value="CRITICAL">Critical</option>
              <option value="HIGH">High</option>
              <option value="MEDIUM">Medium</option>
              <option value="LOW">Low</option>
            </select>

            <button
              style={styles.button}
              onClick={() => loadInteractions(true)}
              disabled={refreshing}
            >
              {refreshing ? "Refreshing..." : "↻ Refresh"}
            </button>
          </div>
        </div>

        <p style={{ ...styles.muted, fontSize: 12, marginTop: 15 }}>
          {lastUpdated
            ? `Last updated: ${lastUpdated.toLocaleTimeString()} · Auto-refresh every 5 seconds`
            : "Waiting for data..."}
        </p>

        {loading && (
          <p style={{ textAlign: "center", padding: 35 }}>
            Loading honeypot interactions...
          </p>
        )}

        {error && (
          <div
            style={{
              color: "#fb7185",
              background: "#351b2a",
              border: "1px solid #713044",
              borderRadius: 8,
              padding: 15,
              marginTop: 15,
            }}
          >
            {error}
          </div>
        )}

        {!loading && !error && filteredInteractions.length === 0 && (
          <p style={{ textAlign: "center", padding: 45, ...styles.muted }}>
            {interactions.length === 0
              ? "No honeypot interactions found in the backend."
              : "No interactions match this severity filter."}
          </p>
        )}

        {!error &&
          filteredInteractions.map((item, index) => {
            const severity = String(
              item.severity || "UNKNOWN"
            ).toUpperCase();

            return (
              <div
                key={item.id ?? `${item.eventType}-${index}`}
                style={{
                  borderTop: "1px solid #293950",
                  padding: "18px 5px",
                  display: "grid",
                  gridTemplateColumns: "minmax(0,1fr) auto",
                  gap: 15,
                }}
              >
                <div>
                  <strong>
                    {item.title || item.eventType || "Honeypot Interaction"}
                  </strong>

                  <p style={styles.muted}>
                    {item.description || item.eventType || "Honeypot event detected"}
                  </p>

                  <div style={{ ...styles.muted, fontSize: 12 }}>
                    Event: {item.eventType || "Unknown"}
                    {" · "}
                    Source: {item.source || "HONEYPOT_ENDPOINT"}
                    {" · "}
                    IP: {item.sourceIp || item.ipAddress || "Unavailable"}
                  </div>

                  <div style={{ ...styles.muted, fontSize: 12, marginTop: 5 }}>
                    {formatDate(item.eventTimestamp || item.createdAt)}
                  </div>
                </div>

                <span
                  style={{
                    color: COLORS[severity] || "#94a3b8",
                    fontWeight: 750,
                    fontSize: 12,
                  }}
                >
                  {severity}
                </span>
              </div>
            );
          })}
      </div>
    </div>
  );
}

export default HoneypotPage;
