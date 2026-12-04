
import { useCallback, useEffect, useState } from "react";
import { securityApi } from "../services/securityApi";
import "./SecurityPages.css";

const formatDate = (value) => {
  if (!value) return "—";

  const date = new Date(value);

  return Number.isNaN(date.getTime())
    ? "—"
    : date.toLocaleString();
};

const normalizeStatus = (value) =>
  String(value || "").toUpperCase();

const normalizeSeverity = (value) =>
  String(value || "UNKNOWN").toLowerCase();

export default function AlertsPage() {
  const [alerts, setAlerts] = useState([]);
  const [assets, setAssets] = useState([]);

  const [status, setStatus] = useState("");
  const [severity, setSeverity] = useState("");

  const [loading, setLoading] = useState(true);
  const [assetsLoading, setAssetsLoading] = useState(true);

  const [error, setError] = useState("");
  const [assetError, setAssetError] = useState("");

  const [actionLoading, setActionLoading] = useState(null);

  // LOAD ALERTS
  const loadAlerts = useCallback(async () => {
    try {
      setLoading(true);
      setError("");

      const data = await securityApi.getAlerts(status);

      const records = Array.isArray(data)
        ? data
        : data.alerts || data.content || [];

      setAlerts(records);
    } catch (err) {
      setError(err.message || "Unable to load alerts.");
    } finally {
      setLoading(false);
    }
  }, [status]);

  // LOAD REGISTERED ASSETS
  const loadAssets = useCallback(async () => {
    try {
      setAssetsLoading(true);
      setAssetError("");

      const data = await securityApi.getAssets();

      setAssets(
        Array.isArray(data)
          ? data
          : data.assets || data.content || []
      );
    } catch (err) {
      setAssetError(
        err.message || "Unable to load registered assets."
      );
    } finally {
      setAssetsLoading(false);
    }
  }, []);

  useEffect(() => {
    loadAlerts();
  }, [loadAlerts]);

  useEffect(() => {
    loadAssets();
  }, [loadAssets]);

  // REFRESH BOTH SECTIONS
  const refreshData = () => {
    loadAlerts();
    loadAssets();
  };

  // ACKNOWLEDGE / RESOLVE ALERT
  const performAction = async (action, alertId) => {
    try {
      setActionLoading(`${action}-${alertId}`);
      setError("");

      if (action === "acknowledge") {
        await securityApi.acknowledgeAlert(alertId);
      }

      if (action === "resolve") {
        await securityApi.resolveAlert(alertId);
      }

      await loadAlerts();
    } catch (err) {
      setError(err.message || "Unable to update alert.");
    } finally {
      setActionLoading(null);
    }
  };

  // STATISTICS
  const totalAlerts = alerts.length;

  const criticalCount = alerts.filter(
    (alert) => normalizeSeverity(alert.severity) === "critical"
  ).length;

  const highCount = alerts.filter(
    (alert) => normalizeSeverity(alert.severity) === "high"
  ).length;

  const mediumCount = alerts.filter(
    (alert) => normalizeSeverity(alert.severity) === "medium"
  ).length;

  const newCount = alerts.filter(
    (alert) => normalizeStatus(alert.status) === "NEW"
  ).length;

  const acknowledgedCount = alerts.filter(
    (alert) =>
      normalizeStatus(alert.status) === "ACKNOWLEDGED"
  ).length;

  const resolvedCount = alerts.filter(
    (alert) => normalizeStatus(alert.status) === "RESOLVED"
  ).length;

  const filteredAlerts = severity
    ? alerts.filter(
        (alert) =>
          normalizeStatus(alert.severity) === severity
      )
    : alerts;

  return (
    <div className="security-page">

      {/* PAGE HEADER */}
      <div className="page-heading">
        <div>
          <p className="eyebrow">SECURITY OPERATIONS</p>

          <h1>Alert Management</h1>

          <p>
            Automatically generated security alerts from
            system monitoring and threat detection.
          </p>
        </div>

        <button
          type="button"
          className="refresh-btn"
          onClick={refreshData}
          disabled={loading || assetsLoading}
        >
          ↻ Refresh
        </button>
      </div>

      {/* ALERT STATISTICS */}
      <div className="security-stats">

        <div className="security-stat">
          <span>Total Alerts</span>
          <strong>{totalAlerts}</strong>
        </div>

        <div className="security-stat critical">
          <span>Critical Alerts</span>
          <strong>{criticalCount}</strong>
        </div>

        <div className="security-stat high">
          <span>High Alerts</span>
          <strong>{highCount}</strong>
        </div>

        <div className="security-stat">
          <span>Medium Alerts</span>
          <strong>{mediumCount}</strong>
        </div>

      </div>

      {/* ALERT STATUS OVERVIEW */}
      <div className="security-stats">

        <div className="security-stat">
          <span>New</span>
          <strong>{newCount}</strong>
        </div>

        <div className="security-stat">
          <span>Acknowledged</span>
          <strong>{acknowledgedCount}</strong>
        </div>

        <div className="security-stat">
          <span>Resolved</span>
          <strong>{resolvedCount}</strong>
        </div>

      </div>

      {/* REGISTERED ASSETS */}
      <div className="table-panel">

        <div className="table-toolbar">
          <div>
            <h2>Registered Assets</h2>
            <p>
              Systems connected to Cloud Monitoring System.
            </p>
          </div>

          <span className="status-pill">
            {assets.length} Assets
          </span>
        </div>

        {assetError && (
          <div className="error-message">
            {assetError}
          </div>
        )}

        {assetsLoading ? (
          <p className="empty-state">
            Loading registered assets...
          </p>
        ) : assets.length === 0 ? (
          <p className="empty-state">
            No registered assets found.
          </p>
        ) : (
          <div className="table-scroll">
            <table className="security-table">

              <thead>
                <tr>
                  <th>Asset Name</th>
                  <th>Asset ID</th>
                  <th>Agent ID</th>
                  <th>IP Address</th>
                  <th>Provider</th>
                  <th>Operating System</th>
                </tr>
              </thead>

              <tbody>
                {assets.map((asset) => (
                  <tr key={asset.id}>
                    <td>
                      <strong>{asset.name || "—"}</strong>
                    </td>

                    <td>{asset.id || "—"}</td>

                    <td>{asset.agentId || "Not linked"}</td>

                    <td>{asset.ipAddress || "—"}</td>

                    <td>{asset.provider || "—"}</td>

                    <td>{asset.operatingSystem || "—"}</td>
                  </tr>
                ))}
              </tbody>

            </table>
          </div>
        )}

      </div>

      {/* SECURITY ALERTS */}
      <div className="table-panel">

        <div className="table-toolbar">
          <div>
            <h2>Security Alerts</h2>

            <p>
              Detected threats generated by the alert rule engine.
            </p>
          </div>

          <div className="inline-control">

            <select
              value={status}
              onChange={(event) =>
                setStatus(event.target.value)
              }
            >
              <option value="">All Statuses</option>
              <option value="NEW">New</option>
              <option value="ACKNOWLEDGED">
                Acknowledged
              </option>
              <option value="RESOLVED">Resolved</option>
            </select>

            <select
              value={severity}
              onChange={(event) =>
                setSeverity(event.target.value)
              }
            >
              <option value="">All Severities</option>
              <option value="CRITICAL">Critical</option>
              <option value="HIGH">High</option>
              <option value="MEDIUM">Medium</option>
              <option value="LOW">Low</option>
            </select>

          </div>
        </div>

        {error && (
          <div className="error-message">
            {error}
          </div>
        )}

        {loading ? (
          <p className="empty-state">
            Loading security alerts...
          </p>
        ) : filteredAlerts.length === 0 ? (
          <p className="empty-state">
            No alerts found.
          </p>
        ) : (
          <div className="table-scroll">

            <table className="security-table">

              <thead>
                <tr>
                  <th>Alert Details</th>
                  <th>Rule</th>
                  <th>Severity</th>
                  <th>Asset</th>
                  <th>Source IP</th>
                  <th>Event Type</th>
                  <th>Status</th>
                  <th>Detected At</th>
                  <th>Actions</th>
                </tr>
              </thead>

              <tbody>

                {filteredAlerts.map((alert) => {
                  const currentStatus =
                    normalizeStatus(alert.status);

                  const isAcknowledging =
                    actionLoading ===
                    `acknowledge-${alert.id}`;

                  const isResolving =
                    actionLoading ===
                    `resolve-${alert.id}`;

                  return (
                    <tr key={alert.id}>

                      <td>
                        <strong>
                          {alert.title || "Security Alert"}
                        </strong>

                        <small>
                          {alert.description || "No description"}
                        </small>

                        <small>
                          Alert ID: #{alert.id}
                        </small>
                      </td>

                      <td>
                        {alert.ruleCode || "—"}
                      </td>

                      <td>
                        <span
                          className={`severity ${normalizeSeverity(
                            alert.severity
                          )}`}
                        >
                          {alert.severity || "UNKNOWN"}
                        </span>
                      </td>

                      <td>
                        {alert.assetId ? (
                          <>
                            <strong>
                              {alert.assetName || "Unknown Asset"}
                            </strong>

                            <small>
                              ID: {alert.assetId}
                            </small>

                            <small>
                              {alert.assetIpAddress || "IP unavailable"}
                            </small>
                          </>
                        ) : (
                          "Asset not linked"
                        )}
                      </td>

                      <td>
                        {alert.sourceIp || "—"}
                      </td>

                      <td>
                        {alert.eventType || alert.category || "—"}
                      </td>

                      <td>
                        <span
                          className={`status-pill ${currentStatus.toLowerCase()}`}
                        >
                          {currentStatus || "UNKNOWN"}
                        </span>
                      </td>

                      <td>
                        {formatDate(
                          alert.eventTimestamp || alert.createdAt
                        )}
                      </td>

                      <td>
                        <div className="action-group">

                          {currentStatus === "NEW" && (
                            <button
                              type="button"
                              disabled={Boolean(actionLoading)}
                              onClick={() =>
                                performAction(
                                  "acknowledge",
                                  alert.id
                                )
                              }
                            >
                              {isAcknowledging
                                ? "Updating..."
                                : "Acknowledge"}
                            </button>
                          )}

                          {currentStatus !== "RESOLVED" && (
                            <button
                              type="button"
                              className="secondary-action"
                              disabled={Boolean(actionLoading)}
                              onClick={() =>
                                performAction(
                                  "resolve",
                                  alert.id
                                )
                              }
                            >
                              {isResolving
                                ? "Updating..."
                                : "Resolve"}
                            </button>
                          )}

                          {currentStatus === "RESOLVED" && (
                            <span className="resolved-note">
                              Resolved
                            </span>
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

    </div>
  );
}
