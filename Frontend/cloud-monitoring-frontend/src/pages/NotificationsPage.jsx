import { useEffect, useState } from "react";
import { securityApi } from "../services/securityApi";
import {
  NOTIFICATIONS_CHANGED,
  notifyNotificationsChanged,
  timeAgo,
} from "../services/notificationEvents";
import "./SecurityPages.css";
import "./GovernancePages.css";
import "./SettingsPages.css";

// Notification Service: the signed-in user's own notifications about new
// alerts, incidents, assignments and system events. What arrives here is
// controlled per user in Settings & Configuration.

const PAGE_SIZE = 20;

const CATEGORIES = [
  ["", "All"],
  ["ALERT", "Alerts"],
  ["INCIDENT", "Incidents"],
  ["ASSIGNMENT", "Assignments"],
  ["SYSTEM", "System"],
];

const CATEGORY_ICON = {
  ALERT: "⚡",
  INCIDENT: "⚠",
  ASSIGNMENT: "♟",
  SYSTEM: "⚙",
};

export default function NotificationsPage({ onOpenModule }) {
  const [items, setItems] = useState([]);
  const [counts, setCounts] = useState({});
  const [total, setTotal] = useState(0);
  const [page, setPage] = useState(0);
  const [category, setCategory] = useState("");
  const [unreadOnly, setUnreadOnly] = useState(false);
  const [reloadKey, setReloadKey] = useState(0);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");

  useEffect(() => {
    let cancelled = false;
    const timer = setTimeout(async () => {
      try {
        const [data, c] = await Promise.all([
          securityApi.getNotifications(page, PAGE_SIZE, {
            category,
            unreadOnly: unreadOnly ? "true" : "",
          }),
          securityApi.getUnreadNotificationCount(),
        ]);
        if (cancelled) return;
        setItems(data.content || []);
        setTotal(data.totalElements ?? 0);
        setCounts(c || {});
        setError("");
      } catch (err) {
        if (!cancelled) setError(err.message);
      } finally {
        if (!cancelled) setLoading(false);
      }
    }, 0);
    return () => {
      cancelled = true;
      clearTimeout(timer);
    };
  }, [page, category, unreadOnly, reloadKey]);

  // New notifications arrive in the background; refresh every 20 s and
  // whenever the bell marks something read.
  useEffect(() => {
    const reload = () => setReloadKey((k) => k + 1);
    const t = setInterval(reload, 20000);
    window.addEventListener(NOTIFICATIONS_CHANGED, reload);
    return () => {
      clearInterval(t);
      window.removeEventListener(NOTIFICATIONS_CHANGED, reload);
    };
  }, []);

  async function run(action, message) {
    try {
      await action();
      setNotice(message || "");
      setError("");
      notifyNotificationsChanged();
    } catch (err) {
      setError(err.message);
    }
  }

  async function open(item) {
    if (!item.readFlag) {
      await run(() => securityApi.markNotificationRead(item.id));
    }
    if (item.module && onOpenModule) onOpenModule(item.module);
  }

  const totalPages = Math.max(1, Math.ceil(total / PAGE_SIZE));
  const countFor = (key) =>
    key ? counts[key.toLowerCase()] ?? 0 : counts.total ?? 0;

  return (
    <div className="security-page">
      <div className="page-heading">
        <div>
          <p className="eyebrow">COMMUNICATION</p>
          <h1>Notification Service</h1>
          <p>
            Your notifications about new alerts, incidents and assignments.
            Choose what you receive in Settings &amp; Configuration.
          </p>
        </div>
        <div style={{ display: "flex", gap: 10, flexWrap: "wrap" }}>
          <button
            className="refresh-btn"
            onClick={() => run(securityApi.markAllNotificationsRead, "All notifications marked as read.")}
            disabled={!counts.total}
          >
            ✓ Mark all read
          </button>
          <button
            className="refresh-btn"
            onClick={() => run(securityApi.clearReadNotifications, "Read notifications cleared.")}
          >
            🗑 Clear read
          </button>
          <button
            className="refresh-btn"
            onClick={() => run(securityApi.sendTestNotification, "Test notification sent. Check the bell.")}
          >
            ✉ Send test
          </button>
        </div>
      </div>

      <div className="security-stats">
        <div className="security-stat critical">
          <span>Unread</span>
          <strong>{counts.total ?? 0}</strong>
        </div>
        <div className="security-stat high">
          <span>Unread alerts</span>
          <strong>{counts.alert ?? 0}</strong>
        </div>
        <div className="security-stat">
          <span>Unread incidents</span>
          <strong>{counts.incident ?? 0}</strong>
        </div>
        <div className="security-stat">
          <span>Assigned to you</span>
          <strong>{counts.assignment ?? 0}</strong>
        </div>
      </div>

      <div className="table-panel">
        <div className="table-toolbar incident-toolbar">
          <div className="ntf-tabs">
            {CATEGORIES.map(([key, label]) => (
              <button
                key={key || "all"}
                type="button"
                className={category === key ? "active" : ""}
                onClick={() => {
                  setCategory(key);
                  setPage(0);
                }}
              >
                {label}
                {countFor(key) > 0 && <span>{countFor(key)}</span>}
              </button>
            ))}
          </div>
          <label className="ntf-toggle">
            <input
              type="checkbox"
              checked={unreadOnly}
              onChange={(e) => {
                setUnreadOnly(e.target.checked);
                setPage(0);
              }}
            />
            Unread only
          </label>
        </div>

        {error && <div className="error-message">{error}</div>}
        {notice && !error && <div className="set-success">{notice}</div>}

        {loading ? (
          <p className="empty-state">Loading notifications...</p>
        ) : items.length === 0 ? (
          <p className="empty-state">
            {unreadOnly ? "You're all caught up." : "No notifications yet."}
          </p>
        ) : (
          <ul className="ntf-list">
            {items.map((item) => (
              <li key={item.id} className={item.readFlag ? "" : "unread"}>
                <span className={`ntf-icon ${String(item.severity).toLowerCase()}`}>
                  {CATEGORY_ICON[item.category] || "•"}
                </span>
                <button type="button" className="ntf-body" onClick={() => open(item)}>
                  <strong>{item.title}</strong>
                  {item.message && <small>{item.message}</small>}
                  <em>
                    {item.category.charAt(0) + item.category.slice(1).toLowerCase()} ·{" "}
                    {timeAgo(item.createdAt)}
                    {item.module ? ` · open ${item.module}` : ""}
                  </em>
                </button>
                {item.severity !== "INFO" && (
                  <span className={`severity ${String(item.severity).toLowerCase()}`}>
                    {item.severity}
                  </span>
                )}
                <div className="ntf-actions">
                  {!item.readFlag && (
                    <button
                      type="button"
                      className="link-btn"
                      onClick={() => run(() => securityApi.markNotificationRead(item.id))}
                    >
                      Mark read
                    </button>
                  )}
                  <button
                    type="button"
                    className="link-btn"
                    onClick={() => run(() => securityApi.deleteNotification(item.id))}
                    aria-label="Delete notification"
                  >
                    Delete
                  </button>
                </div>
              </li>
            ))}
          </ul>
        )}

        {totalPages > 1 && (
        <div className="gov-pagination">
          <button disabled={page === 0} onClick={() => setPage((p) => p - 1)}>
            ‹ Previous
          </button>
          <span>
            Page {page + 1} of {totalPages}
          </span>
          <button disabled={page + 1 >= totalPages} onClick={() => setPage((p) => p + 1)}>
            Next ›
          </button>
        </div>
        )}
      </div>
    </div>
  );
}
