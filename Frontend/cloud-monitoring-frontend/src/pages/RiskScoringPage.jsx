import { useEffect, useState } from "react";
import { securityApi } from "../services/securityApi";
import KnowledgeGuide from "../components/KnowledgeGuide";
import "./SecurityPages.css";
import "./GovernancePages.css";
import "./RiskKnowledge.css";

// Risk Scoring Engine: a 0-100 score per asset from its alerts, incidents,
// criticality, vulnerabilities and patch status (scoring model by Bhuvan).
// Scores update automatically; this page explains where each score comes from.

const PARTS = [
  ["threat", "Threats (alerts)", "#fb7185"],
  ["incidents", "Incidents", "#fb923c"],
  ["criticality", "Criticality", "#a78bfa"],
  ["vulnerabilities", "Vulnerabilities", "#facc15"],
  ["patch", "Patch status", "#38bdf8"],
];

const LEVEL_LABEL = { CRITICAL: "Critical", HIGH: "High", MEDIUM: "Medium", LOW: "Low" };

function levelClass(level) {
  return String(level || "low").toLowerCase();
}

function Breakdown({ components, compact }) {
  return (
    <div className={`risk-stack ${compact ? "compact" : ""}`} aria-label="Score breakdown">
      {PARTS.map(([key, label, color]) => {
        const points = components?.[key]?.points ?? 0;
        if (points <= 0) return null;
        return (
          <span
            key={key}
            style={{ width: `${points}%`, background: color }}
            title={`${label}: ${points} points`}
          />
        );
      })}
    </div>
  );
}

function Change({ value }) {
  if (value === null || value === undefined) return <span className="kb-muted">new</span>;
  if (value === 0) return <span className="kb-muted">no change</span>;
  return (
    <span className={value > 0 ? "risk-up" : "risk-down"}>
      {value > 0 ? "▲" : "▼"} {Math.abs(value)}
    </span>
  );
}

function Sparkline({ points }) {
  if (!points || points.length < 2) {
    return <p className="kb-muted">The trend appears once the score has been recorded a few times.</p>;
  }
  const w = 460;
  const h = 90;
  const t0 = new Date(points[0].recordedAt).getTime();
  const t1 = new Date(points[points.length - 1].recordedAt).getTime() || t0 + 1;
  const x = (p) => ((new Date(p.recordedAt).getTime() - t0) / Math.max(1, t1 - t0)) * (w - 10) + 5;
  const y = (p) => h - 5 - (p.score / 100) * (h - 10);
  // Step line: a score holds until the next recorded change
  let d = `M ${x(points[0])} ${y(points[0])}`;
  for (let i = 1; i < points.length; i++) {
    d += ` H ${x(points[i])} V ${y(points[i])}`;
  }
  return (
    <svg className="risk-spark" viewBox={`0 0 ${w} ${h}`} role="img" aria-label="Risk score trend">
      {[40, 70, 85].map((v) => (
        <line key={v} x1="0" x2={w} y1={h - 5 - (v / 100) * (h - 10)} y2={h - 5 - (v / 100) * (h - 10)} />
      ))}
      <path d={d} />
    </svg>
  );
}

function AssetDetail({ assetId, onClose, onGuide }) {
  const [data, setData] = useState(null);
  const [error, setError] = useState("");

  useEffect(() => {
    let cancelled = false;
    const timer = setTimeout(async () => {
      try {
        const d = await securityApi.getAssetRisk(assetId, 7);
        if (!cancelled) setData(d);
      } catch (err) {
        if (!cancelled) setError(err.message);
      }
    }, 0);
    return () => {
      cancelled = true;
      clearTimeout(timer);
    };
  }, [assetId]);

  return (
    <div className="gov-overlay" onClick={onClose}>
      <div className="gov-modal kb-modal" onClick={(e) => e.stopPropagation()}>
        <div className="kb-modal-head">
          <div>
            <p className="eyebrow">RISK SCORE</p>
            <h2>{data?.assetName || "Asset"}</h2>
          </div>
          <button type="button" className="kb-close" onClick={onClose} aria-label="Close">
            ✕
          </button>
        </div>
        {error && <div className="error-message">{error}</div>}
        {!data && !error && <p className="kb-muted">Loading...</p>}
        {data && (
          <>
            <div className="risk-detail-score">
              <strong className={levelClass(data.level)}>{data.score}</strong>
              <div>
                <span className={`severity ${levelClass(data.level)}`}>{LEVEL_LABEL[data.level]} risk</span>
                <small>
                  {data.type || "Asset"} · {data.provider || "Unknown provider"}
                  {data.ipAddress ? ` · ${data.ipAddress}` : ""}
                </small>
              </div>
            </div>

            <h4 className="risk-h4">Where the score comes from</h4>
            <ul className="risk-parts">
              {PARTS.map(([key, label, color]) => {
                const c = data.components[key];
                return (
                  <li key={key}>
                    <span className="risk-dot" style={{ background: color }} />
                    <span>{label}</span>
                    <div className="risk-part-bar">
                      <div style={{ width: `${(c.points / c.max) * 100}%`, background: color }} />
                    </div>
                    <b>
                      {c.points} / {c.max}
                    </b>
                  </li>
                );
              })}
            </ul>
            <p className="kb-muted">
              Criticality {data.criticality || "not set"} · {data.vulnerabilities} known weakness
              {data.vulnerabilities === 1 ? "" : "es"} · patch status {data.patchStatus || "unknown"}
            </p>

            <h4 className="risk-h4">Alerts raising the score</h4>
            {data.drivers.length === 0 ? (
              <p className="kb-muted">No active alerts on this asset.</p>
            ) : (
              <ul className="risk-drivers">
                {data.drivers.map((d) => (
                  <li key={d.alertId}>
                    <span className={`severity ${String(d.severity).toLowerCase()}`}>{d.severity}</span>
                    <span>
                      <strong>{d.title}</strong>
                      <small>
                        Alert #{d.alertId} · {String(d.status).toLowerCase()}
                        {d.occurrences > 1 ? ` · seen ${d.occurrences}×` : ""}
                      </small>
                    </span>
                    <b>+{d.points}</b>
                    <button type="button" className="link-btn" onClick={() => onGuide(d)}>
                      Guide
                    </button>
                  </li>
                ))}
              </ul>
            )}

            <h4 className="risk-h4">Last 7 days</h4>
            <Sparkline points={data.history} />
          </>
        )}
      </div>
    </div>
  );
}

export default function RiskScoringPage({ role, onOpenModule }) {
  const canRecalculate = role === "Admin" || role === "Analyst";
  const [data, setData] = useState(null);
  const [error, setError] = useState("");
  const [reloadKey, setReloadKey] = useState(0);
  const [busy, setBusy] = useState(false);
  const [levelFilter, setLevelFilter] = useState("");
  const [selected, setSelected] = useState(null);
  const [guide, setGuide] = useState(null);

  useEffect(() => {
    let cancelled = false;
    const timer = setTimeout(async () => {
      try {
        const d = await securityApi.getRiskOverview();
        if (!cancelled) {
          setData(d);
          setError("");
        }
      } catch (err) {
        if (!cancelled) setError(err.message);
      }
    }, 0);
    return () => {
      cancelled = true;
      clearTimeout(timer);
    };
  }, [reloadKey]);

  useEffect(() => {
    const t = setInterval(() => setReloadKey((k) => k + 1), 60000);
    return () => clearInterval(t);
  }, []);

  async function recalculate() {
    setBusy(true);
    try {
      await securityApi.recalculateRisk();
      setReloadKey((k) => k + 1);
    } catch (err) {
      setError(err.message);
    } finally {
      setBusy(false);
    }
  }

  const summary = data?.summary;
  const assets = (data?.assets || []).filter((a) => !levelFilter || a.level === levelFilter);

  return (
    <div className="security-page">
      <div className="page-heading">
        <div>
          <p className="eyebrow">RISK MANAGEMENT</p>
          <h1>Risk Scoring Engine</h1>
          <p>
            A 0–100 risk score for every asset, calculated from its alerts, incidents,
            criticality, known weaknesses and patch status. Scores update automatically
            every 2 minutes and right after a new alert.
          </p>
        </div>
        <div style={{ display: "flex", gap: 10 }}>
          <button className="refresh-btn" onClick={() => setReloadKey((k) => k + 1)}>
            ↻ Refresh
          </button>
          {canRecalculate && (
            <button className="refresh-btn" onClick={recalculate} disabled={busy}>
              {busy ? "Calculating..." : "⟳ Recalculate now"}
            </button>
          )}
        </div>
      </div>

      {error && <div className="error-message">{error}</div>}

      {summary && (
        <div className="security-stats">
          <div className={`security-stat risk-org ${levelClass(summary.organisationLevel)}`}>
            <span>Organisation risk</span>
            <strong>{LEVEL_LABEL[summary.organisationLevel]}</strong>
            <small>Highest asset score {summary.highest}</small>
          </div>
          <div className="security-stat">
            <span>Average score</span>
            <strong>{summary.average}</strong>
            <small>across {summary.assets} assets</small>
          </div>
          <div className="security-stat critical">
            <span>Critical / High assets</span>
            <strong>
              {summary.byLevel.CRITICAL} / {summary.byLevel.HIGH}
            </strong>
            <small>score 70 or more</small>
          </div>
          <div className="security-stat">
            <span>Medium / Low assets</span>
            <strong>
              {summary.byLevel.MEDIUM} / {summary.byLevel.LOW}
            </strong>
            <small>score below 70</small>
          </div>
        </div>
      )}

      <div className="table-panel">
        <div className="table-toolbar incident-toolbar">
          <div>
            <h2>Assets by risk</h2>
            <p>Click an asset to see what drives its score.</p>
          </div>
          <div className="incident-filters">
            <select value={levelFilter} onChange={(e) => setLevelFilter(e.target.value)}>
              <option value="">All levels</option>
              <option value="CRITICAL">Critical (85+)</option>
              <option value="HIGH">High (70–84)</option>
              <option value="MEDIUM">Medium (40–69)</option>
              <option value="LOW">Low (below 40)</option>
            </select>
          </div>
        </div>

        <div className="risk-legend">
          {PARTS.map(([key, label, color]) => (
            <span key={key}>
              <i style={{ background: color }} /> {label} (max {data?.model?.[key] ?? "–"})
            </span>
          ))}
        </div>

        {!data ? (
          <p className="empty-state">Calculating risk scores...</p>
        ) : assets.length === 0 ? (
          <p className="empty-state">No assets at this level.</p>
        ) : (
          <div className="table-scroll">
            <table className="security-table risk-table">
              <thead>
                <tr>
                  <th>Asset</th>
                  <th>Score</th>
                  <th>Breakdown</th>
                  <th>Open alerts</th>
                  <th>Open incidents</th>
                  <th>24 h</th>
                </tr>
              </thead>
              <tbody>
                {assets.map((a) => (
                  <tr key={a.assetId} onClick={() => setSelected(a.assetId)} className="risk-row">
                    <td>
                      <strong>{a.assetName}</strong>
                      <small>
                        {a.type || "Asset"} · criticality {a.criticality || "not set"}
                      </small>
                    </td>
                    <td>
                      <div className="risk-score-cell">
                        <b className={levelClass(a.level)}>{a.score}</b>
                        <span className={`severity ${levelClass(a.level)}`}>{LEVEL_LABEL[a.level]}</span>
                      </div>
                    </td>
                    <td style={{ minWidth: 220 }}>
                      <Breakdown components={a.components} compact />
                    </td>
                    <td>{a.openAlerts}</td>
                    <td>{a.openIncidents}</td>
                    <td>
                      <Change value={a.change24h} />
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>

      <details className="table-panel risk-model">
        <summary>How the score is calculated</summary>
        <ul>
          <li>
            <b>Threats, up to 40:</b> each alert on the asset adds points by its Knowledge Base
            risk weight × severity × how often it repeated. Resolved alerts fade out over 24 hours.
          </li>
          <li>
            <b>Incidents, up to 25:</b> Low 5, Medium 10, High 18, Critical 25 points. In progress
            counts 60%, resolved fades out over 24 hours, closed counts 0.
          </li>
          <li>
            <b>Criticality, up to 20:</b> Low 5, Medium 10, High 15, Critical 20 (set in Asset Inventory).
          </li>
          <li>
            <b>Vulnerabilities, up to 10:</b> 1–2 weaknesses 3, 3–5 give 6, 6–10 give 8, more give 10.
          </li>
          <li>
            <b>Patch status, up to 5:</b> Pending 3, Outdated 5.
          </li>
          <li>
            Levels: Low below 40, Medium 40–69, High 70–84, Critical 85+. Everyone is notified
            when an asset moves up into High or Critical.
          </li>
        </ul>
      </details>

      {selected && (
        <AssetDetail
          assetId={selected}
          onClose={() => setSelected(null)}
          onGuide={(d) => setGuide(d)}
        />
      )}

      {guide && (
        <KnowledgeGuide
          alertId={guide.alertId}
          title={guide.title}
          onClose={() => setGuide(null)}
          onOpenKnowledgeBase={onOpenModule ? () => onOpenModule("Knowledge Base") : undefined}
        />
      )}
    </div>
  );
}
