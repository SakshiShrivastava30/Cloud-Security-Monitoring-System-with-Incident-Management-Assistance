import { useCallback, useEffect, useState } from "react";
import { securityApi } from "../services/securityApi";
import "./SecurityPages.css";
import KnowledgeGuide from "../components/KnowledgeGuide";

// Alert Management: our rule engine + grouping, with Sakshi's additions
// (severity filter, status overview, affected asset, action progress).

const formatDate = (value) => {
  if (!value) return "—";
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? "—" : date.toLocaleString();
};

const upper = (value) => String(value || "").toUpperCase();

export default function AlertsPage({ onOpenModule, role = "Viewer" }) {
  const canEdit = role === "Admin" || role === "Analyst";
  const [alerts, setAlerts] = useState([]);
  const [stats, setStats] = useState({});
  const [incidentByAlert, setIncidentByAlert] = useState({});
  const [status, setStatus] = useState("");
  const [severity, setSeverity] = useState("");
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [actionLoading, setActionLoading] = useState(null);
  const [guideFor, setGuideFor] = useState(null);

  const loadAlerts = useCallback(async () => {
    try {
      setLoading(true);
      setError("");
      const [data, counts, incidents] = await Promise.all([
        securityApi.getAlerts(status, severity),
        securityApi.getAlertStats(),
        securityApi.getIncidents(),
      ]);
      setAlerts(data.alerts || data.content || []);
      setStats(counts || {});
      const map = {};
      for (const inc of incidents.content || incidents.incidents || []) {
        if (inc.alertId) map[inc.alertId] = inc.id;
      }
      setIncidentByAlert(map);
    } catch (err) {
      setError(err.message || "Unable to load alerts.");
    } finally {
      setLoading(false);
    }
  }, [status, severity]);

  useEffect(() => {
    const timer = setTimeout(loadAlerts, 0);
    return () => clearTimeout(timer);
  }, [loadAlerts]);

  async function performAction(action, id) {
    try {
      setActionLoading(`${action}-${id}`);
      setError("");
      if (action === "acknowledge") await securityApi.acknowledgeAlert(id);
      if (action === "resolve") await securityApi.resolveAlert(id);
      if (action === "incident") await securityApi.createIncidentFromAlert(id);
      await loadAlerts();
    } catch (err) {
      setError(err.message || "Unable to update alert.");
    } finally {
      setActionLoading(null);
    }
  }

  const n = (key) => stats[key] ?? 0;

  return (
    <div className="security-page">
      <div className="page-heading">
        <div>
          <p className="eyebrow">SECURITY OPERATIONS</p>
          <h1>Alert Management</h1>
          <p>
            Alerts raised automatically by the rule engine. HIGH and CRITICAL
            alerts open an incident on their own.
          </p>
        </div>
        <button className="refresh-btn" onClick={loadAlerts} disabled={loading}>
          ↻ Refresh
        </button>
      </div>

      <div className="security-stats">
        <div className="security-stat">
          <span>Total Alerts</span>
          <strong>{n("total")}</strong>
        </div>
        <div className="security-stat critical">
          <span>Critical</span>
          <strong>{n("CRITICAL")}</strong>
        </div>
        <div className="security-stat high">
          <span>High</span>
          <strong>{n("HIGH")}</strong>
        </div>
        <div className="security-stat">
          <span>Medium / Low</span>
          <strong>{n("MEDIUM") + n("LOW")}</strong>
        </div>
      </div>

      <div className="security-stats">
        <div className="security-stat">
          <span>New</span>
          <strong>{n("NEW")}</strong>
        </div>
        <div className="security-stat">
          <span>Acknowledged</span>
          <strong>{n("ACKNOWLEDGED")}</strong>
        </div>
        <div className="security-stat">
          <span>Resolved</span>
          <strong>{n("RESOLVED")}</strong>
        </div>
        <div className="security-stat">
          <span>With Incident</span>
          <strong>{Object.keys(incidentByAlert).length}</strong>
        </div>
      </div>

      <div className="table-panel">
        <div className="table-toolbar">
          <div>
            <h2>Security Alerts</h2>
            <p>Newest 100 alerts for the selected filters.</p>
          </div>

          <div className="inline-control">
            <select value={status} onChange={(e) => setStatus(e.target.value)}>
              <option value="">All Statuses</option>
              <option value="NEW">New</option>
              <option value="ACKNOWLEDGED">Acknowledged</option>
              <option value="RESOLVED">Resolved</option>
            </select>
            <select value={severity} onChange={(e) => setSeverity(e.target.value)}>
              <option value="">All Severities</option>
              <option value="CRITICAL">Critical</option>
              <option value="HIGH">High</option>
              <option value="MEDIUM">Medium</option>
              <option value="LOW">Low</option>
            </select>
          </div>
        </div>

        {error && <div className="error-message">{error}</div>}

        {loading && alerts.length === 0 ? (
          <p className="empty-state">Loading alerts...</p>
        ) : alerts.length === 0 ? (
          <p className="empty-state">No alerts found for these filters.</p>
        ) : (
          <div className="table-scroll">
            <table className="security-table">
              <thead>
                <tr>
                  <th>Alert</th>
                  <th>Severity</th>
                  <th>Asset</th>
                  <th>Status</th>
                  <th>Detected</th>
                  <th>Actions</th>
                </tr>
              </thead>
              <tbody>
                {alerts.map((alert) => {
                  const current = upper(alert.status);
                  const incidentId = incidentByAlert[alert.id];
                  const busy = (a) => actionLoading === `${a}-${alert.id}`;
                  return (
                    <tr key={alert.id}>
                      <td>
                        <strong>{alert.title}</strong>
                        <small>{alert.description}</small>
                        {alert.explanation && (
                          <small style={{ color: "#ffbd13", wordBreak: "break-all" }}>
                            {alert.explanation}
                          </small>
                        )}
                        {alert.groupKey && (
                          <small style={{ wordBreak: "break-all" }}>
                            About: {alert.groupKey.replace(/^[a-z-]+:/, "")}
                          </small>
                        )}
                        <small>
                          #{alert.id} · {alert.ruleCode}
                          {alert.sourceIp ? ` · from ${alert.sourceIp}` : ""}
                        </small>
                      </td>
                      <td>
                        <span className={`severity ${String(alert.severity).toLowerCase()}`}>
                          {alert.severity}
                        </span>
                      </td>
                      <td>
                        {alert.assetName ? (
                          <>
                            <strong>{alert.assetName}</strong>
                            <small>{alert.assetIpAddress || "IP unknown"}</small>
                          </>
                        ) : (
                          <small>{alert.source || "Not linked"}</small>
                        )}
                      </td>
                      <td>
                        <span className={`status-pill ${current.toLowerCase()}`}>{current}</span>
                      </td>
                      <td>
                        {formatDate(alert.createdAt)}
                        {alert.occurrenceCount > 1 && (
                          <small style={{ display: "block", color: "#ff8a00" }}>
                            Seen {alert.occurrenceCount}× · last {formatDate(alert.lastSeenAt)}
                          </small>
                        )}
                      </td>
                      <td>
                        <div className="action-group">
                          <button
                            className="kb-guide-btn"
                            title="How to investigate and respond (Knowledge Base)"
                            onClick={() => setGuideFor(alert)}
                          >
                            Guide
                          </button>
                          {canEdit && current === "NEW" && (
                            <button
                              disabled={Boolean(actionLoading)}
                              onClick={() => performAction("acknowledge", alert.id)}
                            >
                              {busy("acknowledge") ? "Updating..." : "Acknowledge"}
                            </button>
                          )}
                          {canEdit && current !== "RESOLVED" && (
                            <button
                              disabled={Boolean(actionLoading)}
                              onClick={() => performAction("resolve", alert.id)}
                            >
                              {busy("resolve") ? "Updating..." : "Resolve"}
                            </button>
                          )}
                          {incidentId ? (
                            <span className="resolved-note">
                              Incident INC-{String(incidentId).padStart(3, "0")}
                            </span>
                          ) : canEdit && (
                            <button
                              className="secondary-action"
                              disabled={Boolean(actionLoading)}
                              onClick={() => performAction("incident", alert.id)}
                            >
                              {busy("incident") ? "Creating..." : "Create Incident"}
                            </button>
                          )}
                        </div>
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
        )}
      </div>

      {guideFor && (
        <KnowledgeGuide
          alertId={guideFor.id}
          title={guideFor.title}
          onClose={() => setGuideFor(null)}
          onOpenKnowledgeBase={onOpenModule ? () => onOpenModule("Knowledge Base") : undefined}
        />
      )}
    </div>
  );
}
