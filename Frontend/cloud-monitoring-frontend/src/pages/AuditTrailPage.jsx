import { useEffect, useState } from "react";
import { securityApi } from "../services/securityApi";
import "./SecurityPages.css";
import "./GovernancePages.css";

// Audit Trail: who did what, when and from where. Read-only.

const PAGE_SIZE = 50;

const formatDate = (value) => {
  if (!value) return "—";
  const d = new Date(value);
  return Number.isNaN(d.getTime()) ? "—" : d.toLocaleString();
};

// "2026-12-02" -> ISO range for that local day
function dayRange(day) {
  if (!day) return {};
  const [y, m, d] = day.split("-").map(Number);
  return {
    from: new Date(y, m - 1, d).toISOString(),
    to: new Date(y, m - 1, d + 1).toISOString(),
  };
}

const ACTION_CLASS = {
  LOGIN: "low",
  LOGIN_FAILED: "critical",
  REGISTER_FAILED: "high",
  DELETE: "high",
  REPORT_GENERATED: "informational",
};

export default function AuditTrailPage() {
  const [logs, setLogs] = useState([]);
  const [stats, setStats] = useState({});
  const [total, setTotal] = useState(0);
  const [page, setPage] = useState(0);
  const [search, setSearch] = useState("");
  const [action, setAction] = useState("");
  const [outcome, setOutcome] = useState("");
  const [date, setDate] = useState("");
  const [reloadKey, setReloadKey] = useState(0);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [selected, setSelected] = useState(null);

  const filters = { q: search.trim(), action, outcome, ...dayRange(date) };

  useEffect(() => {
    let cancelled = false;
    const timer = setTimeout(async () => {
      try {
        const [data, s] = await Promise.all([
          securityApi.getAuditLogs(page, PAGE_SIZE, {
            q: search.trim(), action, outcome, ...dayRange(date),
          }),
          securityApi.getAuditStats(),
        ]);
        if (cancelled) return;
        setLogs(data.logs || []);
        setTotal(data.totalElements ?? 0);
        setStats(s || {});
        setError("");
      } catch (err) {
        if (!cancelled) setError(err.message);
      } finally {
        if (!cancelled) setLoading(false);
      }
    }, 300);
    return () => {
      cancelled = true;
      clearTimeout(timer);
    };
  }, [page, search, action, outcome, date, reloadKey]);

  // Refresh every 30 s
  useEffect(() => {
    const t = setInterval(() => setReloadKey((k) => k + 1), 30000);
    return () => clearInterval(t);
  }, []);

  const change = (setter) => (e) => {
    setter(e.target.value);
    setPage(0);
  };

  async function exportCsv() {
    try {
      const csv = await securityApi.exportAuditCsv(filters);
      const url = URL.createObjectURL(new Blob([csv], { type: "text/csv;charset=utf-8;" }));
      const a = document.createElement("a");
      a.href = url;
      a.download = `audit-trail-${new Date().toISOString().slice(0, 10)}.csv`;
      a.click();
      URL.revokeObjectURL(url);
      setReloadKey((k) => k + 1); // the export itself is audited
    } catch (err) {
      setError(err.message);
    }
  }

  const totalPages = Math.max(1, Math.ceil(total / PAGE_SIZE));

  return (
    <div className="security-page">
      <div className="page-heading">
        <div>
          <p className="eyebrow">GOVERNANCE</p>
          <h1>Audit Trail</h1>
          <p>
            Every sign-in, change and generated report, with who did it, when
            and from which IP. Records are read-only and cannot be deleted.
          </p>
        </div>
        <div style={{ display: "flex", gap: 10 }}>
          <button className="refresh-btn" onClick={() => setReloadKey((k) => k + 1)}>↻ Refresh</button>
          <button className="refresh-btn" onClick={exportCsv}>↓ Export CSV</button>
        </div>
      </div>

      <div className="security-stats">
        <div className="security-stat">
          <span>Total records</span>
          <strong>{stats.total ?? 0}</strong>
        </div>
        <div className="security-stat">
          <span>Actions (24 h)</span>
          <strong>{stats.last24h ?? 0}</strong>
        </div>
        <div className="security-stat critical">
          <span>Failed sign-ins (24 h)</span>
          <strong>{stats.failedLogins24h ?? 0}</strong>
        </div>
        <div className="security-stat">
          <span>Active users (24 h)</span>
          <strong>{stats.activeUsers24h ?? 0}</strong>
        </div>
      </div>

      <div className="table-panel">
        <div className="table-toolbar incident-toolbar">
          <div>
            <h2>Activity log</h2>
            <p>{total} matching records, newest first.</p>
          </div>
          <div className="incident-filters">
            <input
              type="search"
              placeholder="Search user, action, resource, IP..."
              value={search}
              onChange={change(setSearch)}
            />
            <select value={action} onChange={change(setAction)}>
              <option value="">All actions</option>
              {(stats.actions || []).map((a) => (
                <option key={a} value={a}>{a.replaceAll("_", " ")}</option>
              ))}
            </select>
            <select value={outcome} onChange={change(setOutcome)}>
              <option value="">All outcomes</option>
              <option value="SUCCESS">Success</option>
              <option value="FAILURE">Failure</option>
            </select>
            <input type="date" value={date} onChange={change(setDate)} title="Show one day" />
          </div>
        </div>

        {error && <div className="error-message">{error}</div>}

        {loading ? (
          <p className="empty-state">Loading audit trail...</p>
        ) : logs.length === 0 ? (
          <p className="empty-state">No audit records for these filters.</p>
        ) : (
          <div className="table-scroll">
            <table className="security-table">
              <thead>
                <tr>
                  <th>Time</th>
                  <th>User</th>
                  <th>Action</th>
                  <th>Details</th>
                  <th>Outcome</th>
                  <th>IP address</th>
                  <th></th>
                </tr>
              </thead>
              <tbody>
                {logs.map((log) => (
                  <tr key={log.id}>
                    <td>{formatDate(log.occurredAt)}</td>
                    <td>
                      <strong>{log.userName || log.userEmail || "Anonymous"}</strong>
                      <small>
                        {log.userEmail && log.userName ? log.userEmail : ""}
                        {log.userRole ? ` · ${String(log.userRole).toLowerCase()}` : ""}
                      </small>
                    </td>
                    <td>
                      <span className={`severity ${ACTION_CLASS[log.action] || "medium"}`}>
                        {String(log.action).replaceAll("_", " ")}
                      </span>
                    </td>
                    <td>{log.details}</td>
                    <td>
                      <span className={`status-pill ${log.outcome === "SUCCESS" ? "resolved" : "new"}`}>
                        {log.outcome}
                      </span>
                    </td>
                    <td>{log.ipAddress || "—"}</td>
                    <td>
                      <button className="link-btn" onClick={() => setSelected(log)}>View</button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}

        <div className="gov-pagination">
          <button className="refresh-btn" disabled={page === 0} onClick={() => setPage((p) => p - 1)}>
            ← Newer
          </button>
          <span>Page {Math.min(page + 1, totalPages)} of {totalPages}</span>
          <button className="refresh-btn" disabled={page + 1 >= totalPages} onClick={() => setPage((p) => p + 1)}>
            Older →
          </button>
        </div>
      </div>

      {selected && (
        <div className="gov-overlay" onClick={() => setSelected(null)}>
          <div className="gov-modal" onClick={(e) => e.stopPropagation()}>
            <h2>Audit record #{selected.id}</h2>
            <dl>
              <dt>Time</dt><dd>{formatDate(selected.occurredAt)}</dd>
              <dt>User</dt><dd>{selected.userName || "—"} ({selected.userEmail || "anonymous"})</dd>
              <dt>Role</dt><dd>{selected.userRole || "—"}</dd>
              <dt>Action</dt><dd>{selected.action}</dd>
              <dt>Resource</dt><dd>{selected.resource}{selected.resourceId ? ` #${selected.resourceId}` : ""}</dd>
              <dt>Request</dt><dd>{selected.httpMethod} {selected.path}</dd>
              <dt>Result</dt><dd>{selected.outcome} (HTTP {selected.statusCode})</dd>
              <dt>IP address</dt><dd>{selected.ipAddress || "—"}</dd>
              <dt>Details</dt><dd>{selected.details}</dd>
            </dl>
            <button className="refresh-btn" onClick={() => setSelected(null)}>Close</button>
          </div>
        </div>
      )}
    </div>
  );
}
