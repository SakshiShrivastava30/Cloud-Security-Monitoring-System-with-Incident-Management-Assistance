
import { useEffect, useState } from "react";

const API =
  import.meta.env.VITE_API_BASE_URL || "http://localhost:8080";

async function fetchAllPages(endpoint, listKey) {
  const token =
    sessionStorage.getItem("token") ||
    sessionStorage.getItem("jwtToken") ||
    localStorage.getItem("token") ||
    "";

  const headers = token
    ? {
        Authorization: `Bearer ${token.replace(
          /^Bearer\s+/i,
          ""
        )}`,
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
      throw new Error(`${endpoint} failed: ${response.status}`);
    }

    const result = await response.json();

    const records = Array.isArray(result)
      ? result
      : result?.[listKey] ||
        result?.content ||
        result?.data ||
        [];

    allRecords.push(...records);

    totalPages = Number(result?.totalPages ?? 1);
    page++;
  }

  return allRecords;
}

function DashboardStats({ onOpenModule }) {
  const [assets, setAssets] = useState([]);
  const [incidents, setIncidents] = useState([]);

  const [loadingAssets, setLoadingAssets] = useState(true);
  const [loadingIncidents, setLoadingIncidents] = useState(true);

  const [assetError, setAssetError] = useState("");
  const [incidentError, setIncidentError] = useState("");

  useEffect(() => {
    let active = true;

    async function loadDashboardData() {
      const assetRequest = fetchAllPages(
        "/api/assets",
        "assets"
      );

      const incidentRequest = fetchAllPages(
        "/api/incidents",
        "incidents"
      );

      const [assetResult, incidentResult] =
        await Promise.allSettled([
          assetRequest,
          incidentRequest,
        ]);

      if (!active) return;

      if (assetResult.status === "fulfilled") {
        setAssets(assetResult.value);
        setAssetError("");
      } else {
        setAssetError(
          assetResult.reason?.message ||
            "Unable to load assets."
        );
      }

      if (incidentResult.status === "fulfilled") {
        setIncidents(incidentResult.value);
        setIncidentError("");
      } else {
        setIncidentError(
          incidentResult.reason?.message ||
            "Unable to load incidents."
        );
      }

      setLoadingAssets(false);
      setLoadingIncidents(false);
    }

    loadDashboardData();

    return () => {
      active = false;
    };
  }, []);

  const totalAssets = assets.length;

  const vulnerabilities = assets.reduce(
    (sum, asset) =>
      sum + (Number(asset.vulnerabilities) || 0),
    0
  );

  const criticalAssets = assets.filter(
    (asset) =>
      String(asset.criticality || "").toLowerCase() ===
        "critical" ||
      Number(asset.riskScore) >= 85
  ).length;

  const openIncidents = incidents.filter((incident) => {
    const status = String(
      incident.status || ""
    ).toUpperCase();

    return status !== "RESOLVED" && status !== "CLOSED";
  }).length;

  const activeUsers = "—";

  const metrics = [
    {
      icon: "⬡",
      label: "Cloud Assets",
      value: loadingAssets ? "..." : totalAssets,
      detail: "Registered cloud assets",
      color: "#04d9f5",
      module: "Asset Inventory",
    },
    {
      icon: "⚠",
      label: "Open Incidents",
      value: loadingIncidents ? "..." : openIncidents,
      detail: "Actual unresolved incidents",
      color: "#ff4c4c",
      module: "Incident Management",
    },
    {
      icon: "⬡",
      label: "Vulnerabilities",
      value: loadingAssets ? "..." : vulnerabilities,
      detail: "Across registered assets",
      color: "#f5428a",
      module: "Vulnerability Scanner",
    },
    {
      icon: "▤",
      label: "Critical Assets",
      value: loadingAssets ? "..." : criticalAssets,
      detail: "Critical classification or risk score ≥ 85",
      color: "#00dfaa",
      module: "Asset Inventory",
    },
    {
      icon: "♟",
      label: "Active Users",
      value: activeUsers,
      detail: "Users API not connected",
      color: "#159bff",
      module: "User & Team Management",
    },
  ];

  const openMetric = (module) => {
    if (typeof onOpenModule === "function") {
      onOpenModule(module);
    }
  };

  return (
    <>
      {/* API ERRORS */}
      {assetError && (
        <p style={{ color: "#f87171", fontSize: "12px" }}>
          Asset API: {assetError}
        </p>
      )}

      {incidentError && (
        <p style={{ color: "#f87171", fontSize: "12px" }}>
          Incident API: {incidentError}
        </p>
      )}

      {/* DASHBOARD METRICS */}
      <section className="cm-metrics">
        {metrics.map((metric) => (
          <article
            className="cm-metric"
            key={metric.label}
            role="button"
            tabIndex={0}
            title={`Open ${metric.module}`}
            onClick={() => openMetric(metric.module)}
            onKeyDown={(event) => {
              if (
                event.key === "Enter" ||
                event.key === " "
              ) {
                event.preventDefault();
                openMetric(metric.module);
              }
            }}
            style={{ cursor: "pointer" }}
          >
            <div className="cm-metric-top">
              <span
                className="cm-metric-icon"
                style={{ color: metric.color }}
              >
                {metric.icon}
              </span>

              <span className="cm-metric-label">
                {metric.label}
              </span>
            </div>

            <div className="cm-metric-value">
              {metric.value}
            </div>

            <div className="cm-sub">
              {metric.label === "Open Incidents" &&
              incidentError
                ? "Unable to load incident data"
                : metric.detail}
            </div>
          </article>
        ))}
      </section>
    </>
  );
}

export default DashboardStats;
