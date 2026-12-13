
import { useEffect, useState } from "react";
import { securityApi } from "../services/securityApi";
import { NOTIFICATIONS_CHANGED } from "../services/notificationEvents";

const modules = [
  ["♟", "User & Team Management", "blue"],
  ["⚠", "Incident Management", "red"],
  ["⚡", "Alert Engine", "cyan"],
  ["◈", "Honeypot Monitoring", "red"],
  ["⬡", "Vulnerability Scanner", "red"],
  ["▣", "Asset Inventory", "orange"],
  ["◉", "System Activity Monitoring", "cyan"],
  ["▤", "Log Management (SIEM)", "purple"],
  ["▧", "Playbook Automation", "cyan"],
  ["⬡", "Compliance Manager", "cyan"],
  ["▦", "Audit Trail", "purple"],
  ["▤", "Report Generator", "purple"],
  ["✉", "Notification Service", "cyan"],
  ["▤", "Risk Scoring Engine", "orange", true],
  ["⬡", "Knowledge Base", "red", true],
  ["⚙", "Settings & Configuration", "purple"],
  ["◈", "Incident Assistance", "cyan", true],
];

function Sidebar({
  activeModule,
  onModuleChange,
  onLogout,
  role,
}) {
  const [alertCount, setAlertCount] = useState(0);
  const [incidentCount, setIncidentCount] = useState(0);
  const [unreadCount, setUnreadCount] = useState(0);

  useEffect(() => {
    let mounted = true;

    async function loadCounts() {
      try {
        // Badges show OPEN items only (before: every alert ever, incl. resolved)
        const [summary, unread] = await Promise.all([
          securityApi.getDashboardSummary(24),
          securityApi.getUnreadNotificationCount().catch(() => null),
        ]);

        if (mounted) {
          setAlertCount(summary?.alerts?.open ?? 0);
          setIncidentCount(summary?.incidents?.open ?? 0);
          setUnreadCount(unread?.total ?? 0);
        }
      } catch (error) {
        console.error(
          "Unable to fetch sidebar counts:",
          error
        );
      }
    }

    loadCounts();

    const interval = setInterval(loadCounts, 30000);
    window.addEventListener(NOTIFICATIONS_CHANGED, loadCounts);

    return () => {
      mounted = false;
      clearInterval(interval);
      window.removeEventListener(NOTIFICATIONS_CHANGED, loadCounts);
    };
  }, []);

  const openModule = (name) => {
    onModuleChange(name);
    window.scrollTo({
      top: 0,
      behavior: "smooth",
    });
  };

  const visibleModules = modules.filter(
    ([, name]) =>
      name !== "User & Team Management" ||
      role === "Admin"
  );

  return (
    <aside className="cm-sidebar">
      <div className="cm-sidebar-menu">
        <button
          type="button"
          className={`cm-nav ${
            activeModule === "Dashboard / Overview"
              ? "active"
              : ""
          }`}
          onClick={() =>
            openModule("Dashboard / Overview")
          }
        >
          <span className="cm-nav-icon">⌂</span>
          <span className="cm-nav-name">
            Dashboard Overview
          </span>
        </button>

        {visibleModules.map(([icon, name, color, soon]) => (
          <button
            type="button"
            key={name}
            className={`cm-nav ${
              activeModule === name ? "active" : ""
            }${soon ? " cm-nav-soon" : ""}`}
            title={soon ? "Coming soon" : name}
            onClick={() => openModule(name)}
          >
            <span
              className="cm-nav-icon"
              style={{
                color:
                  color === "red"
                    ? "#ff5d66"
                    : color === "orange"
                    ? "#ffb64d"
                    : color === "purple"
                    ? "#ba8bff"
                    : color === "cyan"
                    ? "#46d8f4"
                    : "#60a5fa",
              }}
            >
              {icon}
            </span>

            <span className="cm-nav-name">
              {name}
            </span>

            {soon && (
              <span className="cm-soon-tag">Soon</span>
            )}

            {name === "Incident Management" &&
              incidentCount > 0 && (
                <span className="cm-nav-count">
                  {incidentCount}
                </span>
              )}

            {name === "Notification Service" &&
              unreadCount > 0 && (
                <span className="cm-nav-count">
                  {unreadCount}
                </span>
              )}

            {name === "Alert Engine" &&
              alertCount > 0 && (
                <span className="cm-nav-count">
                  {alertCount}
                </span>
              )}
          </button>
        ))}
      </div>

      <div className="cm-sidebar-foot">
        🛡️ &nbsp; Secure Clouds
        <br />
        &nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;Safer Tomorrows
      </div>

      <button
        className="cm-nav cm-logout-nav"
        type="button"
        onClick={onLogout}
        title="Sign out of CloudMonitor"
      >
        <span className="cm-nav-icon">⇥</span>
        <span className="cm-nav-name">
          Logout
        </span>
      </button>
    </aside>
  );
}

export default Sidebar;
