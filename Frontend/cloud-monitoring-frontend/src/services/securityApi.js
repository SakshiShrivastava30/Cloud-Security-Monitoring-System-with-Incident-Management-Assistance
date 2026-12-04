
const API_BASE_URL =
  import.meta.env.VITE_API_BASE_URL || "http://localhost:8080";

function getToken() {
  const token =
    sessionStorage.getItem("token") ||
    sessionStorage.getItem("jwtToken") ||
    localStorage.getItem("token") ||
    "";

  // Prevent Bearer Bearer <token>
  return token.replace(/^Bearer\s+/i, "").trim();
}

async function apiRequest(endpoint, options = {}) {
  const token = getToken();

  const headers = {
    ...options.headers,
    ...(token ? { Authorization: `Bearer ${token}` } : {}),
  };

  // Only add JSON content type when a body is being sent,
  // or when the caller has explicitly provided it.
  if (options.body !== undefined && !headers["Content-Type"]) {
    headers["Content-Type"] = "application/json";
  }

  const response = await fetch(`${API_BASE_URL}${endpoint}`, {
    ...options,
    headers,
  });

  const text = await response.text();
  let data = {};

  try {
    data = text ? JSON.parse(text) : {};
  } catch {
    data = { message: text };
  }

  if (!response.ok) {
    const message =
      data.error ||
      data.message ||
      `Request failed with status ${response.status}`;

    throw new Error(
      response.status === 401
        ? "401 Unauthorized: Your login token is missing, expired, or invalid. Please log in again."
        : response.status === 403
        ? "403 Forbidden: You do not have permission to access this resource."
        : message
    );
  }

  return data;
}

export const securityApi = {
  // ALERTS
  getAlerts: (status = "") =>
    apiRequest(
      `/api/alerts?page=0&size=100${
        status ? `&status=${encodeURIComponent(status)}` : ""
      }`,
      { method: "GET" }
    ),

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

  // ASSET INVENTORY
  getAssets: () =>
    apiRequest("/api/assets", {
      method: "GET",
    }),

  // MANAGEMENT USERS
  getManagementUsers: () =>
    apiRequest("/api/management/users", {
      method: "GET",
    }),

  // MANAGEMENT TEAMS
  getManagementTeams: () =>
    apiRequest("/api/management/teams", {
      method: "GET",
    }),

  // INCIDENT MANAGEMENT
  getIncidents: (status = "") =>
    apiRequest(
      `/api/incidents?page=0&size=100${
        status ? `&status=${encodeURIComponent(status)}` : ""
      }`,
      { method: "GET" }
    ),

  getIncidentById: (id) =>
    apiRequest(`/api/incidents/${id}`, {
      method: "GET",
    }),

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

  assignIncidentTeam: (id, teamId) =>
    apiRequest(`/api/incidents/${id}/team`, {
      method: "PATCH",
      body: JSON.stringify({
        teamId: Number(teamId),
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

  getIncidentActivities: (id) =>
    apiRequest(`/api/incidents/${id}/activities`, {
      method: "GET",
    }),

  deleteIncident: (id) =>
    apiRequest(`/api/incidents/${id}`, {
      method: "DELETE",
    }),

  // MONITORING EVENTS
  getMonitoringEvents: (page = 0, size = 50, options = {}) =>
    apiRequest(
      `/api/monitor/events?page=${page}&size=${size}`,
      {
        method: "GET",
        ...options,
      }
    ),
};
