import { useState } from "react";
import { securityApi } from "../services/securityApi";
import "./SecurityPages.css";
import "./GovernancePages.css";

// Report Generator: pick a report and a period, the backend builds it from
// live data, then print / save as PDF or download CSV. Each generated report
// is recorded in the Audit Trail.

const REPORTS = [
  { type: "executive", name: "Executive Summary", text: "Overall security posture for management: alerts, incidents, assets and compliance score." },
  { type: "incidents", name: "Incident Report", text: "Incidents created and resolved, response times, owners and resolution notes." },
  { type: "alerts", name: "Threat & Alert Report", text: "Alerts by severity and status, top detection rules, honeypot activity." },
  { type: "assets", name: "Asset & Vulnerability Report", text: "Every asset with patch status, weaknesses and risk score." },
  { type: "compliance", name: "Compliance Report", text: "CIS Controls v8 / ISO 27001 control results with evidence." },
  { type: "audit", name: "Audit Activity Report", text: "Who did what: sign-ins, changes and failures (Admin / Analyst only)." },
];

const PERIODS = [
  { value: "1", label: "Last 24 hours" },
  { value: "7", label: "Last 7 days" },
  { value: "30", label: "Last 30 days" },
  { value: "90", label: "Last 90 days" },
  { value: "custom", label: "Custom range" },
];

const fmt = (v) => {
  if (!v) return "—";
  const d = new Date(v);
  return Number.isNaN(d.getTime()) ? String(v) : d.toLocaleString();
};
const day = (v) => (v ? new Date(v).toLocaleDateString() : "—");
const code = (id) => `INC-${String(id).padStart(3, "0")}`;

function Counts({ title, rows }) {
  if (!rows || rows.length === 0) return null;
  return (
    <div className="rpt-box">
      <h4>{title}</h4>
      <table className="rpt-table">
        <tbody>
          {rows.map((r) => (
            <tr key={r.name}>
              <td>{String(r.name).replaceAll("_", " ")}</td>
              <td className="num">{r.count}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}

function Kpis({ items }) {
  return (
    <div className="rpt-kpis">
      {items.map(([label, value]) => (
        <div key={label}>
          <span>{label}</span>
          <strong>{value ?? "—"}</strong>
        </div>
      ))}
    </div>
  );
}

function Table({ columns, rows, empty = "No records in this period." }) {
  if (!rows || rows.length === 0) return <p className="rpt-empty">{empty}</p>;
  return (
    <table className="rpt-table full">
      <thead>
        <tr>{columns.map(([label]) => <th key={label}>{label}</th>)}</tr>
      </thead>
      <tbody>
        {rows.map((r, i) => (
          <tr key={r.id ?? i}>
            {columns.map(([label, get]) => <td key={label}>{get(r)}</td>)}
          </tr>
        ))}
      </tbody>
    </table>
  );
}

function AlertsSection({ a, events }) {
  return (
    <section>
      <h3>Alerts &amp; threats</h3>
      <Kpis items={[
        ["Alerts raised", a.total],
        ["Mean time to acknowledge", a.meanTimeToAcknowledgeMinutes == null ? "—"
          : a.meanTimeToAcknowledgeMinutes >= 120 ? `${(a.meanTimeToAcknowledgeMinutes / 60).toFixed(1)} h`
          : `${a.meanTimeToAcknowledgeMinutes} min`],
        ["Security events", events?.total],
        ["Honeypot hits", events?.honeypotHits],
      ]} />
      <div className="rpt-grid">
        <Counts title="By severity" rows={a.bySeverity} />
        <Counts title="By status" rows={a.byStatus} />
        <Counts title="Events by category" rows={events?.byCategory} />
      </div>
      <h4>Top detection rules</h4>
      <Table
        rows={a.topRules}
        columns={[["Rule", (r) => r.title], ["Code", (r) => r.rule], ["Alerts", (r) => r.alerts], ["Occurrences", (r) => r.occurrences]]}
      />
      <h4>Critical and high alerts</h4>
      <Table
        rows={a.critical}
        columns={[["#", (r) => r.id], ["Alert", (r) => r.title], ["Severity", (r) => r.severity], ["Status", (r) => r.status], ["Asset", (r) => r.assetName || "—"], ["Raised", (r) => fmt(r.createdAt)]]}
      />
    </section>
  );
}

function IncidentsSection({ i }) {
  return (
    <section>
      <h3>Incidents</h3>
      <Kpis items={[
        ["Created", i.created],
        ["Resolved", i.resolved],
        ["Open now", i.open],
        ["Mean time to resolve", i.meanTimeToResolveHours != null ? `${i.meanTimeToResolveHours} h` : "—"],
      ]} />
      <div className="rpt-grid">
        <Counts title="Created by priority" rows={i.byPriority} />
      </div>
      <h4>Incident register (period + all open)</h4>
      <Table
        rows={i.list}
        columns={[
          ["ID", (r) => code(r.id)], ["Title", (r) => r.title], ["Priority", (r) => r.priority],
          ["Status", (r) => r.status], ["Owner", (r) => r.assignee || r.team || "Unassigned"],
          ["Created", (r) => day(r.createdAt)], ["Resolved", (r) => day(r.resolvedAt)],
        ]}
      />
    </section>
  );
}

function AssetsSection({ a }) {
  return (
    <section>
      <h3>Assets &amp; vulnerabilities</h3>
      <Kpis items={[
        ["Assets", a.total], ["Monitored by agent", a.agents],
        ["Assets with weaknesses", a.withWeaknesses], ["Total weaknesses", a.totalWeaknesses],
      ]} />
      <Table
        rows={a.list}
        columns={[
          ["Asset", (r) => r.name], ["IP", (r) => r.ipAddress || "—"], ["Provider", (r) => r.provider || "—"],
          ["OS", (r) => r.operatingSystem || "—"], ["Patch", (r) => r.patchStatus || "—"],
          ["Weaknesses", (r) => r.vulnerabilities], ["Risk", (r) => r.riskScore],
        ]}
        empty="No assets registered."
      />
    </section>
  );
}

function ComplianceSection({ c }) {
  return (
    <section>
      <h3>Compliance</h3>
      <Kpis items={[
        ["Score", `${c.score}%`], ["Rating", c.rating],
        ["Controls passed", `${c.summary.passed} / ${c.summary.total}`], ["Failed", c.summary.failed],
      ]} />
      {c.controls && (
        <Table
          rows={c.controls}
          columns={[
            ["Control", (r) => `${r.id} ${r.title}`], ["CIS", (r) => r.cis], ["ISO", (r) => r.iso],
            ["Result", (r) => r.status.replace("_", " ")], ["Evidence", (r) => r.evidence],
          ]}
        />
      )}
    </section>
  );
}

function AuditSection({ a }) {
  return (
    <section>
      <h3>Audit activity</h3>
      <Kpis items={[["Recorded actions", a.total], ["Failed actions", a.failed]]} />
      <div className="rpt-grid">
        <Counts title="By action" rows={a.byAction} />
        <Counts title="By user" rows={a.byUser} />
      </div>
      <h4>Latest 100 actions</h4>
      <Table
        rows={a.recent}
        columns={[
          ["Time", (r) => fmt(r.occurredAt)], ["User", (r) => r.user || "anonymous"],
          ["Action", (r) => r.action], ["Details", (r) => r.details], ["Result", (r) => r.outcome],
          ["IP", (r) => r.ipAddress || "—"],
        ]}
      />
    </section>
  );
}

// Flattens the main tables of a report to CSV
function toCsv(report) {
  const out = [];
  const add = (title, rows) => {
    if (!rows || rows.length === 0) return;
    const keys = Object.keys(rows[0]);
    out.push(title, keys.join(","));
    for (const r of rows) {
      out.push(keys.map((k) => `"${String(r[k] ?? "").replace(/"/g, '""')}"`).join(","));
    }
    out.push("");
  };
  out.push(`Report,${report.type}`, `From,${report.from}`, `To,${report.to}`, `Generated,${report.generatedAt}`, "");
  add("Incidents", report.incidents?.list);
  add("Critical and high alerts", report.alerts?.critical);
  add("Top detection rules", report.alerts?.topRules);
  add("Assets", report.assets?.list);
  add("Compliance controls", report.compliance?.controls?.map(({ affected, ...c }) => ({ ...c, affected: (affected || []).join("; ") })));
  add("Audit activity", report.audit?.recent);
  return out.join("\n");
}

export default function ReportGeneratorPage({ role }) {
  const [type, setType] = useState("executive");
  const [period, setPeriod] = useState("7");
  const [from, setFrom] = useState("");
  const [to, setTo] = useState("");
  const [report, setReport] = useState(null);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState("");

  const available = REPORTS.filter((r) => r.type !== "audit" || role !== "Viewer");
  const meta = REPORTS.find((r) => r.type === (report?.type || type));

  async function generate() {
    let start;
    let end;
    if (period === "custom") {
      if (!from || !to) {
        setError("Pick both a start and an end date.");
        return;
      }
      const [y1, m1, d1] = from.split("-").map(Number);
      const [y2, m2, d2] = to.split("-").map(Number);
      start = new Date(y1, m1 - 1, d1);
      end = new Date(y2, m2 - 1, d2 + 1);
    } else {
      end = new Date();
      start = new Date(end.getTime() - Number(period) * 24 * 3600 * 1000);
    }
    try {
      setLoading(true);
      setError("");
      setReport(await securityApi.generateReport(type, start.toISOString(), end.toISOString()));
    } catch (err) {
      setError(err.message);
    } finally {
      setLoading(false);
    }
  }

  function downloadCsv() {
    const url = URL.createObjectURL(new Blob([toCsv(report)], { type: "text/csv;charset=utf-8;" }));
    const a = document.createElement("a");
    a.href = url;
    a.download = `${report.type}-report-${new Date().toISOString().slice(0, 10)}.csv`;
    a.click();
    URL.revokeObjectURL(url);
  }

  return (
    <div className="security-page">
      <div className="page-heading no-print">
        <div>
          <p className="eyebrow">GOVERNANCE</p>
          <h1>Report Generator</h1>
          <p>Build a report from live data, then print, save as PDF or download CSV.</p>
        </div>
      </div>

      <div className="table-panel no-print">
        <div className="rpt-types">
          {available.map((r) => (
            <button
              key={r.type}
              className={`rpt-type ${type === r.type ? "active" : ""}`}
              onClick={() => setType(r.type)}
            >
              <strong>{r.name}</strong>
              <span>{r.text}</span>
            </button>
          ))}
        </div>

        <div className="rpt-controls">
          <select value={period} onChange={(e) => setPeriod(e.target.value)}>
            {PERIODS.map((p) => <option key={p.value} value={p.value}>{p.label}</option>)}
          </select>
          {period === "custom" && (
            <>
              <input type="date" value={from} onChange={(e) => setFrom(e.target.value)} />
              <span>to</span>
              <input type="date" value={to} onChange={(e) => setTo(e.target.value)} />
            </>
          )}
          <button className="refresh-btn" onClick={generate} disabled={loading}>
            {loading ? "Generating..." : "Generate report"}
          </button>
          {report && (
            <>
              <button className="refresh-btn" onClick={() => window.print()}>🖨 Print / Save PDF</button>
              <button className="refresh-btn" onClick={downloadCsv}>↓ CSV</button>
            </>
          )}
        </div>
        {error && <div className="error-message">{error}</div>}
      </div>

      {report && (
        <article className="rpt-document">
          <header>
            <div>
              <p className="eyebrow">CLOUDMONITOR · CLOUD SECURITY MONITORING SYSTEM</p>
              <h2>{meta?.name}</h2>
              <p>
                Period: {fmt(report.from)} to {fmt(report.to)}
              </p>
            </div>
            <div className="rpt-meta">
              <span>Generated {fmt(report.generatedAt)}</span>
              <span>By {report.generatedBy}</span>
            </div>
          </header>

          {report.type === "executive" && (
            <section>
              <h3>Summary</h3>
              <Kpis items={[
                ["Security events", report.events.total],
                ["Alerts raised", report.alerts.total],
                ["Incidents created", report.incidents.created],
                ["Incidents open", report.incidents.open],
                ["Assets monitored", report.assets.agents],
                ["Compliance score", `${report.compliance.score}%`],
              ]} />
              <p className="rpt-narrative">
                In this period the platform collected {report.events.total} security events and raised{" "}
                {report.alerts.total} alerts
                {report.alerts.bySeverity?.length
                  ? ` (${report.alerts.bySeverity.map((s) => `${s.count} ${s.name.toLowerCase()}`).join(", ")})`
                  : ""}
                . {report.incidents.created} incidents were opened and {report.incidents.resolved} resolved
                {report.incidents.meanTimeToResolveHours != null
                  ? `, with an average resolution time of ${report.incidents.meanTimeToResolveHours} hours`
                  : ""}
                ; {report.incidents.open} remain open. {report.assets.withWeaknesses} of {report.assets.total} assets
                have configuration weaknesses, and the compliance score is {report.compliance.score}%
                ({report.compliance.rating.toLowerCase()}).
              </p>
            </section>
          )}

          {report.alerts && <AlertsSection a={report.alerts} events={report.events} />}
          {report.incidents && <IncidentsSection i={report.incidents} />}
          {report.assets && <AssetsSection a={report.assets} />}
          {report.compliance && <ComplianceSection c={report.compliance} />}
          {report.audit && <AuditSection a={report.audit} />}

          <footer>Generated automatically from live monitoring data. Confidential.</footer>
        </article>
      )}
    </div>
  );
}
