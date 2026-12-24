import { useCallback, useEffect, useMemo, useState } from "react";
import { securityApi } from "../services/securityApi";
import "./SecurityPages.css";
import KnowledgeGuide from "../components/KnowledgeGuide";

// Incident Management: our workflow (assign dropdown, playbooks) plus Sakshi's
// additions: search + priority filter, team assignment with automatic team
// recommendation, resolution details and an activity history per incident.

const FINAL_STATUSES = ["RESOLVED", "CLOSED"];

const STATUS_LABEL = {
  OPEN: "Open",
  IN_PROGRESS: "In Progress",
  RESOLVED: "Resolved",
  CLOSED: "Closed",
};

const SPECIALIZATION_LABEL = {
  HONEYPOT: "Honeypot",
  IDENTITY_ACCESS: "Identity & Access",
  NETWORK_SECURITY: "Network",
  ENDPOINT_SECURITY: "Endpoint",
  INFRASTRUCTURE: "Infrastructure",
  GENERAL: "General",
};

const formatDate = (value) => {
  if (!value) return "—";
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? "—" : date.toLocaleString();
};

const incidentCode = (id) => `INC-${String(id).padStart(3, "0")}`;

export default function IncidentsPage({ onOpenModule, role = "Viewer" }) {
  const canEdit = role === "Admin" || role === "Analyst";
  const [incidents, setIncidents] = useState([]);
  const [guideFor, setGuideFor] = useState(null);
  const [assignees, setAssignees] = useState([]);
  const [teams, setTeams] = useState([]);

  const [statusFilter, setStatusFilter] = useState("");
  const [priorityFilter, setPriorityFilter] = useState("");
  const [search, setSearch] = useState("");

  const [assignments, setAssignments] = useState({});
  const [teamAssignments, setTeamAssignments] = useState({});
  const [notes, setNotes] = useState({});

  const [activities, setActivities] = useState({});
  const [expandedActivity, setExpandedActivity] = useState(null);
  const [activityLoading, setActivityLoading] = useState(null);

  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState("");
  const [success, setSuccess] = useState("");

  const [showForm, setShowForm] = useState(false);
  const [formData, setFormData] = useState({
    title: "",
    description: "",
    priority: "MEDIUM",
  });

  // Admins/Analysts who can be assigned, and the security teams
  useEffect(() => {
    let cancelled = false;
    Promise.all([
      securityApi.getAssignees().catch(() => []),
      securityApi.getTeams().catch(() => []),
    ]).then(([people, teamList]) => {
      if (cancelled) return;
      setAssignees(Array.isArray(people) ? people : []);
      setTeams(Array.isArray(teamList) ? teamList : []);
    });
    return () => {
      cancelled = true;
    };
  }, []);

  const peopleById = useMemo(
    () => new Map(assignees.map((p) => [String(p.id), p])),
    [assignees]
  );
  const teamsById = useMemo(
    () => new Map(teams.map((t) => [String(t.id), t])),
    [teams]
  );

  const personName = (id, empty = "Unassigned") => {
    if (id == null) return empty;
    const p = peopleById.get(String(id));
    return p ? `${p.name} (${String(p.role).toLowerCase()})` : `User #${id}`;
  };

  const teamName = (id) => {
    if (id == null) return "Unassigned";
    const t = teamsById.get(String(id));
    return t ? t.name : `Team #${id}`;
  };

  const loadIncidents = useCallback(async () => {
    try {
      setLoading(true);
      setError("");
      const data = await securityApi.getIncidents(statusFilter);
      setIncidents(data.content || []);
    } catch (err) {
      setError(err.message);
    } finally {
      setLoading(false);
    }
  }, [statusFilter]);

  useEffect(() => {
    const timer = setTimeout(loadIncidents, 0);
    return () => clearTimeout(timer);
  }, [loadIncidents]);

  async function refreshActivities(id) {
    if (expandedActivity !== id) return;
    try {
      const list = await securityApi.getIncidentActivities(id);
      setActivities((prev) => ({ ...prev, [id]: Array.isArray(list) ? list : [] }));
    } catch {
      /* timeline is optional */
    }
  }

  // Runs an action, shows a message, reloads the list (and open timeline)
  async function run(id, action, message) {
    try {
      setSaving(true);
      setError("");
      setSuccess("");
      await action();
      setSuccess(message);
      await loadIncidents();
      if (id) await refreshActivities(id);
    } catch (err) {
      setError(err.message);
    } finally {
      setSaving(false);
    }
  }

  async function handleCreateIncident(e) {
    e.preventDefault();
    await run(null, () => securityApi.createIncident(formData), "Incident created.");
    setFormData({ title: "", description: "", priority: "MEDIUM" });
    setShowForm(false);
  }

  function assignAnalyst(id) {
    const userId = assignments[id];
    if (!userId) {
      setError("Choose an analyst to assign.");
      return;
    }
    run(id, () => securityApi.assignIncident(id, userId), `${incidentCode(id)} assigned.`);
  }

  function assignTeam(id) {
    const teamId = teamAssignments[id];
    if (!teamId) {
      setError("Choose a team to assign.");
      return;
    }
    run(id, () => securityApi.assignIncidentTeam(id, Number(teamId)), `${incidentCode(id)} team updated.`);
  }

  function changeStatus(id, status) {
    run(id, () => securityApi.updateIncidentStatus(id, status),
      `${incidentCode(id)} is now ${STATUS_LABEL[status] || status}.`);
  }

  function resolve(id) {
    run(id, () => securityApi.resolveIncident(id, notes[id] || "Incident investigated and resolved."),
      `${incidentCode(id)} resolved.`);
  }

  async function toggleActivities(id) {
    if (expandedActivity === id) {
      setExpandedActivity(null);
      return;
    }
    setExpandedActivity(id);
    setActivityLoading(id);
    try {
      const list = await securityApi.getIncidentActivities(id);
      setActivities((prev) => ({ ...prev, [id]: Array.isArray(list) ? list : [] }));
    } catch (err) {
      setError(err.message);
    } finally {
      setActivityLoading(null);
    }
  }

  const text = search.trim().toLowerCase();
  const filteredIncidents = incidents.filter((i) => {
    if (priorityFilter && i.priority !== priorityFilter) return false;
    if (!text) return true;
    return [
      incidentCode(i.id), i.title, i.description, i.status, i.priority,
      i.alertId && `alert ${i.alertId}`, teamName(i.assignedTeamId),
      i.assignedToUserId && personName(i.assignedToUserId),
    ].some((v) => String(v || "").toLowerCase().includes(text));
  });

  const count = (fn) => incidents.filter(fn).length;

  return (
    <div className="security-page">
      <div className="page-heading">
        <div>
          <p className="eyebrow">SECURITY RESPONSE</p>
          <h1>Incident Management</h1>
          <p>
            HIGH and CRITICAL alerts open incidents automatically with a
            recommended team. Assign, investigate and resolve them here.
          </p>
        </div>

        <div style={{ display: "flex", gap: "10px", flexWrap: "wrap" }}>
          <button className="refresh-btn" onClick={loadIncidents}>
            ↻ Refresh
          </button>
          {canEdit && (
            <button
              className="refresh-btn"
              onClick={() => {
                setError("");
                setShowForm(!showForm);
              }}
            >
              {showForm ? "✕ Cancel" : "+ Add Incident"}
            </button>
          )}
        </div>
      </div>

      {error && <div className="error-message">{error}</div>}
      {success && <div className="success-message">{success}</div>}

      {showForm && (
        <div className="table-panel" style={{ marginBottom: "24px" }}>
          <div className="table-toolbar">
            <div>
              <h2>Create New Incident</h2>
              <p>Enter the incident details below.</p>
            </div>
          </div>
          <form onSubmit={handleCreateIncident} className="incident-controls">
            <input
              type="text"
              placeholder="Enter incident title"
              value={formData.title}
              required
              onChange={(e) => setFormData({ ...formData, title: e.target.value })}
            />
            <textarea
              placeholder="Describe the security incident..."
              value={formData.description}
              rows="4"
              onChange={(e) => setFormData({ ...formData, description: e.target.value })}
            />
            <select
              value={formData.priority}
              onChange={(e) => setFormData({ ...formData, priority: e.target.value })}
            >
              <option value="LOW">Low Priority</option>
              <option value="MEDIUM">Medium Priority</option>
              <option value="HIGH">High Priority</option>
              <option value="CRITICAL">Critical Priority</option>
            </select>
            <div style={{ display: "flex", gap: "10px" }}>
              <button type="submit" className="refresh-btn" disabled={saving}>
                {saving ? "Creating..." : "Create Incident"}
              </button>
              <button type="button" className="refresh-btn" onClick={() => setShowForm(false)}>
                Cancel
              </button>
            </div>
          </form>
        </div>
      )}

      <div className="security-stats">
        <div className="security-stat">
          <span>Total Incidents</span>
          <strong>{incidents.length}</strong>
        </div>
        <div className="security-stat critical">
          <span>Open</span>
          <strong>{count((i) => i.status === "OPEN")}</strong>
        </div>
        <div className="security-stat high">
          <span>In Progress</span>
          <strong>{count((i) => i.status === "IN_PROGRESS")}</strong>
        </div>
        <div className="security-stat">
          <span>Resolved / Closed</span>
          <strong>{count((i) => FINAL_STATUSES.includes(i.status))}</strong>
        </div>
      </div>

      <div className="table-panel">
        <div className="table-toolbar incident-toolbar">
          <div>
            <h2>Incident Register</h2>
            <p>Investigation and response workflow.</p>
          </div>
          <div className="incident-filters">
            <input
              type="search"
              placeholder="Search incidents..."
              value={search}
              onChange={(e) => setSearch(e.target.value)}
            />
            <select value={statusFilter} onChange={(e) => setStatusFilter(e.target.value)}>
              <option value="">All Statuses</option>
              <option value="OPEN">Open</option>
              <option value="IN_PROGRESS">In Progress</option>
              <option value="RESOLVED">Resolved</option>
              <option value="CLOSED">Closed</option>
            </select>
            <select value={priorityFilter} onChange={(e) => setPriorityFilter(e.target.value)}>
              <option value="">All Priorities</option>
              <option value="CRITICAL">Critical</option>
              <option value="HIGH">High</option>
              <option value="MEDIUM">Medium</option>
              <option value="LOW">Low</option>
            </select>
          </div>
        </div>

        {loading && incidents.length === 0 ? (
          <p className="empty-state">Loading incidents...</p>
        ) : filteredIncidents.length === 0 ? (
          <p className="empty-state">No incidents found.</p>
        ) : (
          <div className="incident-grid">
            {filteredIncidents.map((incident) => {
              const isFinal = FINAL_STATUSES.includes(incident.status);
              const open = expandedActivity === incident.id;
              return (
                <article className="incident-card" key={incident.id}>
                  <div className="incident-card-top">
                    <span className="incident-id">{incidentCode(incident.id)}</span>
                    <span className={`severity ${String(incident.priority).toLowerCase()}`}>
                      {incident.priority}
                    </span>
                  </div>

                  <h3>{incident.title}</h3>
                  <p className="incident-description">
                    {incident.description || "No description provided."}
                  </p>

                  <div className="incident-meta">
                    <span>{incident.alertId ? `Source: Alert #${incident.alertId}` : "Source: Manual"}</span>
                    <span className={`status-pill ${String(incident.status).toLowerCase()}`}>
                      {STATUS_LABEL[incident.status] || incident.status}
                    </span>
                  </div>

                  <div className="incident-meta">
                    <span>Analyst: <strong>{personName(incident.assignedToUserId)}</strong></span>
                  </div>
                  <div className="incident-meta">
                    <span>Team: <strong>{teamName(incident.assignedTeamId)}</strong></span>
                    <span>{formatDate(incident.createdAt)}</span>
                  </div>

                  {incident.teamRecommendationReason && (
                    <div className="recommendation-box">
                      <strong>Team recommendation</strong>
                      <p>{incident.teamRecommendationReason}</p>
                    </div>
                  )}

                  {incident.alertId && (
                    <div className="action-group" style={{ marginTop: 10 }}>
                      <button className="kb-guide-btn" onClick={() => setGuideFor(incident)}>
                        Response guide
                      </button>
                    </div>
                  )}

                  {canEdit && !isFinal && (
                    <div className="incident-controls">
                      <label>Assign analyst</label>
                      <div className="inline-control">
                        <select
                          value={assignments[incident.id] ?? (incident.assignedToUserId ? String(incident.assignedToUserId) : "")}
                          onChange={(e) => setAssignments({ ...assignments, [incident.id]: e.target.value })}
                        >
                          <option value="">Choose analyst…</option>
                          {assignees.map((p) => (
                            <option key={p.id} value={String(p.id)}>
                              {p.name} ({String(p.role).toLowerCase()})
                            </option>
                          ))}
                        </select>
                        <button disabled={saving} onClick={() => assignAnalyst(incident.id)}>
                          Assign
                        </button>
                      </div>

                      <label>Assign team</label>
                      <div className="inline-control">
                        <select
                          value={teamAssignments[incident.id] ?? (incident.assignedTeamId ? String(incident.assignedTeamId) : "")}
                          onChange={(e) => setTeamAssignments({ ...teamAssignments, [incident.id]: e.target.value })}
                        >
                          <option value="">{teams.length ? "Choose team…" : "No teams yet (User Management)"}</option>
                          {teams.map((t) => (
                            <option key={t.id} value={String(t.id)}>
                              {t.name} · {SPECIALIZATION_LABEL[t.specialization] || t.specialization}
                            </option>
                          ))}
                        </select>
                        <button disabled={saving || teams.length === 0} onClick={() => assignTeam(incident.id)}>
                          Assign
                        </button>
                      </div>

                      <label>Status</label>
                      <select
                        value={incident.status}
                        disabled={saving}
                        onChange={(e) => changeStatus(incident.id, e.target.value)}
                      >
                        <option value="OPEN">Open</option>
                        <option value="IN_PROGRESS">In Progress</option>
                      </select>

                      <label>Resolution notes</label>
                      <textarea
                        placeholder="Explain the investigation and resolution..."
                        rows={3}
                        value={notes[incident.id] || ""}
                        onChange={(e) => setNotes({ ...notes, [incident.id]: e.target.value })}
                      />
                      <button className="resolve-btn" disabled={saving} onClick={() => resolve(incident.id)}>
                        {saving ? "Please wait..." : "Resolve Incident"}
                      </button>
                    </div>
                  )}

                  {isFinal && (
                    <div className="resolved-note">
                      <h4>{incident.status === "CLOSED" ? "Incident closed" : "Incident resolved"}</h4>
                      <p><strong>Resolved at:</strong> {formatDate(incident.resolvedAt)}</p>
                      <p><strong>Resolved by:</strong> {personName(incident.resolvedByUserId, "System")}</p>
                      <p><strong>Notes:</strong> {incident.resolutionNotes || "No resolution notes recorded."}</p>
                      {canEdit && incident.status === "RESOLVED" && (
                        <div className="action-group" style={{ marginTop: 8 }}>
                          <button disabled={saving} onClick={() => changeStatus(incident.id, "CLOSED")}>
                            Close
                          </button>
                          <button className="secondary-action" disabled={saving}
                            onClick={() => changeStatus(incident.id, "OPEN")}>
                            Reopen
                          </button>
                        </div>
                      )}
                    </div>
                  )}

                  <div className="activity-section">
                    <button type="button" className="activity-toggle" onClick={() => toggleActivities(incident.id)}>
                      {open ? "− Hide activity history" : "+ View activity history"}
                    </button>
                    {open && (
                      <div className="activity-list">
                        {activityLoading === incident.id ? (
                          <p>Loading activity...</p>
                        ) : (activities[incident.id] || []).length === 0 ? (
                          <p>No activity recorded yet.</p>
                        ) : (
                          activities[incident.id].map((a) => (
                            <div className="activity-item" key={a.id}>
                              <strong>{String(a.action || "Activity").replaceAll("_", " ")}</strong>
                              <p>{a.details}</p>
                              <small>
                                {a.actorName || "System"} · {formatDate(a.occurredAt)}
                              </small>
                            </div>
                          ))
                        )}
                      </div>
                    )}
                  </div>
                </article>
              );
            })}
          </div>
        )}
      </div>

      {guideFor && (
        <KnowledgeGuide
          alertId={guideFor.alertId}
          title={guideFor.title}
          onClose={() => setGuideFor(null)}
          onOpenKnowledgeBase={onOpenModule ? () => onOpenModule("Knowledge Base") : undefined}
        />
      )}
    </div>
  );
}
