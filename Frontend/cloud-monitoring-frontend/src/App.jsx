
import { useState } from "react";

import AuthPage from "./AuthPage";

import Sidebar from "./components/Sidebar";
import Topbar from "./components/Topbar";

import DashboardStats from "./components/DashboardStats";
import DashboardCharts from "./components/DashboardCharts";
import IncidentSection from "./components/IncidentSection";

import AssetInventoryPage from "./pages/AssetInventoryPage";
import Management from "./pages/Management";
import SystemActivityPage from "./pages/SystemActivityPage";

import AlertsPage from "./pages/AlertsPage";
import IncidentsPage from "./pages/IncidentsPage";
import PlaybooksPage from "./pages/PlaybooksPage";
import LogManagement from "./pages/LogManagement";
import VulnerabilityScanner from "./pages/VulnerabilityScanner";
import HoneypotPage from "./pages/HoneypotPage";
import AuditTrailPage from "./pages/AuditTrailPage";
import ComplianceManagerPage from "./pages/ComplianceManagerPage";
import ReportGeneratorPage from "./pages/ReportGeneratorPage";
import NotificationsPage from "./pages/NotificationsPage";
import SettingsPage from "./pages/SettingsPage";
import RiskScoringPage from "./pages/RiskScoringPage";
import KnowledgeBasePage from "./pages/KnowledgeBasePage";
import { securityApi } from "./services/securityApi";

import "./App.css";


function getUserRole(token) {
  if (!token) return "Viewer";

  try {
    const base64Payload = token
      .split(".")[1]
      .replace(/-/g, "+")
      .replace(/_/g, "/");

    const payload = JSON.parse(atob(base64Payload));

    const tokenRole = String(
      payload.role || "VIEWER"
    )
      .toUpperCase()
      .replace(/^ROLE_/, "");

    if (tokenRole === "ADMIN") return "Admin";
    if (tokenRole === "ANALYST") return "Analyst";

    return "Viewer";
  } catch (error) {
    console.error("Unable to read JWT role:", error);
    return "Viewer";
  }
}

// Display name from the login token ("name" claim), falling back to the email.
function getUserName(token) {
  if (!token) return "";

  try {
    const base64 = token.split(".")[1].replace(/-/g, "+").replace(/_/g, "/");
    const bytes = Uint8Array.from(atob(base64), (c) => c.charCodeAt(0));
    const payload = JSON.parse(new TextDecoder().decode(bytes));
    return payload.name || String(payload.sub || "").split("@")[0];
  } catch {
    return "";
  }
}

function App() {
  const [token, setToken] = useState(() =>
    sessionStorage.getItem("token")
  );

  const [activeModule, setActiveModule] = useState(
    "Dashboard / Overview"
  );

  const [search, setSearch] = useState("");
  const handleAuthenticated = (jwtToken) => {
    if (!jwtToken) {
      console.error("JWT token not received.");
      return;
    }

    sessionStorage.setItem("token", jwtToken);
    setToken(jwtToken);
    setActiveModule("Dashboard / Overview");

    // Open the start page chosen in Settings & Configuration
    securityApi
      .getMySettings()
      .then((me) => {
        const landing = me?.preferences?.landingModule;
        if (landing) setActiveModule(landing);
      })
      .catch(() => {});
  };

  const handleLogout = () => {
    sessionStorage.removeItem("token");
    setToken(null);
    setActiveModule("Dashboard / Overview");
  };

  const handleOpenModule = (moduleName) => {
    setActiveModule(moduleName);
    setSearch("");

    window.scrollTo({
      top: 0,
      behavior: "smooth",
    });
  };

  const handleCreateIncident = () => {
    handleOpenModule("Incident Management");
  };

  const handleGetAssistance = () => {
    handleOpenModule("Incident Management");
  };

  if (!token) {
    return (
      <AuthPage
        onAuthenticated={handleAuthenticated}
      />
    );
  }

  const role = getUserRole(token);

  const implementedModules = [
    "Dashboard / Overview",
    "Asset Inventory",
    "Alert Engine",
    "Incident Management",
    "Playbook Automation",
    "Log Management (SIEM)",
    "Vulnerability Scanner",
    "Honeypot Monitoring",
    "User & Team Management",
    "System Activity Monitoring",
    "Audit Trail",
    "Compliance Manager",
    "Report Generator",
    "Notification Service",
    "Settings & Configuration",
    "Risk Scoring Engine",
    "Knowledge Base",
  ];

  return (
    <div className="cm-app">
      <Topbar
        userName={getUserName(token)}
        search={search}
        setSearch={setSearch}
        role={role}
        onOpenModule={handleOpenModule}
      />

      <div className="cm-body">
        <Sidebar
          activeModule={activeModule}
          onModuleChange={handleOpenModule}
          onLogout={handleLogout}
          role={role}
        />

        <main className="cm-main">

          {/* DASHBOARD */}

          {activeModule === "Dashboard / Overview" && (
            <>
              <DashboardStats
                onOpenModule={handleOpenModule}
              />

              <DashboardCharts
                onOpenModule={handleOpenModule}
              />

              <IncidentSection
                role={role}
                search={search}
                onCreateIncident={handleCreateIncident}
                onOpenModule={handleOpenModule}
                onGetAssistance={handleGetAssistance}
              />
            </>
          )}

          {/* ASSET INVENTORY */}

          {activeModule === "Asset Inventory" && (
            <AssetInventoryPage role={role} />
          )}

          {/* ALERT ENGINE */}

          {activeModule === "Alert Engine" && (
            <AlertsPage role={role} onOpenModule={handleOpenModule} />
          )}

          {/* INCIDENT MANAGEMENT */}

          {activeModule === "Incident Management" && (
            <IncidentsPage role={role} onOpenModule={handleOpenModule} />
          )}

          {/* PLAYBOOK AUTOMATION */}

          {activeModule === "Playbook Automation" && (
            <PlaybooksPage role={role} />
          )}

          {/* LOG MANAGEMENT + VULNERABILITY SCANNER (UI by Prachi, real data) */}

          {activeModule === "Log Management (SIEM)" && <LogManagement />}

          {activeModule === "Vulnerability Scanner" && <VulnerabilityScanner role={role} />}

          {/* HONEYPOT MONITORING */}

          {activeModule === "Honeypot Monitoring" && (
            <HoneypotPage />
          )}

          {/* USER MANAGEMENT */}

          {activeModule === "User & Team Management" &&
            role === "Admin" && (
              <Management />
            )}

          {/* SYSTEM ACTIVITY MONITORING */}

          {activeModule === "System Activity Monitoring" && (
            <SystemActivityPage />
          )}

          {/* GOVERNANCE: AUDIT TRAIL, COMPLIANCE, REPORTS */}

          {activeModule === "Audit Trail" && role !== "Viewer" && (
            <AuditTrailPage />
          )}

          {activeModule === "Audit Trail" && role === "Viewer" && (
            <section className="cm-module-page">
              <h1>Access Restricted</h1>
              <p>The Audit Trail is available to Admins and Analysts.</p>
            </section>
          )}

          {activeModule === "Compliance Manager" && <ComplianceManagerPage />}

          {activeModule === "Report Generator" && (
            <ReportGeneratorPage role={role} />
          )}

          {activeModule === "Notification Service" && (
            <NotificationsPage onOpenModule={handleOpenModule} />
          )}

          {activeModule === "Risk Scoring Engine" && (
            <RiskScoringPage role={role} onOpenModule={handleOpenModule} />
          )}

          {activeModule === "Knowledge Base" && (
            <KnowledgeBasePage role={role} onOpenModule={handleOpenModule} />
          )}

          {activeModule === "Settings & Configuration" && (
            <SettingsPage role={role} />
          )}

          {/* ADMIN RESTRICTION */}

          {activeModule === "User & Team Management" &&
            role !== "Admin" && (
              <section className="cm-module-page">
                <h1>Access Restricted</h1>
                <p>
                  You do not have permission to access
                  User & Team Management.
                </p>
              </section>
            )}

          {/* OTHER MODULES */}

          {!implementedModules.includes(activeModule) && (
            <section className="cm-module-page">
              <h1>{activeModule}</h1>

              <span className="cm-soon-tag">Coming soon</span>
              <p>
                This module is planned for a later release
                and is not available yet.
              </p>
            </section>
          )}

        </main>
      </div>
    </div>
  );
}

export default App;
