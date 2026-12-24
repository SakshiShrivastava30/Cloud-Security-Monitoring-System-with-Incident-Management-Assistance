
import { useEffect, useState } from "react";
import { securityApi } from "../../services/securityApi";

function parseFindings(text) {
  try {
    const parsed = JSON.parse(text || "[]");
    return Array.isArray(parsed) ? parsed : [];
  } catch {
    return [];
  }
}

function parseDetails(text) {
  try {
    const parsed = JSON.parse(text || "{}");
    return parsed && typeof parsed === "object" ? parsed : {};
  } catch {
    return {};
  }
}

const DEVICE_EVENTS = {
  usb_device_connected: "Connected",
  usb_device_disconnected: "Removed",
  removable_volume_detected: "Drive mounted",
  removable_volume_removed: "Drive removed",
  removable_volume_scan_completed: "Drive scanned",
};

function AssetDetails({ asset, onClose, onEdit }) {
  const [deviceHistory, setDeviceHistory] = useState([]);
  const agentId = asset?.agentId;
  const assetId = asset?.id;

  // USB / removable-drive activity reported by this asset's agent
  useEffect(() => {
    if (!agentId || !assetId) return undefined;
    let cancelled = false;
    securityApi
      .getAssetDevices(assetId)
      .then((rows) => {
        if (!cancelled) setDeviceHistory(Array.isArray(rows) ? rows.slice(0, 15) : []);
      })
      .catch(() => {
        if (!cancelled) setDeviceHistory([]);
      });
    return () => {
      cancelled = true;
    };
  }, [agentId, assetId]);

  if (!asset) return null;

  const details = [
    { label: "Asset ID", value: asset.id },
    { label: "Asset Name", value: asset.name },
    { label: "Asset Type", value: asset.type },
    { label: "Cloud Provider", value: asset.provider },
    { label: "Region", value: asset.region },
    { label: "Operating System", value: asset.operatingSystem },
    { label: "Owner", value: asset.owner },
    { label: "Department", value: asset.department },
    { label: "Environment", value: asset.environment },
    { label: "IP Address", value: asset.ipAddress },
    { label: "Criticality", value: asset.criticality },
    { label: "Patch Status", value: asset.patchStatus },
    { label: "Vulnerabilities", value: asset.vulnerabilities },
    { label: "Risk Score", value: `${asset.riskScore}/100` },
    { label: "Last Seen", value: asset.lastSeen },
    { label: "Created At", value: asset.createdAt },
  ];

  const isDiscovered = Boolean(asset.agentId);

  const formatGb = (value) =>
    value === null || value === undefined ? null : `${value} GB`;

  const formatDate = (value) => {
    if (!value) return null;
    const date = new Date(value);
    return Number.isNaN(date.getTime()) ? value : date.toLocaleString();
  };

  const discovered = [
    { label: "Agent ID", value: asset.agentId },
    { label: "Hostname", value: asset.hostname },
    { label: "OS Version", value: asset.osVersion },
    { label: "Architecture", value: asset.architecture },
    {
      label: "Device",
      value:
        [asset.manufacturer, asset.model].filter(Boolean).join(" ") || null,
    },
    { label: "MAC Address", value: asset.macAddress },
    { label: "CPU", value: asset.cpuModel },
    {
      label: "CPU Cores / Threads",
      value:
        asset.cpuCores || asset.cpuThreads
          ? `${asset.cpuCores ?? "?"} / ${asset.cpuThreads ?? "?"}`
          : null,
    },
    { label: "RAM", value: formatGb(asset.ramTotalGb) },
    {
      label: "Storage (free / total)",
      value:
        asset.storageTotalGb != null
          ? `${asset.storageFreeGb ?? "?"} / ${asset.storageTotalGb} GB`
          : null,
    },
    { label: "Logged-in User", value: asset.loggedInUser },
    { label: "Last Discovered", value: formatDate(asset.lastDiscoveredAt) },
  ];

  const findings = parseFindings(asset.vulnerabilityDetails);
  const discoveryInfo = parseDetails(asset.discoveryDetails);
  const usbNow = Array.isArray(discoveryInfo.usbDevices) ? discoveryInfo.usbDevices : [];
  const openPorts = (Array.isArray(discoveryInfo.listeningPorts) ? discoveryInfo.listeningPorts : [])
    .filter((p) => p.network);

  const getRiskLevel = (score) => {
    if (score >= 85) return "Critical";
    if (score >= 70) return "High";
    if (score >= 40) return "Medium";
    return "Low";
  };

  return (
    <div
      className="asset-modal-overlay"
      onClick={onClose}
    >
      <section
        className="asset-details-modal"
        role="dialog"
        aria-modal="true"
        aria-labelledby="asset-details-title"
        onClick={(event) => event.stopPropagation()}
      >
        <div className="asset-details-header">
          <div>
            <span className="asset-details-eyebrow">
              CLOUD RESOURCE DETAILS
            </span>

            <h2 id="asset-details-title">
              {asset.name}
            </h2>

            <p>{asset.id}</p>
          </div>

          <button
            type="button"
            className="asset-modal-close"
            onClick={onClose}
            aria-label="Close asset details"
          >
            ×
          </button>
        </div>

        <div className="asset-details-risk">
          <div>
            <span>Asset Risk Score</span>
            <h3>{asset.riskScore}/100</h3>
            <strong className={getRiskLevel(asset.riskScore).toLowerCase()}>
              {getRiskLevel(asset.riskScore)} Risk
            </strong>
          </div>

          <div className="asset-details-risk-bar">
            <span
              style={{
                width: `${Math.min(
                  Math.max(asset.riskScore, 0),
                  100
                )}%`,
              }}
            />
          </div>
        </div>

        <div className="asset-details-section">
          <h3>Asset Information</h3>

          <div className="asset-details-grid">
            {details.map((item) => (
              <div className="asset-detail-item" key={item.label}>
                <span>{item.label}</span>
                <strong>{item.value ?? "N/A"}</strong>
              </div>
            ))}
          </div>
        </div>

        {isDiscovered && (
          <div className="asset-details-section">
            <h3>Discovered by Monitoring Agent</h3>

            <div className="asset-details-grid">
              {discovered.map((item) => (
                <div className="asset-detail-item" key={item.label}>
                  <span>{item.label}</span>
                  <strong>{item.value ?? "N/A"}</strong>
                </div>
              ))}
            </div>
          </div>
        )}

        {isDiscovered && (
          <div className="asset-details-section">
            <h3>Security Weaknesses Found ({findings.length})</h3>

            {findings.length === 0 ? (
              <p className="asset-findings-empty">
                No weaknesses found by the last scan.
              </p>
            ) : (
              <ul className="asset-findings">
                {findings.map((finding) => (
                  <li key={finding.check}>
                    <span
                      className={`asset-finding-sev ${String(
                        finding.severity || ""
                      ).toLowerCase()}`}
                    >
                      {finding.severity}
                    </span>
                    <div>
                      <strong>{finding.title}</strong>
                      <small>{finding.recommendation}</small>
                    </div>
                  </li>
                ))}
              </ul>
            )}

            <p className="asset-findings-note">
              Basic configuration checks (antivirus, firewall, updates, UAC,
              SMBv1, Guest, RDP, BitLocker, disk space) and risky open ports,
              not a full CVE scan.
            </p>
          </div>
        )}

        {isDiscovered && (
          <div className="asset-details-section">
            <h3>Open Network Ports ({openPorts.length})</h3>
            {openPorts.length === 0 ? (
              <p className="asset-findings-empty">
                No ports open to the network in the last report.
              </p>
            ) : (
              <div className="asset-chip-list">
                {openPorts.map((p) => (
                  <span className="asset-chip" key={p.port}>
                    {p.port}
                    {p.process ? ` · ${p.process}` : ""}
                  </span>
                ))}
              </div>
            )}
          </div>
        )}

        {isDiscovered && (
          <div className="asset-details-section">
            <h3>USB Devices Plugged In ({usbNow.length})</h3>
            {usbNow.length === 0 ? (
              <p className="asset-findings-empty">
                No USB devices in the last report (Windows only).
              </p>
            ) : (
              <ul className="asset-device-list">
                {usbNow.map((d) => (
                  <li key={`${d.name}-${d.class}`}>
                    <strong>{d.name}</strong>
                    <small>
                      {[d.class, d.manufacturer].filter(Boolean).join(" · ")}
                    </small>
                  </li>
                ))}
              </ul>
            )}

            <h3 className="asset-subheading">Recent USB Activity</h3>
            {deviceHistory.length === 0 ? (
              <p className="asset-findings-empty">
                No USB or removable-drive events recorded yet.
              </p>
            ) : (
              <ul className="asset-device-list">
                {deviceHistory.map((d, i) => (
                  <li key={`${d.time}-${i}`}>
                    <strong>
                      {DEVICE_EVENTS[d.type] || d.type}: {d.name || d.drive || "Unknown device"}
                    </strong>
                    <small>
                      {formatDate(d.time)}
                      {d.deviceClass ? ` · ${d.deviceClass}` : ""}
                    </small>
                  </li>
                ))}
              </ul>
            )}
          </div>
        )}

        <div className="asset-details-footer">
          <button
            type="button"
            className="asset-secondary-btn"
            onClick={onClose}
          >
            Close
          </button>

          {onEdit && (
            <button
              type="button"
              className="asset-primary-btn"
              onClick={() => onEdit(asset)}
            >
              ✎ Edit Asset
            </button>
          )}
        </div>
      </section>
    </div>
  );
}

export default AssetDetails;
