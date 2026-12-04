
import { useCallback, useEffect, useMemo, useState } from "react";
import { securityApi } from "../services/securityApi";
import "./SecurityPages.css";

const FINAL_STATUSES = ["RESOLVED", "CLOSED"];

const formatDate = (value) => {
  if (!value) return "—";

  const date = new Date(value);

  return Number.isNaN(date.getTime())
    ? "—"
    : date.toLocaleString();
};

const getList = (data) => {
  if (Array.isArray(data)) return data;
  return data?.content || data?.items || data?.data || [];
};

const getStatusLabel = (status) => {
  const labels = {
    OPEN: "Open",
    IN_PROGRESS: "In Progress",
    RESOLVED: "Resolved",
    CLOSED: "Closed",
  };

  return labels[String(status || "").toUpperCase()] || status || "Open";
};

const getPriorityClass = (priority) =>
  String(priority || "MEDIUM").toLowerCase();

export default function IncidentsPage() {
  const [incidents, setIncidents] = useState([]);
  const [analysts, setAnalysts] = useState([]);
  const [teams, setTeams] = useState([]);
  const [users, setUsers] = useState([]);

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

  const analystMap = useMemo(
    () =>
      new Map(
        analysts.map((user) => [String(user.id), user])
      ),
    [analysts]
  );

  const userMap = useMemo(
    () =>
      new Map(
        users.map((user) => [String(user.id), user])
      ),
    [users]
  );

  const teamMap = useMemo(
    () =>
      new Map(
        teams.map((team) => [String(team.id), team])
      ),
    [teams]
  );

  const getUserName = (id) => {
    if (id == null) return "Not recorded";

    const user = userMap.get(String(id));

    return (
      user?.name ||
      user?.fullName ||
      user?.email ||
      `User #${id}`
    );
  };

  const getAnalystName = (id) => {
    if (id == null) return "Unassigned";

    const user = analystMap.get(String(id));

    return (
      user?.name ||
      user?.fullName ||
      user?.email ||
      `User #${id}`
    );
  };

  const getTeamName = (id) => {
    if (id == null) return "Unassigned";

    const team = teamMap.get(String(id));

    return (
      team?.name ||
      team?.teamName ||
      `Team #${id}`
    );
  };

  // LOAD USERS AND TEAMS
  const loadReferenceData = useCallback(async () => {
    const [usersData, teamsData] = await Promise.all([
      securityApi.getManagementUsers(),
      securityApi.getManagementTeams(),
    ]);

    const userList = getList(usersData);
    const teamList = getList(teamsData);

    setUsers(userList);

    setAnalysts(
      userList.filter(
        (user) =>
          String(user.role || "").toUpperCase() === "ANALYST" &&
          user.active === true
      )
    );

    setTeams(teamList);
  }, []);

  // LOAD INCIDENTS
  const loadIncidents = useCallback(async () => {
    try {
      setLoading(true);
      setError("");

      const data = await securityApi.getIncidents(statusFilter);
      const incidentList = getList(data);

      setIncidents(incidentList);

      setAssignments((previous) => {
        const updated = { ...previous };

        incidentList.forEach((incident) => {
          if (updated[incident.id] === undefined) {
            updated[incident.id] =
              incident.assignedToUserId != null
                ? String(incident.assignedToUserId)
                : "";
          }
        });

        return updated;
      });

      setTeamAssignments((previous) => {
        const updated = { ...previous };

        incidentList.forEach((incident) => {
          if (updated[incident.id] === undefined) {
            updated[incident.id] =
              incident.assignedTeamId != null
                ? String(incident.assignedTeamId)
                : "";
          }
        });

        return updated;
      });

      setNotes((previous) => {
        const updated = { ...previous };

        incidentList.forEach((incident) => {
          if (updated[incident.id] === undefined) {
            updated[incident.id] = "";
          }
        });

        return updated;
      });
    } catch (err) {
      setError(err.message || "Unable to load incidents.");
    } finally {
      setLoading(false);
    }
  }, [statusFilter]);

  // INITIAL LOAD
  useEffect(() => {
    const initialize = async () => {
      try {
        await loadReferenceData();
      } catch (err) {
        setError(err.message || "Unable to load users and teams.");
      }

      await loadIncidents();
    };

    initialize();
  }, [loadReferenceData, loadIncidents]);

  // REFRESH
  const refreshData = async () => {
    try {
      setError("");
      setSuccess("");

      await loadReferenceData();
      await loadIncidents();
    } catch (err) {
      setError(err.message || "Unable to refresh data.");
    }
  };

  // CREATE INCIDENT
  const handleCreateIncident = async (event) => {
    event.preventDefault();

    try {
      setSaving(true);
      setError("");
      setSuccess("");

      await securityApi.createIncident(formData);

      setFormData({
        title: "",
        description: "",
        priority: "MEDIUM",
      });

      setShowForm(false);
      setSuccess("Incident created successfully.");

      await loadIncidents();
    } catch (err) {
      setError(err.message || "Unable to create incident.");
    } finally {
      setSaving(false);
    }
  };

  // ASSIGN ANALYST
  const assignAnalyst = async (incidentId) => {
    const selectedId = assignments[incidentId];

    if (!selectedId) {
      setError("Please select an analyst.");
      return;
    }

    try {
      setSaving(true);
      setError("");
      setSuccess("");

      await securityApi.assignIncident(
        incidentId,
        selectedId
      );

      setSuccess("Analyst assigned successfully.");
      await loadIncidents();
    } catch (err) {
      setError(err.message || "Unable to assign analyst.");
    } finally {
      setSaving(false);
    }
  };

  // ASSIGN TEAM
  const assignTeam = async (incidentId) => {
    const selectedId = teamAssignments[incidentId];

    if (!selectedId) {
      setError("Please select a team.");
      return;
    }

    try {
      setSaving(true);
      setError("");
      setSuccess("");

      await securityApi.assignIncidentTeam(
        incidentId,
        selectedId
      );

      setSuccess("Incident team assigned successfully.");
      await loadIncidents();
    } catch (err) {
      setError(err.message || "Unable to assign team.");
    } finally {
      setSaving(false);
    }
  };

  // UPDATE STATUS
  const changeStatus = async (incidentId, newStatus) => {
    try {
      setSaving(true);
      setError("");
      setSuccess("");

      await securityApi.updateIncidentStatus(
        incidentId,
        newStatus
      );

      setSuccess("Incident status updated successfully.");
      await loadIncidents();
    } catch (err) {
      setError(err.message || "Unable to update status.");
    } finally {
      setSaving(false);
    }
  };

  // RESOLVE INCIDENT
  const resolveIncident = async (incidentId) => {
    const resolutionNotes = (notes[incidentId] || "").trim();

    if (!resolutionNotes) {
      setError("Please enter resolution notes before resolving.");
      return;
    }

    try {
      setSaving(true);
      setError("");
      setSuccess("");

      await securityApi.resolveIncident(
        incidentId,
        resolutionNotes
      );

      setSuccess("Incident resolved successfully.");

      setNotes((previous) => ({
        ...previous,
        [incidentId]: "",
      }));

      await loadIncidents();
    } catch (err) {
      setError(err.message || "Unable to resolve incident.");
    } finally {
      setSaving(false);
    }
  };

  // ACTIVITY HISTORY
  const toggleActivities = async (incidentId) => {
    if (expandedActivity === incidentId) {
      setExpandedActivity(null);
      return;
    }

    setExpandedActivity(incidentId);

    if (activities[incidentId]) return;

    try {
      setActivityLoading(incidentId);

      const response =
        await securityApi.getIncidentActivities(incidentId);

      setActivities((previous) => ({
        ...previous,
        [incidentId]: getList(response),
      }));
    } catch (err) {
      setError(err.message || "Unable to load activities.");
      setExpandedActivity(null);
    } finally {
      setActivityLoading(null);
    }
  };

  // SEARCH AND FILTER
  const filteredIncidents = useMemo(() => {
    const query = search.trim().toLowerCase();

    return incidents.filter((incident) => {
      const matchesSearch =
        !query ||
        String(incident.id).includes(query) ||
        (incident.title || "").toLowerCase().includes(query) ||
        (incident.description || "").toLowerCase().includes(query);

      const matchesPriority =
        !priorityFilter ||
        String(incident.priority).toUpperCase() === priorityFilter;

      return matchesSearch && matchesPriority;
    });
  }, [incidents, search, priorityFilter]);

  // STATISTICS
  const criticalCount = incidents.filter(
    (incident) => incident.priority === "CRITICAL"
  ).length;

  const inProgressCount = incidents.filter(
    (incident) => incident.status === "IN_PROGRESS"
  ).length;

  const resolvedCount = incidents.filter(
    (incident) => FINAL_STATUSES.includes(
      String(incident.status).toUpperCase()
    )
  ).length;

  return (
    <div className="security-page">

      {/* HEADER */}
      <div className="page-heading">
        <div>
          <p className="eyebrow">SECURITY RESPONSE</p>
          <h1>Incident Management</h1>
          <p>
            Track security incidents, assign analysts and teams,
            monitor investigations and record resolutions.
          </p>
        </div>

        <div className="incident-header-actions">
          <button
            type="button"
            className="refresh-btn"
            onClick={refreshData}
            disabled={loading || saving}
          >
            ↻ Refresh
          </button>

          <button
            type="button"
            className="refresh-btn"
            onClick={() => {
              setError("");
              setSuccess("");
              setShowForm((value) => !value);
            }}
          >
            {showForm ? "✕ Cancel" : "+ Add Incident"}
          </button>
        </div>
      </div>

      {/* MESSAGES */}
      {error && (
        <div className="error-message">
          {error}
        </div>
      )}

      {success && (
        <div className="success-message">
          {success}
        </div>
      )}

      {/* CREATE INCIDENT */}
      {showForm && (
        <div className="table-panel incident-form-panel">
          <div className="table-toolbar">
            <div>
              <h2>Create New Incident</h2>
              <p>Enter the incident details below.</p>
            </div>
          </div>

          <form
            onSubmit={handleCreateIncident}
            className="incident-controls"
          >
            <input
              type="text"
              placeholder="Enter incident title"
              value={formData.title}
              required
              maxLength={200}
              onChange={(event) =>
                setFormData((previous) => ({
                  ...previous,
                  title: event.target.value,
                }))
              }
            />

            <textarea
              placeholder="Describe the security incident..."
              value={formData.description}
              rows={4}
              onChange={(event) =>
                setFormData((previous) => ({
                  ...previous,
                  description: event.target.value,
                }))
              }
            />

            <select
              value={formData.priority}
              onChange={(event) =>
                setFormData((previous) => ({
                  ...previous,
                  priority: event.target.value,
                }))
              }
            >
              <option value="LOW">Low Priority</option>
              <option value="MEDIUM">Medium Priority</option>
              <option value="HIGH">High Priority</option>
              <option value="CRITICAL">Critical Priority</option>
            </select>

            <button
              type="submit"
              className="refresh-btn"
              disabled={saving}
            >
              {saving ? "Creating..." : "Create Incident"}
            </button>
          </form>
        </div>
      )}

      {/* STATISTICS */}
      <div className="security-stats">
        <div className="security-stat">
          <span>Total Incidents</span>
          <strong>{incidents.length}</strong>
        </div>

        <div className="security-stat critical">
          <span>Critical</span>
          <strong>{criticalCount}</strong>
        </div>

        <div className="security-stat high">
          <span>In Progress</span>
          <strong>{inProgressCount}</strong>
        </div>

        <div className="security-stat">
          <span>Resolved</span>
          <strong>{resolvedCount}</strong>
        </div>
      </div>

      {/* INCIDENT REGISTER */}
      <div className="table-panel">
        <div className="table-toolbar incident-toolbar">
          <div>
            <h2>Incident Register</h2>
            <p>
              View incidents and manage the response workflow.
            </p>
          </div>

          <div className="incident-filters">
            <input
              type="search"
              placeholder="Search incidents..."
              value={search}
              onChange={(event) => setSearch(event.target.value)}
            />

            <select
              value={statusFilter}
              onChange={(event) => setStatusFilter(event.target.value)}
            >
              <option value="">All Statuses</option>
              <option value="OPEN">Open</option>
              <option value="IN_PROGRESS">In Progress</option>
              <option value="RESOLVED">Resolved</option>
              <option value="CLOSED">Closed</option>
            </select>

            <select
              value={priorityFilter}
              onChange={(event) => setPriorityFilter(event.target.value)}
            >
              <option value="">All Priorities</option>
              <option value="CRITICAL">Critical</option>
              <option value="HIGH">High</option>
              <option value="MEDIUM">Medium</option>
              <option value="LOW">Low</option>
            </select>
          </div>
        </div>

        {loading ? (
          <p className="empty-state">
            Loading incidents...
          </p>
        ) : filteredIncidents.length === 0 ? (
          <p className="empty-state">
            No incidents found.
          </p>
        ) : (
          <div className="incident-grid">
            {filteredIncidents.map((incident) => {
              const isFinal = FINAL_STATUSES.includes(
                String(incident.status).toUpperCase()
              );

              const isActivityOpen =
                expandedActivity === incident.id;

              return (
                <article
                  className="incident-card"
                  key={incident.id}
                >
                  {/* CARD HEADER */}
                  <div className="incident-card-top">
                    <span className="incident-id">
                      INC #{incident.id}
                    </span>

                    <span
                      className={`severity ${getPriorityClass(
                        incident.priority
                      )}`}
                    >
                      {incident.priority || "MEDIUM"}
                    </span>
                  </div>

                  <h3>{incident.title}</h3>

                  <p className="incident-description">
                    {incident.description ||
                      "No description provided."}
                  </p>

                  {/* STATUS AND ALERT */}
                  <div className="incident-meta">
                    <span>
                      Alert ID: {incident.alertId ?? "Manual"}
                    </span>

                    <span
                      className={`status-pill ${String(
                        incident.status
                      ).toLowerCase()}`}
                    >
                      {getStatusLabel(incident.status)}
                    </span>
                  </div>

                  {/* ASSIGNMENT DETAILS */}
                  <div className="incident-meta">
                    <span>
                      Assigned Analyst:{" "}
                      <strong>
                        {getAnalystName(incident.assignedToUserId)}
                      </strong>
                    </span>
                  </div>

                  <div className="incident-meta">
                    <span>
                      Assigned Team:{" "}
                      <strong>
                        {getTeamName(incident.assignedTeamId)}
                      </strong>
                    </span>
                  </div>

                  {/* TEAM RECOMMENDATION */}
                  {incident.teamRecommendationReason && (
                    <div className="recommendation-box">
                      <strong>Team Recommendation</strong>
                      <p>
                        {incident.teamRecommendationReason}
                      </p>
                    </div>
                  )}

                  <div className="incident-meta">
                    <span>
                      Created: {formatDate(incident.createdAt)}
                    </span>
                  </div>

                  {/* ACTIVE INCIDENT CONTROLS */}
                  {!isFinal && (
                    <div className="incident-controls">

                      <label>Assign / Reassign Analyst</label>

                      <div className="inline-control">
                        <select
                          value={assignments[incident.id] || ""}
                          onChange={(event) =>
                            setAssignments((previous) => ({
                              ...previous,
                              [incident.id]: event.target.value,
                            }))
                          }
                        >
                          <option value="">
                            Select an analyst
                          </option>

                          {analysts.map((analyst) => (
                            <option
                              key={analyst.id}
                              value={String(analyst.id)}
                            >
                              {analyst.name ||
                                analyst.email ||
                                `User #${analyst.id}`}
                              {analyst.email
                                ? ` (${analyst.email})`
                                : ""}
                            </option>
                          ))}
                        </select>

                        <button
                          type="button"
                          onClick={() => assignAnalyst(incident.id)}
                          disabled={saving || analysts.length === 0}
                        >
                          Assign
                        </button>
                      </div>

                      {/* TEAM ASSIGNMENT */}
                      <label>Assign / Reassign Team</label>

                      <div className="inline-control">
                        <select
                          value={teamAssignments[incident.id] || ""}
                          onChange={(event) =>
                            setTeamAssignments((previous) => ({
                              ...previous,
                              [incident.id]: event.target.value,
                            }))
                          }
                        >
                          <option value="">
                            Select a team
                          </option>

                          {teams.map((team) => (
                            <option
                              key={team.id}
                              value={String(team.id)}
                            >
                              {team.name ||
                                team.teamName ||
                                `Team #${team.id}`}
                            </option>
                          ))}
                        </select>

                        <button
                          type="button"
                          onClick={() => assignTeam(incident.id)}
                          disabled={saving || teams.length === 0}
                        >
                          Assign
                        </button>
                      </div>

                      {/* STATUS UPDATE */}
                      <label>Update Status</label>

                      <select
                        value={
                          ["OPEN", "IN_PROGRESS"].includes(
                            incident.status
                          )
                            ? incident.status
                            : "OPEN"
                        }
                        onChange={(event) =>
                          changeStatus(
                            incident.id,
                            event.target.value
                          )
                        }
                        disabled={saving}
                      >
                        <option value="OPEN">Open</option>
                        <option value="IN_PROGRESS">
                          In Progress
                        </option>
                      </select>

                      {/* RESOLUTION */}
                      <label>Resolution Notes</label>

                      <textarea
                        placeholder="Explain the investigation and resolution..."
                        rows={3}
                        value={notes[incident.id] || ""}
                        onChange={(event) =>
                          setNotes((previous) => ({
                            ...previous,
                            [incident.id]: event.target.value,
                          }))
                        }
                      />

                      <button
                        type="button"
                        className="resolve-btn"
                        onClick={() =>
                          resolveIncident(incident.id)
                        }
                        disabled={saving}
                      >
                        {saving
                          ? "Please wait..."
                          : "Resolve Incident"}
                      </button>
                    </div>
                  )}

                  {/* RESOLVED DETAILS */}
                  {isFinal && (
                    <div className="resolved-note">
                      <h4>
                        {incident.status === "CLOSED"
                          ? "Incident Closed"
                          : "Incident Resolved"}
                      </h4>

                      <p>
                        <strong>Assigned Analyst:</strong>{" "}
                        {getAnalystName(incident.assignedToUserId)}
                      </p>

                      <p>
                        <strong>Assigned Team:</strong>{" "}
                        {getTeamName(incident.assignedTeamId)}
                      </p>

                      <p>
                        <strong>Resolved At:</strong>{" "}
                        {formatDate(incident.resolvedAt)}
                      </p>

                      <p>
                        <strong>Resolved By:</strong>{" "}
                        {getUserName(incident.resolvedByUserId)}
                      </p>

                      <p>
                        <strong>Resolution Notes:</strong>{" "}
                        {incident.resolutionNotes ||
                          "No resolution notes recorded."}
                      </p>
                    </div>
                  )}

                  {/* ACTIVITY HISTORY */}
                  <div className="activity-section">
                    <button
                      type="button"
                      className="activity-toggle"
                      onClick={() => toggleActivities(incident.id)}
                    >
                      {isActivityOpen
                        ? "− Hide Activity History"
                        : "+ View Activity History"}
                    </button>

                    {isActivityOpen && (
                      <div className="activity-list">
                        {activityLoading === incident.id ? (
                          <p>Loading activity...</p>
                        ) : (activities[incident.id] || []).length === 0 ? (
                          <p>No activity history available.</p>
                        ) : (
                          activities[incident.id].map(
                            (activity, index) => (
                              <div
                                className="activity-item"
                                key={activity.id || index}
                              >
                                <strong>
                                  {(
                                    activity.action ||
                                    activity.activityType ||
                                    activity.eventType ||
                                    "Activity"
                                  ).replaceAll("_", " ")}
                                </strong>

                                <p>
                                  {activity.details ||
                                    activity.description ||
                                    activity.message ||
                                    "Incident activity recorded."}
                                </p>

                                <small>
                                  {activity.actorName ||
                                    activity.performedByName ||
                                    getUserName(activity.actorId)}
                                  {" · "}
                                  {formatDate(
                                    activity.createdAt ||
                                    activity.timestamp
                                  )}
                                </small>
                              </div>
                            )
                          )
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
    </div>
  );
}
