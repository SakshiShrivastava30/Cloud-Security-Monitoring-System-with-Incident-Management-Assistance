
const API_BASE_URL =
  import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080";

function getToken() {
  return (
    sessionStorage.getItem("token") ||
    sessionStorage.getItem("jwtToken") ||
    localStorage.getItem("token") ||
    ""
  );
}

async function apiRequest(endpoint, options = {}) {
  const token = getToken();

  const response = await fetch(`${API_BASE_URL}${endpoint}`, {
    ...options,
    headers: {
      "Content-Type": "application/json",
      ...(token ? { Authorization: `Bearer ${token}` } : {}),
      ...options.headers,
    },
  });

  const text = await response.text();
  let data = {};

  try {
    data = text ? JSON.parse(text) : {};
  } catch {
    data = { message: text };
  }

  if (!response.ok) {
    throw new Error(
      data.error || data.message || `HTTP ${response.status}`
    );
  }

  return data;
}

function query(params) {
  const parts = Object.entries(params)
    .filter(([, v]) => v !== undefined && v !== null && v !== "")
    .map(([k, v]) => `${k}=${encodeURIComponent(v)}`);
  return parts.length ? `?${parts.join("&")}` : "";
}

export const securityApi = {
  // RISK SCORING ENGINE
  getRiskOverview: () => apiRequest("/api/risk-score"),

  getAssetRisk: (assetId, days = 7) =>
    apiRequest(`/api/risk-score/${encodeURIComponent(assetId)}${query({ days })}`),

  recalculateRisk: () =>
    apiRequest("/api/risk-score/recalculate", { method: "POST" }),

  // KNOWLEDGE BASE
  getKnowledgeBase: () => apiRequest("/api/knowledge-base"),

  getKnowledgeForAlert: (alertId) => apiRequest(`/api/knowledge-base/alert/${alertId}`),

  getKnowledgeForRule: (ruleCode) =>
    apiRequest(`/api/knowledge-base/rule/${encodeURIComponent(ruleCode)}`),

  createKnowledgeEntry: (entry) =>
    apiRequest("/api/knowledge-base", { method: "POST", body: JSON.stringify(entry) }),

  updateKnowledgeEntry: (id, entry) =>
    apiRequest(`/api/knowledge-base/${id}`, { method: "PUT", body: JSON.stringify(entry) }),

  deleteKnowledgeEntry: (id) =>
    apiRequest(`/api/knowledge-base/${id}`, { method: "DELETE" }),

  // NOTIFICATION SERVICE (always the signed-in user's own notifications)
  getNotifications: (page = 0, size = 20, filters = {}) =>
    apiRequest(`/api/notifications${query({ page, size, ...filters })}`),

  getUnreadNotificationCount: () => apiRequest("/api/notifications/unread-count"),

  markNotificationRead: (id) =>
    apiRequest(`/api/notifications/${id}/read`, { method: "POST" }),

  markAllNotificationsRead: () =>
    apiRequest("/api/notifications/read-all", { method: "POST" }),

  deleteNotification: (id) =>
    apiRequest(`/api/notifications/${id}`, { method: "DELETE" }),

  clearReadNotifications: () =>
    apiRequest("/api/notifications/read", { method: "DELETE" }),

  sendTestNotification: () =>
    apiRequest("/api/notifications/test", { method: "POST" }),

  // SETTINGS & CONFIGURATION
  getMySettings: () => apiRequest("/api/settings/me"),

  updateMyPreferences: (prefs) =>
    apiRequest("/api/settings/me/preferences", {
      method: "PUT",
      body: JSON.stringify(prefs),
    }),

  updateMyProfile: (name) =>
    apiRequest("/api/settings/me/profile", {
      method: "PUT",
      body: JSON.stringify({ name }),
    }),

  changeMyPassword: (currentPassword, newPassword) =>
    apiRequest("/api/settings/me/password", {
      method: "POST",
      body: JSON.stringify({ currentPassword, newPassword }),
    }),

  getSystemSettings: () => apiRequest("/api/settings/system"),

  updateSystemSettings: (settings) =>
    apiRequest("/api/settings/system", {
      method: "PUT",
      body: JSON.stringify(settings),
    }),

  // AUDIT TRAIL
  getAuditLogs: (page = 0, size = 50, filters = {}) =>
    apiRequest(`/api/audit${query({ page, size, ...filters })}`),

  getAuditStats: () => apiRequest("/api/audit/stats"),

  // Returns the CSV text (non-JSON responses come back as { message })
  exportAuditCsv: async (filters = {}) =>
    (await apiRequest(`/api/audit/export${query(filters)}`)).message || "",

  // COMPLIANCE MANAGER
  getCompliance: () => apiRequest("/api/compliance"),

  // REPORT GENERATOR
  generateReport: (type, from, to) =>
    apiRequest(`/api/reports/${type}${query({ from, to })}`),
  
  // ALERTS
  

  getAlerts: (status = "", severity = "") =>
    apiRequest(
      `/api/alerts?page=0&size=100${
        status ? `&status=${status}` : ""
      }${severity ? `&severity=${severity}` : ""}`
    ),

  getAlertStats: () => apiRequest("/api/alerts/stats"),

  acknowledgeAlert: (id) =>
    apiRequest(`/api/alerts/${id}/acknowledge`, {
      method: "PATCH",
    }),

  resolveAlert: (id) =>
    apiRequest(`/api/alerts/${id}/resolve`, {
      method: "PATCH",
    }),

  createIncidentFromAlert: (alertId) =>
    apiRequest(`/api/incidents/from-alert/${alertId}`, {
      method: "POST",
    }),

  
  getAssets: () => apiRequest("/api/assets"),

  getAssignees: () => apiRequest("/api/dashboard/assignees"),

  getTeams: () => apiRequest("/api/dashboard/teams"),

  assignIncidentTeam: (id, teamId) =>
    apiRequest(`/api/incidents/${id}/team`, {
      method: "PATCH",
      body: JSON.stringify({ teamId }),
    }),

  getIncidentActivities: (id) => apiRequest(`/api/incidents/${id}/activities`),

  // PLAYBOOK AUTOMATION

  getPlaybooks: () => apiRequest("/api/playbooks"),

  createPlaybook: (playbook) =>
    apiRequest("/api/playbooks", {
      method: "POST",
      body: JSON.stringify(playbook),
    }),

  updatePlaybook: (id, changes) =>
    apiRequest(`/api/playbooks/${id}`, {
      method: "PUT",
      body: JSON.stringify(changes),
    }),

  deletePlaybook: (id) =>
    apiRequest(`/api/playbooks/${id}`, { method: "DELETE" }),

  getPlaybookActions: (playbookId) =>
    apiRequest(`/api/playbooks/${playbookId}/actions`),

  addPlaybookAction: (playbookId, action) =>
    apiRequest(`/api/playbooks/${playbookId}/actions`, {
      method: "POST",
      body: JSON.stringify(action),
    }),

  updatePlaybookAction: (playbookId, actionId, action) =>
    apiRequest(`/api/playbooks/${playbookId}/actions/${actionId}`, {
      method: "PUT",
      body: JSON.stringify(action),
    }),

  deletePlaybookAction: (playbookId, actionId) =>
    apiRequest(`/api/playbooks/${playbookId}/actions/${actionId}`, {
      method: "DELETE",
    }),

  // Vulnerability Scanner "Start scan" and per-asset USB history
  requestScan: () =>
    apiRequest("/api/monitor/assets/scan-request", { method: "POST" }),

  getAssetDevices: (assetId) =>
    apiRequest(`/api/monitor/assets/${encodeURIComponent(assetId)}/devices`),

  executePlaybook: (playbookId, incidentId) =>
    apiRequest(
      `/api/playbooks/${playbookId}/execute${
        incidentId ? `?incidentId=${incidentId}` : ""
      }`,
      { method: "POST" }
    ),

  getPlaybookExecutions: (playbookId) =>
    apiRequest(`/api/playbooks/${playbookId}/executions`),

  getExecutionActions: (executionId) =>
    apiRequest(`/api/playbooks/executions/${executionId}/actions`),

  // INCIDENT MANAGEMENT
  

  getIncidents: (status = "") =>
    apiRequest(
      `/api/incidents?page=0&size=100${
        status ? `&status=${status}` : ""
      }`
    ),

  createIncident: (incident) =>
    apiRequest("/api/incidents", {
      method: "POST",
      body: JSON.stringify(incident),
    }),

  assignIncident: (id, assignedToUserId) =>
    apiRequest(`/api/incidents/${id}/assign`, {
      method: "PATCH",
      body: JSON.stringify({
        assignedToUserId: Number(assignedToUserId),
      }),
    }),

  updateIncidentStatus: (id, status) =>
    apiRequest(`/api/incidents/${id}/status`, {
      method: "PATCH",
      body: JSON.stringify({ status }),
    }),

  resolveIncident: (id, resolutionNotes) =>
    apiRequest(`/api/incidents/${id}/resolve`, {
      method: "PATCH",
      body: JSON.stringify({ resolutionNotes }),
    }),

  
  // DASHBOARD (real counts from PostgreSQL)

  getDashboardSummary: (hours = 24, options = {}) =>
    apiRequest(`/api/dashboard/summary?hours=${hours}`, {
      method: "GET",
      ...options,
    }),


  // HONEYPOT / MONITORING EVENTS
  

  // filters: { search, category, severity } -- applied by the backend
  // across the whole database, not just the current page.
  getMonitoringEvents: (page = 0, size = 50, options = {}, filters = {}) =>
    apiRequest(
      `/api/monitor/events?page=${page}&size=${size}${
        filters.search ? `&q=${encodeURIComponent(filters.search)}` : ""
      }${
        filters.category && filters.category !== "ALL"
          ? `&category=${encodeURIComponent(filters.category)}`
          : ""
      }${
        filters.severity && filters.severity !== "ALL"
          ? `&severity=${encodeURIComponent(filters.severity)}`
          : ""
      }${filters.notable ? "&notable=true" : ""}${
        filters.from ? `&from=${encodeURIComponent(filters.from)}` : ""
      }${filters.to ? `&to=${encodeURIComponent(filters.to)}` : ""}${
        filters.sort ? `&sort=${encodeURIComponent(filters.sort)}` : ""
      }`,
      {
        method: "GET",
        ...options,
      }
    ),
};
