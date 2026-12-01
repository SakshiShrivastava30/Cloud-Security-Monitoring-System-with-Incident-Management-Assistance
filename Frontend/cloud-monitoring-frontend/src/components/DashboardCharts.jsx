import Panel from "./panel";
import SecurityFeed from "./SecurityFeed";
import { useDashboardSummary } from "../hooks/useDashboardSummary";

// Monitor event severities (the Python agent uses these four levels)
const EVENT_SERIES = [
  { key: "high", label: "High", color: "#ff4149" },
  { key: "medium", label: "Medium", color: "#ff8a00" },
  { key: "low", label: "Low", color: "#ffd21a" },
  { key: "informational", label: "Info", color: "#168dff" },
];

const ALERT_SEVERITIES = [
  { key: "CRITICAL", label: "Critical", color: "#ff343c" },
  { key: "HIGH", label: "High", color: "#ff8a00" },
  { key: "MEDIUM", label: "Medium", color: "#ffd21a" },
  { key: "LOW", label: "Low", color: "#168dff" },
];

const WIDTH = 550;
const TOP = 15;
const BOTTOM = 170;

function ActivityChart({ activity }) {
  if (!activity?.length) {
    return <p className="cm-chart-empty">Loading activity…</p>;
  }

  const max = Math.max(
    1,
    ...activity.flatMap((point) => EVENT_SERIES.map((s) => point[s.key] || 0))
  );
  const step = activity.length > 1 ? WIDTH / (activity.length - 1) : WIDTH;
  const y = (value) => BOTTOM - (value / max) * (BOTTOM - TOP);

  return (
    <svg viewBox="0 0 550 195" className="cm-chart">
      {[TOP, (TOP + BOTTOM) / 2, BOTTOM].map((lineY) => (
        <line key={lineY} x1="0" y1={lineY} x2={WIDTH} y2={lineY} stroke="#123149" strokeWidth="1" />
      ))}

      <text x="2" y={TOP - 3} fill="#91a9c4" fontSize="9">
        {max.toLocaleString()} events/h
      </text>

      {EVENT_SERIES.map((series) => (
        <polyline
          key={series.key}
          points={activity.map((p, i) => `${i * step},${y(p[series.key] || 0)}`).join(" ")}
          fill="none"
          stroke={series.color}
          strokeWidth="2"
          strokeLinejoin="round"
          strokeLinecap="round"
        >
          <title>{series.label}</title>
        </polyline>
      ))}

      {activity.map((point, i) =>
        i % 4 === 0 ? (
          <text
            key={point.hour}
            x={Math.min(i * step, WIDTH - 28)}
            y="190"
            fill="#91a9c4"
            fontSize="10"
          >
            {new Date(point.hour).toLocaleTimeString([], { hour: "2-digit", minute: "2-digit" })}
          </text>
        ) : null
      )}
    </svg>
  );
}

function AlertSeverityChart({ bySeverity }) {
  const counts = ALERT_SEVERITIES.map((s) => bySeverity?.[s.key] || 0);
  const total = counts.reduce((a, b) => a + b, 0);

  let start = 0;
  const stops = ALERT_SEVERITIES.map((s, i) => {
    const pct = total ? (counts[i] / total) * 100 : 0;
    const stop = `${s.color} ${start}% ${start + pct}%`;
    start += pct;
    return stop;
  });

  return (
    <div className="cm-severity-content">
      <div
        className="cm-donut"
        style={{
          background: total ? `conic-gradient(${stops.join(", ")})` : "#123149",
        }}
      >
        <div>
          <strong>{bySeverity ? total : "…"}</strong>
          <span>Open</span>
        </div>
      </div>

      <div className="cm-legend">
        {ALERT_SEVERITIES.map((s, i) => (
          <div className="cm-legend-row" key={s.key}>
            <i style={{ background: s.color }} />
            <span>{s.label}</span>
            <b>
              {counts[i]}
              {total ? ` (${Math.round((counts[i] / total) * 100)}%)` : ""}
            </b>
          </div>
        ))}
      </div>
    </div>
  );
}

function DashboardCharts({ onOpenModule }) {
  const { summary, error } = useDashboardSummary(24);

  return (
    <div className="cm-grid-top">
      {/* Monitoring events per hour, last 24 h */}
      <Panel title="Security Event Activity (last 24 h)">
        <div className="cm-chart-legend">
          {EVENT_SERIES.map((s) => (
            <span key={s.key}>
              <i style={{ background: s.color }} />
              {s.label}
            </span>
          ))}
        </div>

        {error ? (
          <p className="cm-chart-empty">Could not load activity: {error}</p>
        ) : (
          <ActivityChart activity={summary?.eventActivity} />
        )}
      </Panel>

      {/* Open alerts from the alert engine */}
      <Panel
        title="Open Alerts by Severity"
        action="View"
        onAction={() => onOpenModule("Alert Engine")}
      >
        <AlertSeverityChart bySeverity={summary?.alerts?.openBySeverity} />
      </Panel>

      <SecurityFeed onOpenModule={onOpenModule} />
    </div>
  );
}

export default DashboardCharts;
