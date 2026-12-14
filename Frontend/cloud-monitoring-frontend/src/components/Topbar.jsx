
import { useEffect, useRef, useState } from "react";
import NotificationBell from "./NotificationBell";

const searchableModules = [
  { name: "Dashboard / Overview", keywords: ["dashboard", "overview", "home"] },
  { name: "Asset Inventory", keywords: ["asset", "inventory", "devices", "cloud resources"] },
  { name: "Alert Engine", keywords: ["alert", "alerts", "rules", "detection"] },
  { name: "Incident Management", keywords: ["incident", "response", "investigation"] },
  { name: "Honeypot Monitoring", keywords: ["honeypot", "trap", "attacker"] },
  { name: "Vulnerability Scanner", keywords: ["vulnerability", "scan", "cve", "weakness"] },
  { name: "System Activity Monitoring", keywords: ["system", "activity", "monitoring", "events"] },
  { name: "Log Management (SIEM)", keywords: ["log", "logs", "siem"] },
  { name: "Playbook Automation", keywords: ["playbook", "automation", "remediation"] },
  { name: "Compliance Manager", keywords: ["compliance", "cis", "iso"] },
  { name: "Audit Trail", keywords: ["audit", "trail", "history"] },
  { name: "Report Generator", keywords: ["report", "export", "pdf"] },
  { name: "Risk Scoring Engine", keywords: ["risk", "score", "scoring", "exposure"] },
  { name: "Knowledge Base", keywords: ["knowledge", "kb", "mitre", "guide", "threat", "response"] },
  { name: "Notification Service", keywords: ["notification", "notifications", "bell", "inbox"] },
  { name: "Settings & Configuration", keywords: ["settings", "configuration", "profile", "password", "preferences"] },
  { name: "User & Team Management", keywords: ["user", "team", "admin", "management"], adminOnly: true },
];

export default function Topbar({
  userName,
  role,
  search,
  setSearch,
  onOpenModule,
}) {
  const [showResults, setShowResults] = useState(false);
  const searchRef = useRef(null);

  const results = searchableModules.filter((module) => {
    const query = search.trim().toLowerCase();

    if (!query) return false;
    if (module.adminOnly && role?.toLowerCase() !== "admin") return false;

    return (
      module.name.toLowerCase().includes(query) ||
      module.keywords.some((keyword) =>
        keyword.toLowerCase().includes(query)
      )
    );
  });

  const openModule = (moduleName) => {
    onOpenModule(moduleName);
    setSearch("");
    setShowResults(false);
  };

  useEffect(() => {
    const handleKeyboard = (event) => {
      if (
        (event.ctrlKey || event.metaKey) &&
        event.key.toLowerCase() === "k"
      ) {
        event.preventDefault();
        searchRef.current?.focus();
        setShowResults(true);
      }

      if (event.key === "Escape") {
        setShowResults(false);
      }
    };

    window.addEventListener("keydown", handleKeyboard);

    return () => {
      window.removeEventListener("keydown", handleKeyboard);
    };
  }, []);

  const handleAdminClick = () => {
    openModule("Settings & Configuration");
  };

  return (
    <header className="cm-topbar">
      {/* BRAND */}
      <div className="cm-brand">
        <div className="cm-brand-icon">☁</div>

        <div>
          <h2>
            Cloud<span>Monitor</span>
          </h2>
          <small>Cloud Security Monitoring System</small>
        </div>
      </div>

      {/* SEARCH */}
      <div className="cm-search-container">
        <label className="cm-search">
          <span>⌕</span>

          <input
            ref={searchRef}
            type="search"
            value={search}
            onChange={(event) => {
              setSearch(event.target.value);
              setShowResults(true);
            }}
            onFocus={() => setShowResults(true)}
            placeholder="Search modules..."
          />

          <kbd>Ctrl + K</kbd>
        </label>

        {showResults && search.trim() && (
          <div className="cm-search-results">
            {results.length > 0 ? (
              results.map((module) => (
                <button
                  type="button"
                  key={module.name}
                  onClick={() => openModule(module.name)}
                >
                  <span>◈</span>
                  <span>{module.name}</span>
                </button>
              ))
            ) : (
              <div className="cm-search-empty">
                No modules found
              </div>
            )}
          </div>
        )}
      </div>

      {/* TOP ACTIONS */}
      <div className="cm-top-actions">
        <NotificationBell onOpenModule={onOpenModule} />

        {/* ADMIN PROFILE - CLICKABLE */}
        <div
          className="cm-user"
          onClick={handleAdminClick}
          style={{ cursor: "pointer" }}
          title="Open your settings"
        >
          <div
            className="cm-avatar"
            style={{ borderRadius: "50%" }}
          >
            {(userName || "?").charAt(0).toUpperCase()}
          </div>

          <div>
            <b>{userName || "User"}</b>
            <br />
            <span style={{ color: "#b6cce5" }}>
              {role?.toUpperCase()}
            </span>
          </div>
        </div>
      </div>
    </header>
  );
}
