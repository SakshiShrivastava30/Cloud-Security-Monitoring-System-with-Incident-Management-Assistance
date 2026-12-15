import { useCallback, useEffect, useState } from "react";
import { securityApi } from "../services/securityApi";
import "./SecurityPages.css";
import "./PlaybooksPage.css";

const SEVERITIES = ["LOW", "MEDIUM", "HIGH", "CRITICAL"];

const EMPTY_PLAYBOOK = { name: "", description: "", severity: "HIGH" };
const EMPTY_ACTION = { actionConfig: "", executionOrder: "" };

function formatTime(value) {
  if (!value) return "—";
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? value : date.toLocaleString();
}

function asList(data) {
  if (Array.isArray(data)) return data;
  if (Array.isArray(data?.content)) return data.content;
  return [];
}

function Pill({ value }) {
  const text = value || "—";
  return (
    <span className={`status-pill ${String(text).toLowerCase()}`}>{text}</span>
  );
}

export default function PlaybooksPage({ role = "Viewer" }) {
  const canEdit = role === "Admin" || role === "Analyst";

  const [playbooks, setPlaybooks] = useState([]);
  const [incidents, setIncidents] = useState([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");
  const [busy, setBusy] = useState(false);

  const [showForm, setShowForm] = useState(false);
  const [form, setForm] = useState(EMPTY_PLAYBOOK);

  const [selectedId, setSelectedId] = useState(null);
  const [actions, setActions] = useState([]);
  const [executions, setExecutions] = useState([]);
  const [actionForm, setActionForm] = useState(EMPTY_ACTION);
  const [incidentId, setIncidentId] = useState("");
  const [openExecution, setOpenExecution] = useState(null);
  const [executionSteps, setExecutionSteps] = useState([]);
  const [reloadKey, setReloadKey] = useState(0);

  const selected = playbooks.find((p) => p.id === selectedId) || null;

  // A playbook can only run on incidents of the same severity
  // (incidents without a severity are matched on priority).
  const matchingIncidents = selected
    ? incidents.filter(
        (i) =>
          String(i.severity || i.priority || "").toUpperCase() ===
          String(selected.severity || "").toUpperCase()
      )
    : [];

  // Load playbooks (and open incidents for the "Run" dropdown)
  useEffect(() => {
    let cancelled = false;

    async function load() {
      try {
        const [pbData, incData] = await Promise.all([
          securityApi.getPlaybooks(),
          securityApi.getIncidents().catch(() => []),
        ]);
        if (cancelled) return;
        setPlaybooks(asList(pbData));
        setIncidents(
          asList(incData).filter(
            (i) => !["RESOLVED", "CLOSED"].includes(i.status)
          )
        );
        setError("");
      } catch (err) {
        if (!cancelled) setError(err.message);
      } finally {
        if (!cancelled) setLoading(false);
      }
    }

    load();
    return () => {
      cancelled = true;
    };
  }, [reloadKey]);

  // Load steps and run history of the selected playbook
  useEffect(() => {
    if (!selectedId) return undefined;
    let cancelled = false;

    async function loadDetail() {
      try {
        const [actionData, execData] = await Promise.all([
          securityApi.getPlaybookActions(selectedId),
          securityApi.getPlaybookExecutions(selectedId),
        ]);
        if (cancelled) return;
        setActions(
          asList(actionData)
            .slice()
            .sort((a, b) => (a.executionOrder ?? 0) - (b.executionOrder ?? 0))
        );
        setExecutions(
          asList(execData)
            .slice()
            .sort((a, b) => (b.id ?? 0) - (a.id ?? 0))
        );
      } catch (err) {
        if (!cancelled) setError(err.message);
      }
    }

    loadDetail();
    return () => {
      cancelled = true;
    };
  }, [selectedId, reloadKey]);

  const refresh = useCallback(() => setReloadKey((k) => k + 1), []);

  async function run(task, successMessage) {
    setBusy(true);
    setError("");
    setNotice("");
    try {
      const result = await task();
      if (successMessage) setNotice(successMessage);
      refresh();
      return result;
    } catch (err) {
      setError(err.message);
      return null;
    } finally {
      setBusy(false);
    }
  }

  function selectPlaybook(id) {
    setOpenExecution(null);
    setExecutionSteps([]);
    setActionForm(EMPTY_ACTION);
    setIncidentId("");
    if (id === selectedId) {
      setSelectedId(null);
      return;
    }
    setActions([]);
    setExecutions([]);
    setSelectedId(id);
  }

  async function handleCreate(event) {
    event.preventDefault();
    if (!form.name.trim()) {
      setError("Please give the playbook a name.");
      return;
    }
    const created = await run(
      () => securityApi.createPlaybook({ ...form, status: "DRAFT" }),
      "Playbook created as a draft. Add at least one step, then activate it."
    );
    if (created) {
      setForm(EMPTY_PLAYBOOK);
      setShowForm(false);
      if (created.id) setSelectedId(created.id);
    }
  }

  function changeStatus(playbook, status) {
    run(
      () => securityApi.updatePlaybook(playbook.id, {
          name: playbook.name,
          description: playbook.description,
          severity: playbook.severity,
          status,
        }),
      `"${playbook.name}" is now ${status}.`
    );
  }

  function removePlaybook(playbook) {
    run(async () => {
      await securityApi.deletePlaybook(playbook.id);
      setSelectedId(null);
    }, `"${playbook.name}" was deleted.`);
  }

  async function handleAddAction(event) {
    event.preventDefault();
    if (!actionForm.actionConfig.trim()) {
      setError("Write the notification message for this step.");
      return;
    }
    const order =
      Number(actionForm.executionOrder) ||
      actions.reduce((max, a) => Math.max(max, a.executionOrder ?? 0), 0) + 1;

    const added = await run(
      () =>
        securityApi.addPlaybookAction(selected.id, {
          actionType: "NOTIFICATION",
          actionConfig: actionForm.actionConfig.trim(),
          executionOrder: order,
        }),
      "Step added."
    );
    if (added) setActionForm(EMPTY_ACTION);
  }

  async function handleExecute() {
    const execution = await run(
      () => securityApi.executePlaybook(selected.id, incidentId || null),
      null
    );
    if (execution) {
      setNotice(
        `Run #${execution.id} finished with status ${execution.executionStatus}.`
      );
      showExecution(execution.id);
    }
  }

  async function showExecution(executionId) {
    if (openExecution === executionId) {
      setOpenExecution(null);
      return;
    }
    setOpenExecution(executionId);
    setExecutionSteps([]);
    try {
      const data = await securityApi.getExecutionActions(executionId);
      setExecutionSteps(asList(data));
    } catch (err) {
      setError(err.message);
    }
  }

  const activeCount = playbooks.filter((p) => p.status === "ACTIVE").length;
  const draftCount = playbooks.filter((p) => p.status === "DRAFT").length;
  const lastRun = executions[0];

  return (
    <div className="security-page">
      <div className="page-heading">
        <div>
          <p className="eyebrow">AUTOMATED RESPONSE</p>
          <h1>Playbook Automation</h1>
          <p>
            Build step-by-step response playbooks and run them against
            incidents.
          </p>
        </div>

        <div style={{ display: "flex", gap: "10px", flexWrap: "wrap" }}>
          <button className="refresh-btn" onClick={refresh} disabled={busy}>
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
              {showForm ? "✕ Cancel" : "+ New Playbook"}
            </button>
          )}
        </div>
      </div>

      {error && <div className="error-message">{error}</div>}
      {notice && <div className="resolved-note">{notice}</div>}

      <div className="security-stats">
        <div className="security-stat">
          <span>Total Playbooks</span>
          <strong>{playbooks.length}</strong>
        </div>
        <div className="security-stat">
          <span>Active</span>
          <strong>{activeCount}</strong>
        </div>
        <div className="security-stat high">
          <span>Drafts</span>
          <strong>{draftCount}</strong>
        </div>
      </div>

      {canEdit && showForm && (
        <div className="table-panel">
          <div className="table-toolbar">
            <h2>New Playbook</h2>
            <p>
              It starts as a draft so you can add steps before it can run.
              Only one playbook per severity can be active at a time.
            </p>
          </div>
          <form className="playbook-form" onSubmit={handleCreate}>
            <label>
              Name
              <input
                value={form.name}
                maxLength={150}
                placeholder="e.g. Malware detected on endpoint"
                onChange={(e) => setForm({ ...form, name: e.target.value })}
              />
            </label>
            <label>
              Severity
              <select
                value={form.severity}
                onChange={(e) => setForm({ ...form, severity: e.target.value })}
              >
                {SEVERITIES.map((s) => (
                  <option key={s}>{s}</option>
                ))}
              </select>
            </label>
            <label className="wide">
              Description
              <textarea
                rows={2}
                value={form.description}
                placeholder="When should the team use this playbook?"
                onChange={(e) =>
                  setForm({ ...form, description: e.target.value })
                }
              />
            </label>
            <div>
              <button className="resolve-btn" type="submit" disabled={busy}>
                Create Playbook
              </button>
            </div>
          </form>
        </div>
      )}

      <div className="table-panel">
        <div className="table-toolbar">
          <h2>Playbooks</h2>
          <p>Select a playbook to see its steps and run history.</p>
        </div>

        {loading ? (
          <div className="empty-state">Loading playbooks…</div>
        ) : playbooks.length === 0 ? (
          <div className="empty-state">
            No playbooks yet.
            {canEdit ? " Use “+ New Playbook” to create the first one." : ""}
          </div>
        ) : (
          <div className="table-scroll">
            <table className="security-table">
              <thead>
                <tr>
                  <th>Playbook</th>
                  <th>Severity</th>
                  <th>Status</th>
                  <th>Created</th>
                  <th>Actions</th>
                </tr>
              </thead>
              <tbody>
                {playbooks.map((pb) => (
                  <tr
                    key={pb.id}
                    className={pb.id === selectedId ? "selected-row" : ""}
                  >
                    <td>
                      <strong>{pb.name}</strong>
                      <small>{pb.description || "No description"}</small>
                    </td>
                    <td>
                      <span
                        className={`severity ${String(
                          pb.severity
                        ).toLowerCase()}`}
                      >
                        {pb.severity}
                      </span>
                    </td>
                    <td>
                      <Pill value={pb.status} />
                    </td>
                    <td>{formatTime(pb.createdAt)}</td>
                    <td>
                      <div className="action-group">
                        <button onClick={() => selectPlaybook(pb.id)}>
                          {pb.id === selectedId ? "Close" : "Open"}
                        </button>
                        {canEdit && pb.status !== "ACTIVE" && (
                          <button
                            className="resolve-btn"
                            disabled={busy}
                            onClick={() => changeStatus(pb, "ACTIVE")}
                          >
                            Activate
                          </button>
                        )}
                        {canEdit && pb.status === "ACTIVE" && (
                          <button
                            className="secondary-action"
                            disabled={busy}
                            onClick={() => changeStatus(pb, "INACTIVE")}
                          >
                            Deactivate
                          </button>
                        )}
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>

      {selected && (
        <div className="playbook-detail">
          <div className="table-panel playbook-section">
            <h3>Steps in “{selected.name}”</h3>

            {actions.length === 0 ? (
              <p className="playbook-note">
                No steps yet. A playbook needs at least one step before it can
                run.
              </p>
            ) : (
              <ol className="playbook-steps">
                {actions.map((a) => (
                  <li key={a.id}>
                    <strong>
                    STEP-
                      {a.executionOrder} : {a.actionConfig}
                    </strong>
                    <small>{a.actionConfig}</small>
                  </li>
                ))}
              </ol>
            )}

            {canEdit && (
              <form className="playbook-form" onSubmit={handleAddAction}>
                <label className="wide">
                  Notification message
                  <textarea
                    rows={2}
                    value={actionForm.actionConfig}
                    placeholder="e.g. Notify the SOC team: isolate the affected machine"
                    onChange={(e) =>
                      setActionForm({
                        ...actionForm,
                        actionConfig: e.target.value,
                      })
                    }
                  />
                </label>
                <label>
                  Order (optional)
                  <input
                    type="number"
                    min="1"
                    value={actionForm.executionOrder}
                    placeholder="next"
                    onChange={(e) =>
                      setActionForm({
                        ...actionForm,
                        executionOrder: e.target.value,
                      })
                    }
                  />
                </label>
                <div>
                  <button type="submit" className="refresh-btn" disabled={busy}>
                    + Add Step
                  </button>
                </div>
              </form>
            )}
            <p className="playbook-note">
              Notification steps are simulated for now: the run records the
              message instead of sending it.
            </p>
          </div>

          <div className="table-panel playbook-section">
            <h3>Run Playbook</h3>

            {canEdit ? (
              selected.status === "ACTIVE" ? (
                <div className="playbook-form">
                  <label className="wide">
                    Link to incident (optional)
                    <select
                      value={incidentId}
                      onChange={(e) => setIncidentId(e.target.value)}
                    >
                      <option value="">No incident</option>
                      {matchingIncidents.map((i) => (
                        <option key={i.id} value={i.id}>
                          #{i.id} {i.title}
                          {i.severity ? ` (${i.severity})` : ""}
                        </option>
                      ))}
                    </select>
                  </label>
                  <p className="playbook-note wide">
                    {matchingIncidents.length === 0
                      ? `No open ${selected.severity} incidents. You can still run it without one.`
                      : `Showing open ${selected.severity} incidents only.`}
                  </p>
                  <div>
                    <button
                      className="resolve-btn"
                      disabled={busy || actions.length === 0}
                      onClick={handleExecute}
                    >
                      ▶ Run Now
                    </button>
                  </div>
                </div>
              ) : (
                <p className="playbook-note">
                  Activate this playbook to run it.
                </p>
              )
            ) : (
              <p className="playbook-note">
                Only Admins and Analysts can run playbooks.
              </p>
            )}

            {lastRun && (
              <p className="playbook-note">
                Last run: #{lastRun.id} <Pill value={lastRun.executionStatus} />{" "}
                {formatTime(lastRun.completedAt || lastRun.startedAt)}
              </p>
            )}
          </div>
        </div>
      )}

      {selected && (
        <div className="table-panel">
          <div className="table-toolbar">
            <h2>Run History</h2>
            <p>Every run of “{selected.name}”, newest first.</p>
          </div>

          {executions.length === 0 ? (
            <div className="empty-state">This playbook has not run yet.</div>
          ) : (
            <div className="table-scroll">
              <table className="security-table">
                <thead>
                  <tr>
                    <th>Run</th>
                    <th>Status</th>
                    <th>Incident</th>
                    <th>Started</th>
                    <th>Finished</th>
                    <th></th>
                  </tr>
                </thead>
                <tbody>
                  {executions.map((ex) => (
                    <tr key={ex.id}>
                      <td>
                        <strong>#{ex.id}</strong>
                        {openExecution === ex.id && (
                          <ul className="playbook-steps">
                            {executionSteps.length === 0 ? (
                              <li>Loading step results…</li>
                            ) : (
                              executionSteps.map((step) => (
                                <li key={step.id}>
                                  <Pill value={step.executionStatus} />{" "}
                                  STEP-
                                  {step.action?.executionOrder}:{" "}
                                  {step.action?.actionConfig}
                                  <small>{step.executionResult}</small>
                                </li>
                              ))
                            )}
                          </ul>
                        )}
                      </td>
                      <td>
                        <Pill value={ex.executionStatus} />
                      </td>
                      <td>
                        {ex.incident
                          ? `#${ex.incident.id} ${ex.incident.title || ""}`
                          : "—"}
                      </td>
                      <td>{formatTime(ex.startedAt)}</td>
                      <td>{formatTime(ex.completedAt)}</td>
                      <td>
                        <div className="action-group">
                          <button onClick={() => showExecution(ex.id)}>
                            {openExecution === ex.id ? "Hide steps" : "Steps"}
                          </button>
                        </div>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </div>
      )}

      {selected && canEdit && actions.length === 0 && executions.length === 0 && (
        <div className="action-group">
          <button
            className="secondary-action"
            disabled={busy}
            onClick={() => removePlaybook(selected)}
          >
            Delete “{selected.name}”
          </button>
        </div>
      )}
    </div>
  );
}
