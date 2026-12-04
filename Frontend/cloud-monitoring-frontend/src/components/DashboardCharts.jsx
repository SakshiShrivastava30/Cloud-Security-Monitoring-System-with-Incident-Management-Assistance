
import { useEffect, useMemo, useState } from "react";

import Panel from "./panel";
import SecurityFeed from "./SecurityFeed";

const API =
  import.meta.env.VITE_API_BASE_URL || "http://localhost:8080";

const SEVERITIES = ["CRITICAL", "HIGH", "MEDIUM", "LOW"];

const SEVERITY_COLORS = {
  CRITICAL: "#ff343c",
  HIGH: "#ff8a00",
  MEDIUM: "#ffd21a",
  LOW: "#168dff",
};

function normalizeSeverity(value) {
  const severity = String(value || "").trim().toUpperCase();
  return SEVERITIES.includes(severity) ? severity : null;
}

async function fetchAllPages(endpoint, listKey) {
  const token =
    sessionStorage.getItem("token") ||
    sessionStorage.getItem("jwtToken") ||
    localStorage.getItem("token") ||
    "";

  const headers = token
    ? {
        Authorization: `Bearer ${token.replace(/^Bearer\s+/i, "")}`,
      }
    : {};

  const allRecords = [];

  let page = 0;
  let totalPages = 1;

  while (page < totalPages) {
    const response = await fetch(
      `${API}${endpoint}?page=${page}&size=200`,
      { headers }
    );

    if (!response.ok) {
      throw new Error(`${endpoint} returned HTTP ${response.status}`);
    }

    const result = await response.json();

    const records = Array.isArray(result)
      ? result
      : result?.[listKey] || result?.content || result?.data || [];

    allRecords.push(...records);

    totalPages = Number(result?.totalPages ?? 1);
    page++;
  }

  return allRecords;
}

function createSeverityCounts(records, fieldSelector) {
  const counts = {
    CRITICAL: 0,
    HIGH: 0,
    MEDIUM: 0,
    LOW: 0,
  };

  records.forEach((record) => {
    const severity = normalizeSeverity(fieldSelector(record));

    if (severity) {
      counts[severity]++;
    }
  });

  return counts;
}

function createLastSevenDays(alerts) {
  const today = new Date();
  today.setHours(0, 0, 0, 0);

  const days = [];

  for (let index = 6; index >= 0; index--) {
    const date = new Date(today);
    date.setDate(today.getDate() - index);

    days.push({
      date,
      label: date.toLocaleDateString("en-IN", {
        weekday: "short",
      }),
      count: 0,
    });
  }

  alerts.forEach((alert) => {
    const timestamp = alert.eventTimestamp || alert.createdAt;

    if (!timestamp) return;

    const alertDate = new Date(timestamp);

    if (Number.isNaN(alertDate.getTime())) return;

    alertDate.setHours(0, 0, 0, 0);

    const matchingDay = days.find(
      (day) => day.date.getTime() === alertDate.getTime()
    );

    if (matchingDay) {
      matchingDay.count++;
    }
  });

  return days;
}

function TrendChart({ alerts }) {
  const days = useMemo(
    () => createLastSevenDays(alerts),
    [alerts]
  );

  const maxValue = Math.max(
    1,
    ...days.map((day) => day.count)
  );

  const points = days
    .map((day, index) => {
      const x = 30 + index * 80;
      const y = 140 - (day.count / maxValue) * 105;

      return `${x},${y}`;
    })
    .join(" ");

  return (
    <svg
      viewBox="0 0 540 185"
      style={{
        display: "block",
        width: "100%",
        height: "auto",
      }}
    >
      {[25, 65, 105, 145].map((y) => (
        <line
          key={y}
          x1="15"
          y1={y}
          x2="525"
          y2={y}
          stroke="#123149"
          strokeWidth="1"
        />
      ))}

      <polyline
        points={points}
        fill="none"
        stroke="#ff4149"
        strokeWidth="3"
        strokeLinejoin="round"
        strokeLinecap="round"
      />

      {days.map((day, index) => {
        const x = 30 + index * 80;
        const y = 140 - (day.count / maxValue) * 105;

        return (
          <g key={day.date.toISOString()}>
            <circle
              cx={x}
              cy={y}
              r="5"
              fill="#ff4149"
            />

            <text
              x={x}
              y="176"
              fill="#91a9c4"
              fontSize="12"
              textAnchor="middle"
            >
              {day.label}
            </text>
          </g>
        );
      })}
    </svg>
  );
}

function SeverityLegend({ counts, total, label = "Alerts" }) {
  return (
    <div
      style={{
        display: "grid",
        gap: "12px",
        width: "100%",
      }}
    >
      {SEVERITIES.map((severity) => {
        const count = counts[severity];

        const percentage = total
          ? Math.round((count / total) * 100)
          : 0;

        return (
          <div
            key={severity}
            style={{
              display: "flex",
              alignItems: "center",
              gap: "9px",
              color: "#cbd5e1",
              fontSize: "13px",
            }}
          >
            <i
              style={{
                width: "9px",
                height: "9px",
                flexShrink: 0,
                borderRadius: "50%",
                background: SEVERITY_COLORS[severity],
              }}
            />

            <span style={{ flex: 1 }}>{severity}</span>

            <strong>
              {count} ({percentage}%)
            </strong>
          </div>
        );
      })}

      <span
        style={{
          color: "#64748b",
          fontSize: "11px",
          marginTop: "3px",
        }}
      >
        Total {label}: {total}
      </span>
    </div>
  );
}

function SeverityChart({ counts, total }) {
  let currentPercentage = 0;

  const gradientParts = SEVERITIES.map((severity) => {
    const percentage = total
      ? (counts[severity] / total) * 100
      : 0;

    const start = currentPercentage;
    currentPercentage += percentage;

    return `${SEVERITY_COLORS[severity]} ${start}% ${currentPercentage}%`;
  });

  const background = total
    ? `conic-gradient(${gradientParts.join(", ")})`
    : "#243247";

  return (
    <div
      style={{
        display: "flex",
        alignItems: "center",
        justifyContent: "center",
        gap: "28px",
        flexWrap: "wrap",
        padding: "12px 0",
      }}
    >
      <div
        style={{
          width: "150px",
          height: "150px",
          flexShrink: 0,
          borderRadius: "50%",
          background,
          display: "grid",
          placeItems: "center",
        }}
      >
        <div
          style={{
            width: "105px",
            height: "105px",
            borderRadius: "50%",
            background: "#101d2d",
            display: "flex",
            flexDirection: "column",
            alignItems: "center",
            justifyContent: "center",
            color: "#fff",
          }}
        >
          <strong style={{ fontSize: "27px" }}>
            {total}
          </strong>

          <span
            style={{
              color: "#94a3b8",
              fontSize: "12px",
            }}
          >
            Incidents
          </span>
        </div>
      </div>

      <div style={{ minWidth: "145px", flex: 1 }}>
        <SeverityLegend
          counts={counts}
          total={total}
          label="Incidents"
        />
      </div>
    </div>
  );
}

function DashboardCharts({ onOpenModule }) {
  const [alerts, setAlerts] = useState([]);
  const [incidents, setIncidents] = useState([]);

  const [loadingAlerts, setLoadingAlerts] = useState(true);
  const [loadingIncidents, setLoadingIncidents] = useState(true);

  const [alertError, setAlertError] = useState("");
  const [incidentError, setIncidentError] = useState("");

  useEffect(() => {
    let active = true;

    async function loadDashboardData() {
      const [alertResult, incidentResult] = await Promise.allSettled([
        fetchAllPages("/api/alerts", "alerts"),
        fetchAllPages("/api/incidents", "incidents"),
      ]);

      if (!active) return;

      if (alertResult.status === "fulfilled") {
        setAlerts(alertResult.value);
        setAlertError("");
      } else {
        setAlertError(
          alertResult.reason?.message || "Unable to load alerts."
        );
      }

      if (incidentResult.status === "fulfilled") {
        setIncidents(incidentResult.value);
        setIncidentError("");
      } else {
        setIncidentError(
          incidentResult.reason?.message || "Unable to load incidents."
        );
      }

      setLoadingAlerts(false);
      setLoadingIncidents(false);
    }

    loadDashboardData();

    return () => {
      active = false;
    };
  }, []);

  const alertCounts = useMemo(
    () =>
      createSeverityCounts(
        alerts,
        (alert) => alert.severity
      ),
    [alerts]
  );

  const incidentCounts = useMemo(
    () =>
      createSeverityCounts(
        incidents,
        (incident) => incident.priority || incident.severity
      ),
    [incidents]
  );

  const incidentTotal = Object.values(incidentCounts).reduce(
    (sum, value) => sum + value,
    0
  );

  const alertTotal = alerts.length;

  return (
    <div className="cm-grid-top">

      {/* SECURITY THREAT ACTIVITY */}
      <Panel title="Security Threat Activity">
        <button
          type="button"
          onClick={() => onOpenModule?.("Threat Intelligence")}
          title="Open Threat Intelligence"
          style={{
            display: "block",
            width: "100%",
            border: 0,
            padding: 0,
            background: "transparent",
            color: "inherit",
            cursor: "pointer",
            textAlign: "left",
          }}
        >
          <div style={{ marginBottom: "12px" }}>
            <strong
              style={{
                color: "#f1f5f9",
                fontSize: "25px",
              }}
            >
              {loadingAlerts ? "..." : alertTotal}
            </strong>

            <span
              style={{
                color: "#94a3b8",
                marginLeft: "8px",
                fontSize: "12px",
              }}
            >
              Generated alerts
            </span>
          </div>

          {loadingAlerts ? (
            <p style={{ color: "#94a3b8" }}>
              Loading threat activity...
            </p>
          ) : (
            <>
              <TrendChart alerts={alerts} />

              <SeverityLegend
                counts={alertCounts}
                total={alertTotal}
                label="Alerts"
              />
            </>
          )}

          {alertError && (
            <p
              style={{
                color: "#f87171",
                fontSize: "12px",
              }}
            >
              {alertError}
            </p>
          )}

          <p
            style={{
              color: "#67e8f9",
              fontSize: "12px",
              marginTop: "14px",
            }}
          >
            Click to open Threat Intelligence →
          </p>
        </button>
      </Panel>

      {/* INCIDENTS BY SEVERITY */}
      <Panel title="Incidents by Severity">
        <button
          type="button"
          onClick={() => onOpenModule?.("Incident Management")}
          title="Open Incident Management"
          style={{
            display: "block",
            width: "100%",
            border: 0,
            padding: 0,
            background: "transparent",
            color: "inherit",
            cursor: "pointer",
            textAlign: "left",
          }}
        >
          {loadingIncidents ? (
            <p style={{ color: "#94a3b8" }}>
              Loading incident severity...
            </p>
          ) : (
            <SeverityChart
              counts={incidentCounts}
              total={incidentTotal}
            />
          )}

          {incidentError && (
            <p
              style={{
                color: "#f87171",
                fontSize: "12px",
              }}
            >
              {incidentError}
            </p>
          )}

          <p
            style={{
              color: "#67e8f9",
              fontSize: "12px",
              marginTop: "10px",
            }}
          >
            Click to open Incident Management →
          </p>
        </button>
      </Panel>

      {/* LIVE SECURITY FEED */}
      <SecurityFeed onOpenModule={onOpenModule} />

    </div>
  );
}

export default DashboardCharts;
