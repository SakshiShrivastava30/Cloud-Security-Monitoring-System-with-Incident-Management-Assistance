import { useState } from "react";

import {
  UserManagement,
  TeamManagement
} from "./pages/Management";

import LogManagement from "./pages/LogManagement";

import VulnerabilityScanner from "./pages/VulnerabilityScanner";

function App() {
  const [currentPage, setCurrentPage] = useState("users");

  return (
    <div style={{ display: "flex", minHeight: "100vh" }}>

      {/* Sidebar */}
      <aside
        style={{
          width: "230px",
          minHeight: "100vh",
          backgroundColor: "#111827",
          color: "white",
          padding: "24px 16px",
          boxSizing: "border-box",
          flexShrink: 0
        }}
      >

        <h2 style={{ fontSize: "19px", marginBottom: "32px" }}>
          Cloud Security
        </h2>

        {/* User and Team Management */}
        <button
          onClick={() => setCurrentPage("users")}
          style={sidebarStyle(
            currentPage === "users" || currentPage === "teams"
          )}
        >
          👥 User & Team Management
        </button>

        {/* Log Management */}
        <button
          onClick={() => setCurrentPage("logs")}
          style={sidebarStyle(currentPage === "logs")}
        >
          📋 Log Management
        </button>

        {/* Vulnerability Scanner */}
        <button
          onClick={() => setCurrentPage("vulnerabilities")}
          style={sidebarStyle(currentPage === "vulnerabilities")}
        >
          🛡️ Vulnerability Scanner
        </button>

      </aside>

      {/* Main Content */}
      <main
        style={{
          flex: 1,
          minWidth: 0,
          backgroundColor: "#f3f4f6"
        }}
      >

        {/* User and Team Tabs */}
        {(currentPage === "users" || currentPage === "teams") && (

          <div
            style={{
              display: "flex",
              gap: "15px",
              padding: "20px 32px 0",
              flexWrap: "wrap"
            }}
          >

            <button
              onClick={() => setCurrentPage("users")}
              style={tabStyle(currentPage === "users")}
            >
              👤 User Management
            </button>

            <button
              onClick={() => setCurrentPage("teams")}
              style={tabStyle(currentPage === "teams")}
            >
              👥 Team Management
            </button>

          </div>

        )}

        {/* Display Selected Module */}

        {currentPage === "users" && <UserManagement />}

        {currentPage === "teams" && <TeamManagement />}

        {currentPage === "logs" && <LogManagement />}

        {currentPage === "vulnerabilities" && (
          <VulnerabilityScanner />
        )}

      </main>

    </div>
  );
}

/* Sidebar Button Styling */
const sidebarStyle = (active) => ({
  width: "100%",
  padding: "12px",
  textAlign: "left",
  border: "none",
  borderRadius: "6px",
  backgroundColor: active ? "#2563eb" : "transparent",
  color: "white",
  fontSize: "14px",
  cursor: "pointer",
  marginBottom: "12px"
});

/* Tab Button Styling */
const tabStyle = (active) => ({
  padding: "12px 20px",
  border: "none",
  borderRadius: "7px",
  backgroundColor: active ? "#2563eb" : "#e5e7eb",
  color: active ? "white" : "#374151",
  cursor: "pointer",
  fontSize: "14px",
  fontWeight: "600"
});

export default App;