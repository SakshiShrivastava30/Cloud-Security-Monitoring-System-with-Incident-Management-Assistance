import { useEffect, useMemo, useState } from "react";
import { securityApi } from "../services/securityApi";
import { KnowledgeEntryView } from "../components/KnowledgeGuide";
import "./SecurityPages.css";
import "./GovernancePages.css";
import "./RiskKnowledge.css";

// Knowledge Base: what each threat is, how risky it is, and step-by-step
// investigation and response. One built-in entry per alert rule; Analysts and
// Admins can edit them and add their own. Risk weights feed the Risk Scoring
// Engine. (Backend design by Bhuvan.)

const EMPTY = {
  ruleCode: "",
  threatName: "",
  category: "",
  severity: "MEDIUM",
  riskWeight: 50,
  mitreTechnique: "",
  description: "",
  investigationSteps: "",
  mitigationSteps: "",
};

function EntryEditor({ entry, onClose, onSaved }) {
  const isNew = !entry.id;
  const [form, setForm] = useState({ ...EMPTY, ...entry });
  const [error, setError] = useState("");
  const [saving, setSaving] = useState(false);

  const set = (key) => (e) => setForm((f) => ({ ...f, [key]: e.target.value }));

  async function save(e) {
    e.preventDefault();
    setSaving(true);
    try {
      const body = {
        ruleCode: form.ruleCode,
        threatName: form.threatName,
        category: form.category,
        severity: form.severity,
        riskWeight: Number(form.riskWeight),
        mitreTechnique: form.mitreTechnique,
        description: form.description,
        investigationSteps: form.investigationSteps,
        mitigationSteps: form.mitigationSteps,
      };
      if (isNew) await securityApi.createKnowledgeEntry(body);
      else await securityApi.updateKnowledgeEntry(entry.id, body);
      onSaved();
    } catch (err) {
      setError(err.message);
    } finally {
      setSaving(false);
    }
  }

  return (
    <div className="gov-overlay" onClick={onClose}>
      <form className="gov-modal kb-modal kb-editor" onClick={(e) => e.stopPropagation()} onSubmit={save}>
        <div className="kb-modal-head">
          <div>
            <p className="eyebrow">KNOWLEDGE BASE</p>
            <h2>{isNew ? "Add entry" : `Edit: ${entry.threatName}`}</h2>
          </div>
          <button type="button" className="kb-close" onClick={onClose} aria-label="Close">
            ✕
          </button>
        </div>

        <div className="kb-form-grid">
          <label>
            Rule code
            <input
              value={form.ruleCode}
              onChange={set("ruleCode")}
              disabled={entry.builtIn}
              placeholder="e.g. RANSOMWARE_NOTE"
              required
            />
            {entry.builtIn && <small>Linked to an alert rule, so it can't change.</small>}
          </label>
          <label>
            Threat name
            <input value={form.threatName} onChange={set("threatName")} required />
          </label>
          <label>
            Category
            <input value={form.category || ""} onChange={set("category")} placeholder="e.g. Malware" />
          </label>
          <label>
            MITRE ATT&amp;CK technique
            <input value={form.mitreTechnique || ""} onChange={set("mitreTechnique")} placeholder="e.g. T1110 Brute Force" />
          </label>
          <label>
            Severity
            <select value={form.severity} onChange={set("severity")}>
              <option value="LOW">Low</option>
              <option value="MEDIUM">Medium</option>
              <option value="HIGH">High</option>
              <option value="CRITICAL">Critical</option>
            </select>
          </label>
          <label>
            Risk weight: {form.riskWeight}
            <input type="range" min="0" max="100" step="5" value={form.riskWeight} onChange={set("riskWeight")} />
            <small>How much one such alert adds to an asset&apos;s risk score.</small>
          </label>
        </div>

        <label className="kb-wide">
          Description
          <textarea rows={2} value={form.description || ""} onChange={set("description")} />
        </label>
        <label className="kb-wide">
          How to investigate (one step per line)
          <textarea rows={4} value={form.investigationSteps || ""} onChange={set("investigationSteps")} />
        </label>
        <label className="kb-wide">
          How to fix it (one step per line)
          <textarea rows={4} value={form.mitigationSteps || ""} onChange={set("mitigationSteps")} />
        </label>

        {error && <div className="error-message">{error}</div>}
        <div style={{ display: "flex", gap: 10, justifyContent: "flex-end" }}>
          <button type="button" className="kb-secondary" onClick={onClose}>
            Cancel
          </button>
          <button type="submit" className="refresh-btn" disabled={saving}>
            {saving ? "Saving..." : "Save"}
          </button>
        </div>
      </form>
    </div>
  );
}

export default function KnowledgeBasePage({ role, onOpenModule }) {
  const canEdit = role === "Admin" || role === "Analyst";
  const canDelete = role === "Admin";

  const [entries, setEntries] = useState([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [reloadKey, setReloadKey] = useState(0);
  const [search, setSearch] = useState("");
  const [category, setCategory] = useState("");
  const [onlyActive, setOnlyActive] = useState(false);
  const [expanded, setExpanded] = useState(null);
  const [editing, setEditing] = useState(null);
  const [confirmDelete, setConfirmDelete] = useState(null);

  useEffect(() => {
    let cancelled = false;
    const timer = setTimeout(async () => {
      try {
        const data = await securityApi.getKnowledgeBase();
        if (!cancelled) {
          setEntries(Array.isArray(data) ? data : []);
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
      clearTimeout(timer);
    };
  }, [reloadKey]);

  const categories = useMemo(
    () => [...new Set(entries.map((e) => e.category).filter(Boolean))].sort(),
    [entries]
  );

  const filtered = entries.filter((e) => {
    if (category && e.category !== category) return false;
    if (onlyActive && !e.openAlerts) return false;
    const q = search.trim().toLowerCase();
    if (!q) return true;
    return [e.threatName, e.ruleCode, e.category, e.description, e.mitreTechnique]
      .filter(Boolean)
      .some((v) => v.toLowerCase().includes(q));
  });

  const activeThreats = entries.filter((e) => e.openAlerts > 0).length;
  const openAlerts = entries.reduce((n, e) => n + (e.openAlerts || 0), 0);

  async function remove(entry) {
    try {
      await securityApi.deleteKnowledgeEntry(entry.id);
      setConfirmDelete(null);
      setReloadKey((k) => k + 1);
    } catch (err) {
      setError(err.message);
    }
  }

  return (
    <div className="security-page">
      <div className="page-heading">
        <div>
          <p className="eyebrow">THREAT KNOWLEDGE</p>
          <h1>Knowledge Base</h1>
          <p>
            What each threat means and how to respond, step by step. Every alert rule has an
            entry, and its risk weight feeds the Risk Scoring Engine.
          </p>
        </div>
        <div style={{ display: "flex", gap: 10 }}>
          {onOpenModule && (
            <button className="refresh-btn" onClick={() => onOpenModule("Risk Scoring Engine")}>
              ◎ Risk scores
            </button>
          )}
          {canEdit && (
            <button className="refresh-btn" onClick={() => setEditing({ ...EMPTY })}>
              + Add entry
            </button>
          )}
        </div>
      </div>

      <div className="security-stats">
        <div className="security-stat">
          <span>Entries</span>
          <strong>{entries.length}</strong>
        </div>
        <div className="security-stat high">
          <span>Threats seen right now</span>
          <strong>{activeThreats}</strong>
        </div>
        <div className="security-stat critical">
          <span>Open alerts covered</span>
          <strong>{openAlerts}</strong>
        </div>
        <div className="security-stat">
          <span>Categories</span>
          <strong>{categories.length}</strong>
        </div>
      </div>

      <div className="table-panel">
        <div className="table-toolbar incident-toolbar">
          <div className="incident-filters kb-filters">
            <input
              type="search"
              placeholder="Search threats, rule codes, MITRE techniques..."
              value={search}
              onChange={(e) => setSearch(e.target.value)}
            />
            <select value={category} onChange={(e) => setCategory(e.target.value)}>
              <option value="">All categories</option>
              {categories.map((c) => (
                <option key={c} value={c}>
                  {c}
                </option>
              ))}
            </select>
            <label className="kb-toggle">
              <input type="checkbox" checked={onlyActive} onChange={(e) => setOnlyActive(e.target.checked)} />
              Only threats with open alerts
            </label>
          </div>
        </div>

        {error && <div className="error-message">{error}</div>}

        {loading ? (
          <p className="empty-state">Loading Knowledge Base...</p>
        ) : filtered.length === 0 ? (
          <p className="empty-state">No entries match.</p>
        ) : (
          <div className="kb-list">
            {filtered.map((e) => {
              const open = expanded === e.id;
              return (
                <article key={e.id} className={`kb-card ${open ? "open" : ""}`}>
                  <button type="button" className="kb-card-head" onClick={() => setExpanded(open ? null : e.id)}>
                    <span className={`kb-weight ${String(e.severity).toLowerCase()}`} title="Risk weight">
                      {e.riskWeight}
                    </span>
                    <span className="kb-card-title">
                      <strong>{e.threatName}</strong>
                      <small>
                        {e.category || "Uncategorised"}
                        {e.mitreTechnique ? ` · ${e.mitreTechnique}` : ""}
                        {e.builtIn ? "" : " · custom"}
                      </small>
                    </span>
                    {e.openAlerts > 0 && <span className="kb-tag warn">{e.openAlerts} open</span>}
                    <span className={`severity ${String(e.severity).toLowerCase()}`}>{e.severity}</span>
                    <span className="kb-chevron">{open ? "▴" : "▾"}</span>
                  </button>
                  {open && (
                    <div className="kb-card-body">
                      <KnowledgeEntryView entry={e} />
                      <div className="kb-card-actions">
                        {e.updatedBy && (
                          <span className="kb-muted">
                            Last edited by {e.updatedBy}
                            {e.updatedAt ? ` on ${new Date(e.updatedAt).toLocaleDateString()}` : ""}
                          </span>
                        )}
                        {e.openAlerts > 0 && onOpenModule && (
                          <button type="button" className="link-btn" onClick={() => onOpenModule("Alert Engine")}>
                            See open alerts →
                          </button>
                        )}
                        {canEdit && (
                          <button type="button" className="link-btn" onClick={() => setEditing(e)}>
                            Edit
                          </button>
                        )}
                        {canDelete && !e.builtIn && (
                          <button
                            type="button"
                            className="link-btn danger"
                            onClick={() => (confirmDelete === e.id ? remove(e) : setConfirmDelete(e.id))}
                          >
                            {confirmDelete === e.id ? "Click again to delete" : "Delete"}
                          </button>
                        )}
                      </div>
                    </div>
                  )}
                </article>
              );
            })}
          </div>
        )}
      </div>

      {editing && (
        <EntryEditor
          entry={editing}
          onClose={() => setEditing(null)}
          onSaved={() => {
            setEditing(null);
            setReloadKey((k) => k + 1);
          }}
        />
      )}
    </div>
  );
}
