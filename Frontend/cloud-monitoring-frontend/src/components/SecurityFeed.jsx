import Panel from "./panel";
import { useLiveMonitorEvents } from "../hooks/useLiveMonitorEvents";

const STATUS_LABEL = {
  live: { text: "● Live", color: "#00dfaa" },
  connecting: { text: "● Connecting…", color: "#ff8b19" },
  offline: { text: "● Offline – retrying", color: "#ff303c" },
  unauthorized: { text: "● Login expired", color: "#ff303c" },
};

function severityColor(severity) {
  switch ((severity || "").toLowerCase()) {
    case "critical":
    case "high":
      return "#ff303c";
    case "medium":
      return "#ff8b19";
    case "low":
      return "#f5d547";
    default:
      return "#00dfaa";
  }
}

function eventTitle(event) {
  const type = (event.eventType || "event").replace(/_/g, " ");
  return `${type.charAt(0).toUpperCase()}${type.slice(1)}`;
}

function eventDetail(event) {
  return (
    event.filePath ||
    event.domain ||
    event.destinationIp ||
    event.sourceIp ||
    event.username ||
    event.source ||
    ""
  );
}

function timeAgo(value) {
  if (!value) return "";
  const seconds = Math.max(0, Math.round((Date.now() - new Date(value)) / 1000));
  if (seconds < 60) return `${seconds}s ago`;
  if (seconds < 3600) return `${Math.floor(seconds / 60)} min ago`;
  if (seconds < 86400) return `${Math.floor(seconds / 3600)} h ago`;
  return new Date(value).toLocaleDateString();
}

// Routine measurements (CPU/RAM per process, disk usage) arrive several times a
// second and would push real activity out of the feed. They stay in the
// database and on the System Activity page.
// Informational churn in the Windows Temp folder (installers, PowerShell, browsers)
// is hidden too; anything flagged low/medium/high there is still shown.
const isNotable = (event) => {
  if (String(event.eventType || "").includes("snapshot")) return false;
  const inTemp = /\\appdata\\local\\temp\\/i.test(event.filePath || "");
  const informational = !event.severity || event.severity.toLowerCase() === "informational";
  return !(inTemp && informational);
};

function SecurityFeed({ onOpenModule }) {
  const { events, status } = useLiveMonitorEvents(8, isNotable);
  const badge = STATUS_LABEL[status] || STATUS_LABEL.connecting;

  return (
    <Panel
      title="Live Security Feed"
      action="View All"
      onAction={() => onOpenModule("System Activity Monitoring")}
      className="cm-feed-panel"
    >
      <small style={{ color: badge.color, display: "block", marginBottom: 6 }}>
        {badge.text}
      </small>

      <div className="cm-feed-list">
        {events.length === 0 && (
          <div className="cm-feed-item">
            <span />
            <div>
              <p>No monitoring events yet</p>
              <small>Start the monitor and sync to see live activity.</small>
            </div>
            <span />
          </div>
        )}

        {events.map((event) => {
          const dotColor = severityColor(event.severity);

          return (
            <div className="cm-feed-item" key={event.id}>
              <span
                className="cm-feed-dot"
                style={{ background: dotColor, color: dotColor }}
              />

              <div>
                <p>{eventTitle(event)}</p>
                <small title={eventDetail(event)} style={{ wordBreak: "break-all" }}>
                  {event.eventCategory}
                  {eventDetail(event) ? ` · ${eventDetail(event)}` : ""}
                </small>
              </div>

              <span className="cm-feed-time">{timeAgo(event.timestamp)}</span>
            </div>
          );
        })}
      </div>
    </Panel>
  );
}

export default SecurityFeed;
