import { useEffect, useState } from "react";
import { securityApi } from "../services/securityApi";
import "../pages/GovernancePages.css";
import "../pages/RiskKnowledge.css";

// Steps are stored one per line.
export function StepList({ text, ordered = true }) {
  const steps = String(text || "")
    .split("\n")
    .map((s) => s.trim())
    .filter(Boolean);
  if (steps.length === 0) return <p className="kb-muted">No steps written yet.</p>;
  const Tag = ordered ? "ol" : "ul";
  return (
    <Tag className="kb-steps">
      {steps.map((s, i) => (
        <li key={i}>{s}</li>
      ))}
    </Tag>
  );
}

export function KnowledgeEntryView({ entry }) {
  return (
    <div className="kb-entry">
      <div className="kb-entry-tags">
        <span className={`severity ${String(entry.severity).toLowerCase()}`}>{entry.severity}</span>
        {entry.category && <span className="kb-tag">{entry.category}</span>}
        {entry.mitreTechnique && <span className="kb-tag mitre">MITRE {entry.mitreTechnique}</span>}
        <span className="kb-tag">Risk weight {entry.riskWeight}/100</span>
        {entry.openAlerts > 0 && (
          <span className="kb-tag warn">{entry.openAlerts} open alert{entry.openAlerts === 1 ? "" : "s"}</span>
        )}
      </div>
      {entry.description && <p className="kb-description">{entry.description}</p>}
      <div className="kb-columns">
        <section>
          <h4>⌕ How to investigate</h4>
          <StepList text={entry.investigationSteps} />
        </section>
        <section>
          <h4>✓ How to fix it</h4>
          <StepList text={entry.mitigationSteps} />
        </section>
      </div>
      <p className="kb-muted kb-code">Rule {entry.ruleCode}</p>
    </div>
  );
}

/**
 * Pop-up with the Knowledge Base guidance for one alert (or rule code).
 * Used on the Alerts, Incidents and Risk Scoring pages.
 */
export default function KnowledgeGuide({ alertId, ruleCode, title, onClose, onOpenKnowledgeBase }) {
  const [entry, setEntry] = useState(null);
  const [error, setError] = useState("");

  useEffect(() => {
    let cancelled = false;
    const timer = setTimeout(async () => {
      try {
        const e = alertId
          ? await securityApi.getKnowledgeForAlert(alertId)
          : await securityApi.getKnowledgeForRule(ruleCode);
        if (!cancelled) setEntry(e);
      } catch (err) {
        if (!cancelled) setError(err.message);
      }
    }, 0);
    return () => {
      cancelled = true;
      clearTimeout(timer);
    };
  }, [alertId, ruleCode]);

  return (
    <div className="gov-overlay" onClick={onClose}>
      <div className="gov-modal kb-modal" onClick={(e) => e.stopPropagation()}>
        <div className="kb-modal-head">
          <div>
            <p className="eyebrow">KNOWLEDGE BASE</p>
            <h2>{entry ? entry.threatName : title || "Response guide"}</h2>
          </div>
          <button type="button" className="kb-close" onClick={onClose} aria-label="Close">
            ✕
          </button>
        </div>
        {error && <div className="error-message">{error}</div>}
        {!entry && !error && <p className="kb-muted">Loading guidance...</p>}
        {entry && <KnowledgeEntryView entry={entry} />}
        {onOpenKnowledgeBase && (
          <button type="button" className="link-btn" onClick={onOpenKnowledgeBase}>
            Open the Knowledge Base →
          </button>
        )}
      </div>
    </div>
  );
}
