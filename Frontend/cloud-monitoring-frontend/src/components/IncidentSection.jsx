
import Panel from "./panel";

import { useDashboardSummary } from "../hooks/useDashboardSummary";

// Database values (CRITICAL, IN_PROGRESS...) -> existing pill classes (Critical, InProgress...)
function pillClass(value) {
  return String(value || "")
    .toLowerCase()
    .split(/[_\s]+/)
    .map((w) => w.charAt(0).toUpperCase() + w.slice(1))
    .join("");
}

function label(value) {
  return String(value || "-")
    .toLowerCase()
    .replace(/_/g, " ")
    .replace(/\b\w/g, (c) => c.toUpperCase());
}

function timeAgo(value) {
  if (!value) return "-";
  const seconds = Math.max(0, (Date.now() - new Date(value).getTime()) / 1000);
  if (Number.isNaN(seconds)) return "-";
  if (seconds < 60) return "just now";
  if (seconds < 3600) return `${Math.floor(seconds / 60)} min ago`;
  if (seconds < 86400) return `${Math.floor(seconds / 3600)} h ago`;
  return `${Math.floor(seconds / 86400)} d ago`;
}

function riskLevel(score, criticality) {
  if (score >= 85) return "Critical";
  if (score >= 70) return "High";
  if (score >= 40) return "Medium";
  const c = pillClass(criticality);
  return ["Critical", "High", "Medium", "Low"].includes(c) ? c : "Low";
}

const PROVIDER_COLORS = {
  "On-Premise": "#04d9f5",
  AWS: "#ff9f1c",
  Azure: "#168dff",
  GCP: "#ffc21b",
};

// Replaces the old hardcoded "Cloud Provider Status" panel with real
// asset counts per provider and live monitoring-agent status.
function InfrastructureStatus({ assets, onOpenModule }) {
  const providers = assets?.byProvider || [];
  const agents = assets?.agents;

  return (
    <Panel
      title="Infrastructure Status"
      action="View All"
      onAction={() => onOpenModule("Asset Inventory")}
    >
      {!assets ? (
        <div className="cm-empty">Loading…</div>
      ) : providers.length === 0 ? (
        <div className="cm-empty">
          No assets yet. Start the monitoring agent or add an asset.
        </div>
      ) : (
        <div className="cm-provider-grid">
          {providers.slice(0, 3).map((p) => {
            // Health = share of this provider's assets with no weaknesses found
            const health = p.count ? Math.round((p.clean / p.count) * 100) : 0;
            const status = p.highRisk > 0
              ? "At Risk"
              : health < 100
                ? "Needs Attention"
                : "Healthy";
            return (
              <article className="cm-provider" key={p.provider}>
                <div style={{ fontSize: 18, fontWeight: 800 }}>
                  {p.provider}
                </div>
                <div className="cm-provider-count">
                  {p.count} asset{p.count === 1 ? "" : "s"} ·{" "}
                  {p.vulnerabilities} weakness
                  {p.vulnerabilities === 1 ? "" : "es"}
                </div>
                <div className="cm-provider-score">{health}% healthy</div>
                <div className="cm-progress">
                  <span
                    style={{
                      width: `${health}%`,
                      background: PROVIDER_COLORS[p.provider] || "#00d6a0",
                    }}
                  />
                </div>
                <div
                  className="cm-provider-status"
                  style={{
                    color:
                      status === "Healthy"
                        ? "#00dfaa"
                        : status === "At Risk"
                          ? "#ff5c7a"
                          : "#ffad17",
                  }}
                >
                  ● &nbsp;{status}
                  {p.agents > 0 && (
                    <span style={{ color: "#a4bed7" }}>
                      {" "}· {p.agentsOnline}/{p.agents} agents online
                    </span>
                  )}
                </div>
              </article>
            );
          })}
        </div>
      )}

      {agents && agents.total > 0 && (
        <div className="cm-agent-status">
          <strong>Monitoring agents:</strong>{" "}
          <span style={{ color: "#00dfaa" }}>{agents.online} online</span>
          {" · "}
          <span style={{ color: agents.total - agents.online ? "#ffad17" : "#a4bed7" }}>
            {agents.total - agents.online} offline
          </span>
          <small>
            {agents.list
              ?.slice(0, 3)
              .map((a) => `${a.name} ${a.online ? "online" : `last seen ${timeAgo(a.lastSeen)}`}`)
              .join(" · ")}
          </small>
        </div>
      )}
    </Panel>
  );
}

function RiskyAssets({ assets, onOpenModule }) {
  const rows = assets?.topRisky || [];

  return (
    <Panel
      title="Top Risky Assets"
      action="View All"
      onAction={() => onOpenModule("Asset Inventory")}
      className="cm-risk-panel"
    >
      <div className="cm-table-wrap">
        <table className="cm-table">
          <thead>
            <tr>
              <th>Asset Name</th>
              <th>Risk</th>
              <th title="Security weaknesses found">Issues</th>
              <th>Provider</th>
              <th>Status</th>
            </tr>
          </thead>

          <tbody>
            {rows.map((asset) => {
              const level = riskLevel(asset.riskScore, asset.criticality);
              return (
                <tr key={asset.id}>
                  <td>{asset.name}</td>
                  <td>
                    <span className={`cm-pill ${level}`}>{asset.riskScore}</span>
                  </td>
                  <td>{asset.vulnerabilities}</td>
                  <td>{asset.provider || "-"}</td>
                  <td>
                    <span className={`cm-pill ${level}`}>{level}</span>
                  </td>
                </tr>
              );
            })}
          </tbody>
        </table>

        {assets && rows.length === 0 && (
          <div className="cm-empty">No assets registered yet.</div>
        )}
      </div>
    </Panel>
  );
}

function QuickActions({ onCreateIncident, onOpenModule, role = "Viewer" }) {
  const canEdit = role === "Admin" || role === "Analyst";
  // Viewers only see actions they can actually complete.
  const allActions = [
    {
      icon: "⚠",
      label: "Create Incident",
      action: onCreateIncident,
      enabled: Boolean(onCreateIncident),
      show: canEdit,
    },
    {
      icon: "⬡",
      label: "Run Scan",
      action: () => onOpenModule("Vulnerability Scanner"),
      enabled: Boolean(onOpenModule),
    },
    {
      icon: "▶",
      label: "Execute Playbook",
      action: () => onOpenModule("Playbook Automation"),
      enabled: Boolean(onOpenModule),
      show: canEdit,
    },
    {
      icon: "▤",
      label: "Generate Report",
      action: () => onOpenModule("Report Generator"),
      enabled: Boolean(onOpenModule),
    },
    {
      icon: "⬡",
      label: "Add Asset",
      action: () => onOpenModule("Asset Inventory"),
      enabled: Boolean(onOpenModule),
      show: canEdit,
    },
    {
      icon: "♟",
      label: "Manage Users",
      action: () => onOpenModule("User & Team Management"),
      enabled: Boolean(onOpenModule),
      show: role === "Admin",
    },
  ];
  const actions = allActions.filter((item) => item.show !== false);

  return (
    <Panel title="Quick Actions">
      <div className="cm-quick-grid">
        {actions.map((item) => (
          <button
            key={item.label}
            type="button"
            className="cm-quick"
            onClick={item.action}
            disabled={!item.enabled}
            title={
              item.enabled
                ? item.label
                : "This functionality is not connected yet"
            }
          >
            <span>{item.icon}</span>
            {item.label}
          </button>
        ))}
      </div>
    </Panel>
  );
}

function RecentIncidents({
  incidents,
  onOpenModule,
}) {
  return (
    <Panel
      title="Recent Incidents"
      action="View All"
      onAction={() => onOpenModule("Incident Management")}
    >
      <div className="cm-table-wrap">
        <table className="cm-table">
          <thead>
            <tr>
              <th>ID</th>
              <th>Title</th>
              <th>Severity</th>
              <th>Status</th>
              <th>Source</th>
              <th>Assigned To</th>
              <th>Created</th>
            </tr>
          </thead>

          <tbody>
            {incidents.map((incident) => (
              <tr key={incident.id}>
                <td>INC-{String(incident.id).padStart(3, "0")}</td>
                <td>{incident.title}</td>
                <td>
                  <span className={`cm-pill ${pillClass(incident.severity)}`}>
                    ✦ {label(incident.severity)}
                  </span>
                </td>
                <td>
                  <span className={`cm-pill ${pillClass(incident.status)}`}>
                    {label(incident.status)}
                  </span>
                </td>
                <td>{incident.alertId ? `Alert #${incident.alertId}` : "Manual"}</td>
                <td>{incident.assignedTo || "Unassigned"}</td>
                <td>{timeAgo(incident.createdAt)}</td>
              </tr>
            ))}
          </tbody>
        </table>

        {incidents.length === 0 && (
          <div className="cm-empty">
            No incidents yet.
          </div>
        )}
      </div>
    </Panel>
  );
}

function IncidentAssistance({
  openIncidents,
  openCount,
  onGetAssistance,
  onOpenModule,
}) {
  const assistanceCards = [
    {
      icon: "💡",
      title: "Suggested Actions",
      description: "Team recommendation & next steps",
      module: "Incident Management",
    },
    {
      icon: "⌕",
      title: "Alert Investigation",
      description: "Review grouped alerts & affected assets",
      module: "Alert Engine",
    },
    {
      icon: "▣",
      title: "Playbook Guidance",
      description: "Step-by-step remediation steps",
      module: "Playbook Automation",
    },
  ];


  return (
    <Panel
      title="Incident Management Assistance"
      action="View"
      onAction={() => onOpenModule("Incident Management")}
    >
      <div className="cm-assist-cards">
        {assistanceCards.map((card) => (
          <button
            key={card.title}
            type="button"
            className="cm-assist-card"
            onClick={() => onOpenModule(card.module)}
          >
            <span>{card.icon}</span>
            <div>
              <strong>{card.title}</strong>
              <small>{card.description}</small>
            </div>
          </button>
        ))}
      </div>

      <div className="cm-assist-list">
        <div className="cm-assist-list-head">
          <span>Open Incidents Needing Assistance</span>
          <span style={{ color: "#00d7f4" }}>
            {openCount} open
          </span>
        </div>

        {openIncidents.slice(0, 3).map((incident) => (
          <div className="cm-assist-row" key={incident.id}>
            <span>INC-{String(incident.id).padStart(3, "0")}</span>
            <span>{incident.title}</span>

            <span className={`cm-pill ${pillClass(incident.severity)}`}>
              {label(incident.severity)}
            </span>

            <button
              type="button"
              className="cm-small-btn"
              onClick={() => onGetAssistance(incident)}
            >
              Get Assistance
            </button>
          </div>
        ))}

        {openIncidents.length === 0 && (
          <div className="cm-empty">
            No open incidents.
          </div>
        )}
      </div>
    </Panel>
  );
}

function IncidentSection({
  role = "Viewer",
  search = "",
  onCreateIncident,
  onOpenModule,
  onGetAssistance,
}) {
  const { summary } = useDashboardSummary(24);
  const recent = summary?.incidents?.recent || [];
  const query = search.trim().toLowerCase();
  const filteredIncidents = query
    ? recent.filter((incident) =>
        `INC-${String(incident.id).padStart(3, "0")} ${incident.title} ${incident.assignedTo || ""}`
          .toLowerCase()
          .includes(query)
      )
    : recent;

  return (
    <>
      <div className="cm-grid-bottom">
        <InfrastructureStatus
          assets={summary?.assets}
          onOpenModule={onOpenModule}
        />

        <RiskyAssets
          assets={summary?.assets}
          onOpenModule={onOpenModule}
        />

        <QuickActions
          role={role}
          onCreateIncident={onCreateIncident}
          onOpenModule={onOpenModule}
        />
      </div>

      <div className="cm-bottom-grid">
        <RecentIncidents
          incidents={filteredIncidents}
          onOpenModule={onOpenModule}
        />

        <IncidentAssistance
          openIncidents={summary?.incidents?.openList || []}
          openCount={summary?.incidents?.open ?? 0}
          onGetAssistance={onGetAssistance}
          onOpenModule={onOpenModule}
        />
      </div>
    </>
  );
}

export default IncidentSection;
