import { useEffect, useState } from "react";
import { securityApi } from "../services/securityApi";
import "./LogManagement.css";

// Real events from the monitoring agent (GET /api/monitor/events), mapped to
// the columns of Prachi's Log Management design.
const SEVERITY_LABEL = {
  critical: "Critical",
  high: "Critical",
  medium: "Warning",
  low: "Info",
  informational: "Info",
};

function pad(n) {
  return String(n).padStart(2, "0");
}

function localTimestamp(value) {
  const d = new Date(value);
  if (Number.isNaN(d.getTime())) return String(value || "");
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())} ${pad(
    d.getHours()
  )}:${pad(d.getMinutes())}:${pad(d.getSeconds())}`;
}

function humanize(text) {
  return String(text || "")
    .toLowerCase()
    .replace(/_/g, " ")
    .replace(/\b\w/g, (c) => c.toUpperCase());
}

function describe(event) {
  if (event.filePath) return event.filePath;
  if (event.sourceIp || event.destinationIp) {
    return [event.sourceIp, event.destinationIp].filter(Boolean).join(" → ");
  }
  try {
    const d = JSON.parse(event.detailsJson || "{}");
    return (
      d.name || d.path || d.message || d.command || d.reason ||
      (d.reasons && d.reasons[0]?.reason) || humanize(event.eventType)
    );
  } catch {
    return humanize(event.eventType);
  }
}

function toLog(event) {
  return {
    id: event.id,
    timestamp: localTimestamp(event.timestamp),
    source: humanize(event.eventCategory) + (event.collector ? ` · ${humanize(event.collector)}` : ""),
    event: humanize(event.eventType),
    severity: SEVERITY_LABEL[String(event.severity || "").toLowerCase()] || "Info",
    rawSeverity: event.severity,
    user: event.username,
    description: String(describe(event) || ""),
  };
}

// UI severity -> agent severities sent to the backend filter.
const SEVERITY_QUERY = {
  Info: "low,informational",
  Warning: "medium",
  Critical: "critical,high",
};

const PAGE_SIZE = 100;

// "2026-12-02" (local day picked in the date box) -> ISO range for that whole
// local day, so the backend returns that day's events from the database.
function dayRange(day) {
  if (!day) return {};
  const [y, m, d] = day.split("-").map(Number);
  const start = new Date(y, m - 1, d);
  const end = new Date(y, m - 1, d + 1);
  return { from: start.toISOString(), to: end.toISOString() };
}

function LogManagement() {
  const [logs, setLogs] = useState([]);
  const [totalInDb, setTotalInDb] = useState(0);
  const [matching, setMatching] = useState(0);
  const [counts, setCounts] = useState({ Info: 0, Warning: 0, Critical: 0 });
  const [oldestDay, setOldestDay] = useState("");
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [reloadKey, setReloadKey] = useState(0);
  const [search, setSearch] = useState("");
  const [severity, setSeverity] = useState("All");
  const [date, setDate] = useState("");
  const [sortOrder, setSortOrder] = useState("newest");
  const [page, setPage] = useState(0);
  const [selectedLog, setSelectedLog] = useState(null);
  const [lastRefreshed, setLastRefreshed] = useState(new Date());

  // Every filter (search, severity, date, sort, page) is applied by the backend
  // across the whole PostgreSQL history, not just the newest rows.
  useEffect(() => {
    let cancelled = false;
    const timer = setTimeout(async () => {
      const base = {
        search: search.trim(),
        notable: true,
        ...dayRange(date),
      };
      try {
        const [data, all, info, warn, crit, oldest] = await Promise.all([
          securityApi.getMonitoringEvents(page, PAGE_SIZE, {}, {
            ...base,
            severity: severity === "All" ? "" : SEVERITY_QUERY[severity],
            sort: sortOrder === "oldest" ? "asc" : "desc",
          }),
          securityApi.getMonitoringEvents(0, 1, {}, { notable: true }),
          securityApi.getMonitoringEvents(0, 1, {}, { ...base, severity: SEVERITY_QUERY.Info }),
          securityApi.getMonitoringEvents(0, 1, {}, { ...base, severity: SEVERITY_QUERY.Warning }),
          securityApi.getMonitoringEvents(0, 1, {}, { ...base, severity: SEVERITY_QUERY.Critical }),
          securityApi.getMonitoringEvents(0, 1, {}, { notable: true, sort: "asc" }),
        ]);
        if (cancelled) return;
        setLogs((data.events || []).map(toLog));
        setMatching(data.totalElements ?? 0);
        setTotalInDb(all.totalElements ?? 0);
        setCounts({
          Info: info.totalElements ?? 0,
          Warning: warn.totalElements ?? 0,
          Critical: crit.totalElements ?? 0,
        });
        const first = oldest.events?.[0];
        setOldestDay(first ? localTimestamp(first.timestamp).slice(0, 10) : "");
        setLastRefreshed(new Date());
        setError("");
      } catch (err) {
        if (!cancelled) setError(err.message);
      } finally {
        if (!cancelled) setLoading(false);
      }
    }, 400);
    return () => {
      cancelled = true;
      clearTimeout(timer);
    };
  }, [search, severity, date, sortOrder, page, reloadKey]);

  // Auto-refresh every 30 s
  useEffect(() => {
    const timer = setInterval(() => setReloadKey((k) => k + 1), 30000);
    return () => clearInterval(timer);
  }, []);

  // Refresh logs
  const refreshLogs = () => {
    setReloadKey((k) => k + 1);
  };

  // Any filter change goes back to the first page.
  const changeFilter = (setter) => (value) => {
    setter(value);
    setPage(0);
  };

  // Clear filters
  const clearFilters = () => {
    setSearch("");
    setSeverity("All");
    setDate("");
    setSortOrder("newest");
    setPage(0);
  };

  const totalPages = Math.max(1, Math.ceil(matching / PAGE_SIZE));
  const filteredLogs = logs;

  // Export CSV
  const exportCSV = () => {
    if (filteredLogs.length === 0) {
      alert("No logs available to export.");
      return;
    }

    const headers = [
      "ID",
      "Timestamp",
      "Source",
      "Event",
      "Severity",
      "Description"
    ];

    const rows = filteredLogs.map((log) =>
      [
        log.id,
        log.timestamp,
        log.source,
        log.event,
        log.severity,
        log.description
      ]
        .map((value) => `"${String(value).replace(/"/g, '""')}"`)
        .join(",")
    );

    const csvContent = [headers.join(","), ...rows].join("\n");

    const blob = new Blob([csvContent], {
      type: "text/csv;charset=utf-8;"
    });

    const url = URL.createObjectURL(blob);
    const link = document.createElement("a");

    link.href = url;
    link.download = "security-logs.csv";
    link.click();

    URL.revokeObjectURL(url);
  };

  return (
    <div className="log-page">

      {/* Header */}
      <div className="log-header">
        <div>
          <h1>Log Management</h1>
          <p>
            Monitor and manage system activities and security events.
          </p>
        </div>

        <span className="log-badge">
          ● Live data
        </span>
      </div>

      {/* Statistics */}
      <div className="log-stats">

        <div className="log-card">
          <h3>Total Logs (database)</h3>
          <h2>{totalInDb}</h2>
        </div>

        <div className="log-card">
          <h3>Info{date ? ` (${date})` : ""}</h3>
          <h2>
            {counts.Info}
          </h2>
        </div>

        <div className="log-card">
          <h3>Warnings{date ? ` (${date})` : ""}</h3>
          <h2>
            {counts.Warning}
          </h2>
        </div>

        <div className="log-card">
          <h3>Critical{date ? ` (${date})` : ""}</h3>
          <h2>
            {counts.Critical}
          </h2>
        </div>

      </div>

      {/* Log Panel */}
      <div className="log-panel">

        <div className="log-panel-header">
          <h2>System Activity Logs</h2>

          <div className="log-actions">
            <button
              className="refresh-btn"
              onClick={refreshLogs}
            >
              ↻ Refresh
            </button>

            <button
              className="export-btn"
              onClick={exportCSV}
            >
              ↓ Export CSV
            </button>
          </div>
        </div>

        {/* Filters */}
        <div className="log-toolbar">

          <input
            type="text"
            placeholder="Search all logs: file name, path, IP, event type..."
            value={search}
            onChange={(e) => changeFilter(setSearch)(e.target.value)}
          />

          <select
            value={severity}
            onChange={(e) => changeFilter(setSeverity)(e.target.value)}
          >
            <option value="All">All Severities</option>
            <option value="Info">Info</option>
            <option value="Warning">Warning</option>
            <option value="Critical">Critical</option>
          </select>

          <input
            type="date"
            value={date}
            onChange={(e) => changeFilter(setDate)(e.target.value)}
            title="Pick any day to load its logs from the database"
          />

          <select
            value={sortOrder}
            onChange={(e) => changeFilter(setSortOrder)(e.target.value)}
          >
            <option value="newest">Newest First</option>
            <option value="oldest">Oldest First</option>
          </select>

          <button
            className="clear-btn"
            onClick={clearFilters}
          >
            Clear Filters
          </button>

        </div>

        {error && <p className="refresh-time" style={{ color: "#fda4af" }}>{error}</p>}

        {/* Last Refreshed */}
        <p className="refresh-time">
          Last refreshed: {lastRefreshed.toLocaleTimeString()}
          {oldestDay ? ` · Logs stored since ${oldestDay}` : ""}
        </p>

        {/* Table */}
        <div className="log-table-wrapper">

          <table className="log-table">

            <thead>
              <tr>
                <th>ID</th>
                <th>Timestamp</th>
                <th>Source</th>
                <th>Event</th>
                <th>Severity</th>
                <th>Description</th>
                <th>Action</th>
              </tr>
            </thead>

            <tbody>

              {filteredLogs.length > 0 ? (

                filteredLogs.map((log) => (

                  <tr key={log.id}>

                    <td>{log.id}</td>
                    <td>{log.timestamp}</td>
                    <td>{log.source}</td>
                    <td>{log.event}</td>

                    <td>
                      <span
                        className={`severity ${log.severity.toLowerCase()}`}
                      >
                        {log.severity}
                      </span>
                    </td>

                    <td>{log.description}</td>

                    <td>
                      <button
                        className="view-btn"
                        onClick={() => setSelectedLog(log)}
                      >
                        View
                      </button>
                    </td>

                  </tr>

                ))

              ) : (

                <tr>
                  <td colSpan="7" className="no-logs">
                    {loading ? "Loading logs..." : "No logs found."}
                  </td>
                </tr>

              )}

            </tbody>

          </table>

        </div>

        <div className="log-pagination">
          <button
            className="refresh-btn"
            disabled={page === 0 || loading}
            onClick={() => setPage((p) => Math.max(0, p - 1))}
          >
            ← {sortOrder === "newest" ? "Newer" : "Older"}
          </button>
          <span>
            Page {Math.min(page + 1, totalPages)} of {totalPages}
          </span>
          <button
            className="refresh-btn"
            disabled={page + 1 >= totalPages || loading}
            onClick={() => setPage((p) => p + 1)}
          >
            {sortOrder === "newest" ? "Older" : "Newer"} →
          </button>
        </div>

        <p className="log-count">
          Showing {logs.length} of {matching} matching logs
          {date ? ` on ${date}` : " (all dates)"}
          {search.trim() ? ` for "${search.trim()}"` : ""}. Snapshots and
          temp-file noise hidden.
        </p>

      </div>

      {/* Log Details Modal */}
      {selectedLog && (

        <div
          className="modal-overlay"
          onClick={() => setSelectedLog(null)}
        >

          <div
            className="log-modal"
            onClick={(e) => e.stopPropagation()}
          >

            <div className="modal-header">
              <h2>Log Details</h2>

              <button
                className="close-btn"
                onClick={() => setSelectedLog(null)}
              >
                ×
              </button>
            </div>

            <div className="modal-content">

              <p><strong>Log ID:</strong> {selectedLog.id}</p>

              <p>
                <strong>Timestamp:</strong> {selectedLog.timestamp}
              </p>

              <p>
                <strong>Source:</strong> {selectedLog.source}
              </p>

              <p>
                <strong>Event:</strong> {selectedLog.event}
              </p>

              <p>
                <strong>Severity:</strong>{" "}
                <span className={`severity ${selectedLog.severity.toLowerCase()}`}>
                  {selectedLog.severity}
                </span>
              </p>

              <p>
                <strong>Description:</strong> {selectedLog.description}
              </p>

              {selectedLog.user && (
                <p>
                  <strong>User:</strong> {selectedLog.user}
                </p>
              )}

              <p>
                <strong>Agent severity:</strong> {selectedLog.rawSeverity || "—"}
              </p>

            </div>

            <button
              className="modal-close-btn"
              onClick={() => setSelectedLog(null)}
            >
              Close
            </button>

          </div>

        </div>

      )}

    </div>
  );
}

export default LogManagement;