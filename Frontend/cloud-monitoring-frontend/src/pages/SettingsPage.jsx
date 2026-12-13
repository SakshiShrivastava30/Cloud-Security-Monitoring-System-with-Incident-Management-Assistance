import { useEffect, useState } from "react";
import { securityApi } from "../services/securityApi";
import "./SecurityPages.css";
import "./SettingsPages.css";

// Settings & Configuration: personal profile, password, notification
// preferences and start page for every user, plus organisation-wide
// settings that only Admins can change.

const SEVERITY_LABELS = {
  LOW: "Low and above (everything)",
  MEDIUM: "Medium and above",
  HIGH: "High and Critical",
  CRITICAL: "Critical only",
};

const PASSWORD_RULES = [
  ["At least 8 characters", (p) => p.length >= 8],
  ["An uppercase letter", (p) => /[A-Z]/.test(p)],
  ["A lowercase letter", (p) => /[a-z]/.test(p)],
  ["A number", (p) => /[0-9]/.test(p)],
  ["A special character", (p) => /[^A-Za-z0-9\s]/.test(p)],
];

function Section({ title, description, children }) {
  return (
    <section className="set-card">
      <header>
        <h2>{title}</h2>
        {description && <p>{description}</p>}
      </header>
      {children}
    </section>
  );
}

function Toggle({ label, hint, checked, onChange, disabled }) {
  return (
    <label className={`set-toggle ${disabled ? "disabled" : ""}`}>
      <span>
        <strong>{label}</strong>
        {hint && <small>{hint}</small>}
      </span>
      <input
        type="checkbox"
        checked={checked}
        disabled={disabled}
        onChange={(e) => onChange(e.target.checked)}
      />
      <i aria-hidden="true" />
    </label>
  );
}

function Status({ state }) {
  if (!state) return null;
  return (
    <div className={state.ok ? "set-success" : "error-message"}>{state.text}</div>
  );
}

export default function SettingsPage({ role }) {
  const isAdmin = role === "Admin";

  const [data, setData] = useState(null);
  const [prefs, setPrefs] = useState(null);
  const [system, setSystem] = useState(null);
  const [name, setName] = useState("");
  const [loadError, setLoadError] = useState("");

  const [profileStatus, setProfileStatus] = useState(null);
  const [prefStatus, setPrefStatus] = useState(null);
  const [systemStatus, setSystemStatus] = useState(null);
  const [passwordStatus, setPasswordStatus] = useState(null);

  const [currentPassword, setCurrentPassword] = useState("");
  const [newPassword, setNewPassword] = useState("");
  const [confirmPassword, setConfirmPassword] = useState("");
  const [saving, setSaving] = useState("");

  useEffect(() => {
    let cancelled = false;
    const timer = setTimeout(async () => {
      try {
        const [me, sys] = await Promise.all([
          securityApi.getMySettings(),
          securityApi.getSystemSettings(),
        ]);
        if (cancelled) return;
        setData(me);
        setPrefs(me.preferences);
        setName(me.profile?.name || "");
        setSystem(sys);
      } catch (err) {
        if (!cancelled) setLoadError(err.message);
      }
    }, 0);
    return () => {
      cancelled = true;
      clearTimeout(timer);
    };
  }, []);

  async function saveProfile(e) {
    e.preventDefault();
    setSaving("profile");
    try {
      const result = await securityApi.updateMyProfile(name.trim());
      // A fresh token carries the new name, so the top bar updates on reload.
      if (result.token) sessionStorage.setItem("token", result.token);
      setProfileStatus({ ok: true, text: "Name saved. Reloading to show it everywhere..." });
      setTimeout(() => window.location.reload(), 900);
    } catch (err) {
      setProfileStatus({ ok: false, text: err.message });
    } finally {
      setSaving("");
    }
  }

  async function savePreferences() {
    setSaving("prefs");
    try {
      const me = await securityApi.updateMyPreferences(prefs);
      setPrefs(me.preferences);
      setPrefStatus({ ok: true, text: "Preferences saved." });
    } catch (err) {
      setPrefStatus({ ok: false, text: err.message });
    } finally {
      setSaving("");
    }
  }

  async function saveSystem() {
    setSaving("system");
    try {
      const sys = await securityApi.updateSystemSettings({
        autoIncidentMinSeverity: system.autoIncidentMinSeverity,
        allowSelfRegistration: system.allowSelfRegistration,
        notificationRetentionDays: system.notificationRetentionDays,
      });
      setSystem(sys);
      setSystemStatus({ ok: true, text: "System settings saved. They apply immediately." });
    } catch (err) {
      setSystemStatus({ ok: false, text: err.message });
    } finally {
      setSaving("");
    }
  }

  async function changePassword(e) {
    e.preventDefault();
    if (newPassword !== confirmPassword) {
      setPasswordStatus({ ok: false, text: "The new passwords do not match." });
      return;
    }
    setSaving("password");
    try {
      await securityApi.changeMyPassword(currentPassword, newPassword);
      setPasswordStatus({ ok: true, text: "Password changed. Use the new one next time you sign in." });
      setCurrentPassword("");
      setNewPassword("");
      setConfirmPassword("");
    } catch (err) {
      setPasswordStatus({ ok: false, text: err.message });
    } finally {
      setSaving("");
    }
  }

  if (loadError) {
    return (
      <div className="security-page">
        <div className="error-message">{loadError}</div>
      </div>
    );
  }

  if (!data || !prefs || !system) {
    return (
      <div className="security-page">
        <p className="empty-state">Loading settings...</p>
      </div>
    );
  }

  const profile = data.profile;
  const setPref = (key) => (value) => setPrefs((p) => ({ ...p, [key]: value }));
  const setSys = (key) => (value) => setSystem((s) => ({ ...s, [key]: value }));
  const passwordOk = PASSWORD_RULES.every(([, test]) => test(newPassword));

  return (
    <div className="security-page">
      <div className="page-heading">
        <div>
          <p className="eyebrow">CONFIGURATION</p>
          <h1>Settings &amp; Configuration</h1>
          <p>
            Your profile, password and notification preferences.
            {isAdmin
              ? " As an Admin you can also change system-wide settings."
              : " System-wide settings are shown read-only."}
          </p>
        </div>
      </div>

      <div className="set-grid">
        <Section title="Profile" description="How you appear in incidents, assignments and the audit trail.">
          <form onSubmit={saveProfile} className="set-form">
            <label>
              Display name
              <input
                value={name}
                maxLength={80}
                onChange={(e) => setName(e.target.value)}
              />
            </label>
            <dl className="set-facts">
              <dt>Email</dt>
              <dd>{profile.email}</dd>
              <dt>Role</dt>
              <dd>{String(profile.role || "").toLowerCase()}</dd>
              <dt>Teams</dt>
              <dd>{profile.teams?.length ? profile.teams.join(", ") : "No team yet"}</dd>
              <dt>Member since</dt>
              <dd>{profile.createdAt ? new Date(profile.createdAt).toLocaleDateString() : "—"}</dd>
            </dl>
            <Status state={profileStatus} />
            <button
              type="submit"
              className="set-primary"
              disabled={saving === "profile" || !name.trim() || name.trim() === profile.name}
            >
              Save name
            </button>
          </form>
        </Section>

        <Section title="Change password" description="You need your current password to set a new one.">
          <form onSubmit={changePassword} className="set-form" autoComplete="off">
            <label>
              Current password
              <input
                type="password"
                autoComplete="current-password"
                value={currentPassword}
                onChange={(e) => setCurrentPassword(e.target.value)}
              />
            </label>
            <label>
              New password
              <input
                type="password"
                autoComplete="new-password"
                value={newPassword}
                onChange={(e) => setNewPassword(e.target.value)}
              />
            </label>
            <ul className="set-rules">
              {PASSWORD_RULES.map(([label, test]) => (
                <li key={label} className={test(newPassword) ? "ok" : ""}>
                  {test(newPassword) ? "✓" : "○"} {label}
                </li>
              ))}
            </ul>
            <label>
              Confirm new password
              <input
                type="password"
                autoComplete="new-password"
                value={confirmPassword}
                onChange={(e) => setConfirmPassword(e.target.value)}
              />
            </label>
            <Status state={passwordStatus} />
            <button
              type="submit"
              className="set-primary"
              disabled={saving === "password" || !currentPassword || !passwordOk || !confirmPassword}
            >
              Change password
            </button>
          </form>
        </Section>

        <Section
          title="Notification preferences"
          description="Decide what reaches your bell and the Notification Service."
        >
          <div className="set-form">
            <Toggle
              label="New alerts"
              hint="When the alert engine raises a new alert"
              checked={prefs.notifyAlerts}
              onChange={setPref("notifyAlerts")}
            />
            <Toggle
              label="Incidents"
              hint="New incidents and incidents being resolved"
              checked={prefs.notifyIncidents}
              onChange={setPref("notifyIncidents")}
            />
            <Toggle
              label="Assignments"
              hint="An incident is assigned to you or your team"
              checked={prefs.notifyAssignments}
              onChange={setPref("notifyAssignments")}
            />
            <Toggle
              label="System messages"
              hint="For example new user sign-ups (Admins)"
              checked={prefs.notifySystem}
              onChange={setPref("notifySystem")}
            />
            <label>
              Minimum severity for alerts and incidents
              <select
                value={prefs.minSeverity}
                onChange={(e) => setPref("minSeverity")(e.target.value)}
              >
                {Object.entries(SEVERITY_LABELS).map(([value, label]) => (
                  <option key={value} value={value}>{label}</option>
                ))}
              </select>
            </label>
            <label>
              Start page after sign-in
              <select
                value={prefs.landingModule}
                onChange={(e) => setPref("landingModule")(e.target.value)}
              >
                {(data.landingModules || []).map((m) => (
                  <option key={m} value={m}>{m}</option>
                ))}
              </select>
            </label>
            <Status state={prefStatus} />
            <button
              type="button"
              className="set-primary"
              disabled={saving === "prefs"}
              onClick={savePreferences}
            >
              Save preferences
            </button>
          </div>
        </Section>

        <Section
          title="System settings"
          description={isAdmin ? "Apply to everyone in the organisation." : "Only Admins can change these."}
        >
          <div className="set-form">
            <label>
              Open an incident automatically for alerts of
              <select
                value={system.autoIncidentMinSeverity}
                disabled={!isAdmin}
                onChange={(e) => setSys("autoIncidentMinSeverity")(e.target.value)}
              >
                <option value="MEDIUM">Medium and above</option>
                <option value="HIGH">High and Critical (default)</option>
                <option value="CRITICAL">Critical only</option>
                <option value="OFF">Never (analysts escalate by hand)</option>
              </select>
            </label>
            <Toggle
              label="Allow self sign-up"
              hint="Show “Create account” on the sign-in page. New users start as Viewer."
              checked={system.allowSelfRegistration}
              disabled={!isAdmin}
              onChange={setSys("allowSelfRegistration")}
            />
            <label>
              Delete read notifications after (days)
              <input
                type="number"
                min={1}
                max={365}
                value={system.notificationRetentionDays}
                disabled={!isAdmin}
                onChange={(e) => setSys("notificationRetentionDays")(e.target.value)}
              />
            </label>
            {system.lastUpdatedBy && (
              <p className="set-meta">
                Last changed by {system.lastUpdatedBy}
                {system.lastUpdatedAt ? ` on ${new Date(system.lastUpdatedAt).toLocaleString()}` : ""}
              </p>
            )}
            <Status state={systemStatus} />
            {isAdmin && (
              <button
                type="button"
                className="set-primary"
                disabled={saving === "system"}
                onClick={saveSystem}
              >
                Save system settings
              </button>
            )}
          </div>
        </Section>
      </div>
    </div>
  );
}
