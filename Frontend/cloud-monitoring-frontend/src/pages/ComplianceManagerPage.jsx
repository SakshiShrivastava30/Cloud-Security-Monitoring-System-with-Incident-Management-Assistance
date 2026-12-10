import { Fragment, useEffect, useState } from "react";
import { securityApi } from "../services/securityApi";
import "./SecurityPages.css";
import "./GovernancePages.css";

// Compliance Manager: live control checks mapped to CIS Controls v8 and
// ISO/IEC 27001:2022, evaluated from assets, alerts, incidents, logs and users.

const STATUS_LABEL = {
  PASS: "Pass",
  FAIL: "Fail",
  WARNING: "Warning",
  NOT_APPLICABLE: "N/A",
};

const STATUS_CLASS = {
  PASS: "resolved",
  FAIL: "new",
  WARNING: "acknowledged",
  NOT_APPLICABLE: "closed",
};

export default function ComplianceManagerPage() {
  const [data, setData] = useState(null);
  const [error, setError] = useState("");
  const [loading, setLoading] = useState(true);
  const [reloadKey, setReloadKey] = useState(0);
  const [statusFilter, setStatusFilter] = useState("");
  const [areaFilter, setAreaFilter] = useState("");
  const [open, setOpen] = useState(null);

  useEffect(() => {
    let cancelled = false;
    const t = setTimeout(async () => {
      try {
        const result = await securityApi.getCompliance();
        if (!cancelled) {
          setData(result);
          setError("");
        }
      } catch (err) {
        if (!cancelled) setError(err.message);
      } finally {
        if (!cancelled) setLoading(false);
      }
    }, 0);
    return () => {
      cancelled = true;
      clearTimeout(t);
    };
  }, [reloadKey]);

  const controls = (data?.controls || []).filter(
    (c) => (!statusFilter || c.status === statusFilter) && (!areaFilter || c.area === areaFilter)
  );
  const score = data?.score ?? 0;
  const ringColor = score >= 85 ? "#22c55e" : score >= 60 ? "#f59e0b" : "#ef4444";

  return (
    <div className="security-page">
      <div className="page-heading">
        <div>
          <p className="eyebrow">GOVERNANCE</p>
          <h1>Compliance Manager</h1>
          <p>
            Security controls checked live against your assets, alerts,
            incidents, logs and users. Mapped to {(data?.frameworks || []).join(" and ") || "CIS and ISO 27001"}.
          </p>
        </div>
        <button className="refresh-btn" onClick={() => setReloadKey((k) => k + 1)}>
          ↻ Re-evaluate
        </button>
      </div>

      {error && <div className="error-message">{error}</div>}
      {loading && !data && <p className="empty-state">Evaluating controls...</p>}

      {data && (
        <>
          <div className="gov-score-row">
            <div className="gov-score-card">
              <div
                className="gov-ring"
                style={{ background: `conic-gradient(${ringColor} ${score * 3.6}deg, #1e293b 0deg)` }}
              >
                <div className="gov-ring-inner">
                  <strong>{score}%</strong>
                  <span>score</span>
                </div>
              </div>
              <div>
                <h2 style={{ color: ringColor }}>{data.rating}</h2>
                <p>
                  {data.summary.passed} passed · {data.summary.failed} failed ·{" "}
                  {data.summary.warnings} warnings · {data.summary.notApplicable} not applicable
                </p>
                <small>Evaluated {new Date(data.generatedAt).toLocaleString()}</small>
              </div>
            </div>

            <div className="gov-areas">
              {data.areas.map((a) => (
                <button
                  key={a.area}
                  className={`gov-area ${areaFilter === a.area ? "active" : ""}`}
                  onClick={() => setAreaFilter(areaFilter === a.area ? "" : a.area)}
                >
                  <span>{a.area}</span>
                  <strong>{a.passed}/{a.total}</strong>
                  <div className="gov-bar">
                    <div style={{ width: `${a.total ? (a.passed / a.total) * 100 : 0}%` }} />
                  </div>
                </button>
              ))}
            </div>
          </div>

          <div className="table-panel">
            <div className="table-toolbar">
              <div>
                <h2>Controls</h2>
                <p>
                  {controls.length} of {data.controls.length} controls
                  {areaFilter ? ` in ${areaFilter}` : ""}. Click a row for evidence.
                </p>
              </div>
              <select value={statusFilter} onChange={(e) => setStatusFilter(e.target.value)}>
                <option value="">All results</option>
                <option value="FAIL">Failed</option>
                <option value="WARNING">Warnings</option>
                <option value="PASS">Passed</option>
                <option value="NOT_APPLICABLE">Not applicable</option>
              </select>
            </div>

            <div className="table-scroll">
              <table className="security-table">
                <thead>
                  <tr>
                    <th>Control</th>
                    <th>Area</th>
                    <th>CIS v8</th>
                    <th>ISO 27001</th>
                    <th>Result</th>
                    <th>Evidence</th>
                  </tr>
                </thead>
                <tbody>
                  {controls.map((c) => (
                    <Fragment key={c.id}>
                      <tr className="gov-row" onClick={() => setOpen(open === c.id ? null : c.id)}>
                        <td>
                          <strong>{c.id} · {c.title}</strong>
                          <small>{c.requirement}</small>
                        </td>
                        <td>{c.area}</td>
                        <td>{c.cis}</td>
                        <td>{c.iso}</td>
                        <td>
                          <span className={`status-pill ${STATUS_CLASS[c.status]}`}>
                            {STATUS_LABEL[c.status]}
                          </span>
                        </td>
                        <td>{c.evidence}</td>
                      </tr>
                      {open === c.id && (
                        <tr className="gov-detail">
                          <td colSpan={6}>
                            {c.affected?.length > 0 ? (
                              <>
                                <strong>Affected</strong>
                                <ul>
                                  {c.affected.map((a, i) => <li key={i}>{a}</li>)}
                                </ul>
                              </>
                            ) : (
                              <p>Nothing affected.</p>
                            )}
                            {c.recommendation && (
                              <p><strong>How to fix:</strong> {c.recommendation}</p>
                            )}
                          </td>
                        </tr>
                      )}
                    </Fragment>
                  ))}
                </tbody>
              </table>
            </div>
          </div>

          <div className="table-panel">
            <div className="table-toolbar">
              <div>
                <h2>Asset compliance</h2>
                <p>Configuration checks reported by each monitoring agent.</p>
              </div>
            </div>
            {data.assets.length === 0 ? (
              <p className="empty-state">No agent-reported assets yet.</p>
            ) : (
              <div className="table-scroll">
                <table className="security-table">
                  <thead>
                    <tr>
                      <th>Asset</th>
                      <th>Patch status</th>
                      <th>Failed checks</th>
                      <th>Result</th>
                    </tr>
                  </thead>
                  <tbody>
                    {data.assets.map((a) => (
                      <tr key={a.id}>
                        <td>
                          <strong>{a.name}</strong>
                          <small>{a.ipAddress || "—"}</small>
                        </td>
                        <td>{a.patchStatus || "—"}</td>
                        <td>
                          {a.failedChecks.length === 0
                            ? "None"
                            : a.failedChecks.map((c) => c.replaceAll("_", " ")).join(", ")}
                        </td>
                        <td>
                          <span className={`status-pill ${a.compliant ? "resolved" : "new"}`}>
                            {a.compliant ? "Compliant" : "Non-compliant"}
                          </span>
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </div>
        </>
      )}
    </div>
  );
}
