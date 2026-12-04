
import React from "react";

function getRiskLevel(score = 0) {
  if (score >= 85) return "Critical";
  if (score >= 70) return "High";
  if (score >= 40) return "Medium";
  return "Low";
}

function getConnectionStatus(lastSeen) {
  if (!lastSeen) return "Offline";

  const timestamp = new Date(lastSeen).getTime();

  if (Number.isNaN(timestamp)) return "Offline";

  const age = Date.now() - timestamp;

  return age >= 0 && age <= 5 * 60 * 1000
    ? "Online"
    : "Offline";
}

function normalizePatchStatus(status) {
  const value = String(status || "").trim().toLowerCase();

  if (["updated", "patched", "up-to-date", "up to date"].includes(value)) {
    return "Patched";
  }

  if (["pending", "patch pending"].includes(value)) {
    return "Pending";
  }

  if (["outdated", "unpatched", "vulnerable"].includes(value)) {
    return "Outdated";
  }

  return status || "Unknown";
}

function AssetTable({
  assets = [],
  onViewAsset,
  onEditAsset,
  onDeleteAsset,
}) {
  return (
    <section className="asset-table-section">
      <div className="asset-table-heading">
        <div>
          <h3>Registered Assets</h3>
          <p>
            Infrastructure records retrieved from your backend database.
          </p>
        </div>

        <span className="asset-record-count">
          {assets.length} Records
        </span>
      </div>

      <div className="asset-table-wrapper">
        <table className="asset-table">
          <thead>
            <tr>
              <th>Asset</th>
              <th>Agent ID</th>
              <th>Type</th>
              <th>Operating System</th>
              <th>Provider</th>
              <th>Environment</th>
              <th>Connection</th>
              <th>Owner</th>
              <th>Criticality</th>
              <th>Risk Score</th>
              <th>Patch Status</th>
              <th>Actions</th>
            </tr>
          </thead>

          <tbody>
            {assets.length > 0 ? (
              assets.map((asset) => {
                const riskScore = Math.min(
                  Math.max(Number(asset.riskScore) || 0, 0),
                  100
                );

                const riskLevel = getRiskLevel(riskScore);
                const connectionStatus = getConnectionStatus(asset.lastSeen);
                const patchStatus = normalizePatchStatus(asset.patchStatus);

                return (
                  <tr key={asset.id}>
                    <td>
                      <div className="asset-name-cell">
                        <strong>{asset.name || "-"}</strong>
                        <small>{asset.id || "-"}</small>
                      </div>
                    </td>

                    <td>{asset.agentId || "Not linked"}</td>
                    <td>{asset.type || "-"}</td>
                    <td>{asset.operatingSystem || "N/A"}</td>

                    <td>
                      <span
                        className={`asset-provider ${
                          asset.provider?.toLowerCase() || ""
                        }`}
                      >
                        {asset.provider || "-"}
                      </span>
                    </td>

                    <td>{asset.environment || "-"}</td>

                    <td>
                      <span
                        className={`asset-connection-status ${
                          connectionStatus.toLowerCase()
                        }`}
                      >
                        <span className="connection-dot" />
                        {connectionStatus}
                      </span>
                    </td>

                    <td>{asset.owner || "-"}</td>

                    <td>
                      <span
                        className={`asset-status ${
                          asset.criticality?.toLowerCase() || ""
                        }`}
                      >
                        {asset.criticality || "-"}
                      </span>
                    </td>

                    <td>
                      <div className="asset-risk-cell">
                        <strong>{riskScore}</strong>

                        <div className="asset-risk-bar">
                          <span
                            className={riskLevel.toLowerCase()}
                            style={{ width: `${riskScore}%` }}
                          />
                        </div>
                      </div>
                    </td>

                    <td>
                      <span
                        className={`asset-status ${
                          patchStatus.toLowerCase()
                        }`}
                      >
                        {patchStatus}
                      </span>
                    </td>

                    <td>
                      <div className="asset-action-buttons">
                        <button
                          type="button"
                          title="View asset"
                          onClick={() => onViewAsset?.(asset)}
                        >
                          ◉
                        </button>

                        <button
                          type="button"
                          title="Edit asset"
                          onClick={() => onEditAsset?.(asset)}
                        >
                          ✎
                        </button>

                        <button
                          type="button"
                          title="Delete asset"
                          onClick={() => onDeleteAsset?.(asset.id)}
                        >
                          🗑
                        </button>
                      </div>
                    </td>
                  </tr>
                );
              })
            ) : (
              <tr>
                <td colSpan="12" className="asset-empty-state">
                  <div>▣</div>
                  <strong>No assets found</strong>
                  <p>
                    No matching records were returned by the backend.
                  </p>
                </td>
              </tr>
            )}
          </tbody>
        </table>
      </div>
    </section>
  );
}

export default AssetTable;
