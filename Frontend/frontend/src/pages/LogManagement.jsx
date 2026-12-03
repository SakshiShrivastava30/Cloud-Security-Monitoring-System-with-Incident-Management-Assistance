import React, { useState } from "react";
import "./LogManagement.css";

const initialLogs = [
  {
    id: 1,
    timestamp: "2026-12-03 10:30:15",
    source: "Authentication",
    event: "User Login",
    severity: "Info",
    description: "User successfully logged into the system."
  },
  {
    id: 2,
    timestamp: "2026-12-03 10:35:20",
    source: "Firewall",
    event: "Access Denied",
    severity: "Warning",
    description: "Unauthorized access attempt detected."
  },
  {
    id: 3,
    timestamp: "2026-12-03 10:40:10",
    source: "Network",
    event: "Suspicious Traffic",
    severity: "Critical",
    description: "Unusual network activity detected."
  },
  {
    id: 4,
    timestamp: "2026-12-03 10:45:30",
    source: "System",
    event: "Service Started",
    severity: "Info",
    description: "Monitoring service started successfully."
  }
];

function LogManagement() {
  const [logs, setLogs] = useState(initialLogs);
  const [search, setSearch] = useState("");
  const [severity, setSeverity] = useState("All");
  const [date, setDate] = useState("");
  const [sortOrder, setSortOrder] = useState("newest");
  const [selectedLog, setSelectedLog] = useState(null);
  const [lastRefreshed, setLastRefreshed] = useState(new Date());

  // Refresh logs
  const refreshLogs = () => {
    setLogs([...initialLogs]);
    setSearch("");
    setSeverity("All");
    setDate("");
    setSortOrder("newest");
    setLastRefreshed(new Date());
  };

  // Clear filters
  const clearFilters = () => {
    setSearch("");
    setSeverity("All");
    setDate("");
    setSortOrder("newest");
  };

  // Filter and sort logs
  const filteredLogs = logs
    .filter((log) => {
      const matchesSearch =
        log.event.toLowerCase().includes(search.toLowerCase()) ||
        log.source.toLowerCase().includes(search.toLowerCase()) ||
        log.description.toLowerCase().includes(search.toLowerCase());

      const matchesSeverity =
        severity === "All" || log.severity === severity;

      const matchesDate =
        date === "" || log.timestamp.slice(0, 10) === date;

      return matchesSearch && matchesSeverity && matchesDate;
    })
    .sort((a, b) => {
      return sortOrder === "newest"
        ? new Date(b.timestamp) - new Date(a.timestamp)
        : new Date(a.timestamp) - new Date(b.timestamp);
    });

  // Export CSV
  const exportCSV = () => {
    if (filteredLogs.length === 0) {
      alert("No logs available to export.");
      return;
    }

    const headers = [
      "ID",
      "Timestamp",
      "Source",
      "Event",
      "Severity",
      "Description"
    ];

    const rows = filteredLogs.map((log) =>
      [
        log.id,
        log.timestamp,
        log.source,
        log.event,
        log.severity,
        log.description
      ]
        .map((value) => `"${String(value).replace(/"/g, '""')}"`)
        .join(",")
    );

    const csvContent = [headers.join(","), ...rows].join("\n");

    const blob = new Blob([csvContent], {
      type: "text/csv;charset=utf-8;"
    });

    const url = URL.createObjectURL(blob);
    const link = document.createElement("a");

    link.href = url;
    link.download = "security-logs.csv";
    link.click();

    URL.revokeObjectURL(url);
  };

  return (
    <div className="log-page">

      {/* Header */}
      <div className="log-header">
        <div>
          <h1>Log Management</h1>
          <p>
            Monitor and manage system activities and security events.
          </p>
        </div>

        <span className="log-badge">
          Monitoring Demo
        </span>
      </div>

      {/* Statistics */}
      <div className="log-stats">

        <div className="log-card">
          <h3>Total Logs</h3>
          <h2>{logs.length}</h2>
        </div>

        <div className="log-card">
          <h3>Info</h3>
          <h2>
            {logs.filter((log) => log.severity === "Info").length}
          </h2>
        </div>

        <div className="log-card">
          <h3>Warnings</h3>
          <h2>
            {logs.filter((log) => log.severity === "Warning").length}
          </h2>
        </div>

        <div className="log-card">
          <h3>Critical</h3>
          <h2>
            {logs.filter((log) => log.severity === "Critical").length}
          </h2>
        </div>

      </div>

      {/* Log Panel */}
      <div className="log-panel">

        <div className="log-panel-header">
          <h2>System Activity Logs</h2>

          <div className="log-actions">
            <button
              className="refresh-btn"
              onClick={refreshLogs}
            >
              ↻ Refresh
            </button>

            <button
              className="export-btn"
              onClick={exportCSV}
            >
              ↓ Export CSV
            </button>
          </div>
        </div>

        {/* Filters */}
        <div className="log-toolbar">

          <input
            type="text"
            placeholder="Search event, source or description..."
            value={search}
            onChange={(e) => setSearch(e.target.value)}
          />

          <select
            value={severity}
            onChange={(e) => setSeverity(e.target.value)}
          >
            <option value="All">All Severities</option>
            <option value="Info">Info</option>
            <option value="Warning">Warning</option>
            <option value="Critical">Critical</option>
          </select>

          <input
            type="date"
            value={date}
            onChange={(e) => setDate(e.target.value)}
            title="Filter by date"
          />

          <select
            value={sortOrder}
            onChange={(e) => setSortOrder(e.target.value)}
          >
            <option value="newest">Newest First</option>
            <option value="oldest">Oldest First</option>
          </select>

          <button
            className="clear-btn"
            onClick={clearFilters}
          >
            Clear Filters
          </button>

        </div>

        {/* Last Refreshed */}
        <p className="refresh-time">
          Last refreshed: {lastRefreshed.toLocaleTimeString()}
        </p>

        {/* Table */}
        <div className="log-table-wrapper">

          <table className="log-table">

            <thead>
              <tr>
                <th>ID</th>
                <th>Timestamp</th>
                <th>Source</th>
                <th>Event</th>
                <th>Severity</th>
                <th>Description</th>
                <th>Action</th>
              </tr>
            </thead>

            <tbody>

              {filteredLogs.length > 0 ? (

                filteredLogs.map((log) => (

                  <tr key={log.id}>

                    <td>{log.id}</td>
                    <td>{log.timestamp}</td>
                    <td>{log.source}</td>
                    <td>{log.event}</td>

                    <td>
                      <span
                        className={`severity ${log.severity.toLowerCase()}`}
                      >
                        {log.severity}
                      </span>
                    </td>

                    <td>{log.description}</td>

                    <td>
                      <button
                        className="view-btn"
                        onClick={() => setSelectedLog(log)}
                      >
                        View
                      </button>
                    </td>

                  </tr>

                ))

              ) : (

                <tr>
                  <td colSpan="7" className="no-logs">
                    No logs found.
                  </td>
                </tr>

              )}

            </tbody>

          </table>

        </div>

        <p className="log-count">
          Showing {filteredLogs.length} of {logs.length} logs
        </p>

      </div>

      {/* Log Details Modal */}
      {selectedLog && (

        <div
          className="modal-overlay"
          onClick={() => setSelectedLog(null)}
        >

          <div
            className="log-modal"
            onClick={(e) => e.stopPropagation()}
          >

            <div className="modal-header">
              <h2>Log Details</h2>

              <button
                className="close-btn"
                onClick={() => setSelectedLog(null)}
              >
                ×
              </button>
            </div>

            <div className="modal-content">

              <p><strong>Log ID:</strong> {selectedLog.id}</p>

              <p>
                <strong>Timestamp:</strong> {selectedLog.timestamp}
              </p>

              <p>
                <strong>Source:</strong> {selectedLog.source}
              </p>

              <p>
                <strong>Event:</strong> {selectedLog.event}
              </p>

              <p>
                <strong>Severity:</strong>{" "}
                <span className={`severity ${selectedLog.severity.toLowerCase()}`}>
                  {selectedLog.severity}
                </span>
              </p>

              <p>
                <strong>Description:</strong> {selectedLog.description}
              </p>

            </div>

            <button
              className="modal-close-btn"
              onClick={() => setSelectedLog(null)}
            >
              Close
            </button>

          </div>

        </div>

      )}

    </div>
  );
}

export default LogManagement;