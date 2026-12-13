import { useEffect, useRef, useState } from "react";
import { securityApi } from "../services/securityApi";
import {
  NOTIFICATIONS_CHANGED,
  notifyNotificationsChanged,
  timeAgo,
} from "../services/notificationEvents";
import "../pages/SettingsPages.css";

// Bell in the top bar: unread count from the Notification Service and a
// short list of the latest notifications.
export default function NotificationBell({ onOpenModule }) {
  const [unread, setUnread] = useState(0);
  const [items, setItems] = useState([]);
  const [open, setOpen] = useState(false);
  const [reloadKey, setReloadKey] = useState(0);
  const wrapRef = useRef(null);

  useEffect(() => {
    let cancelled = false;
    const timer = setTimeout(async () => {
      try {
        const [count, latest] = await Promise.all([
          securityApi.getUnreadNotificationCount(),
          securityApi.getNotifications(0, 6),
        ]);
        if (cancelled) return;
        setUnread(count?.total ?? 0);
        setItems(latest?.content || []);
      } catch {
        // Bell stays as it was; the page itself shows errors.
      }
    }, 0);
    return () => {
      cancelled = true;
      clearTimeout(timer);
    };
  }, [reloadKey]);

  useEffect(() => {
    const reload = () => setReloadKey((k) => k + 1);
    const t = setInterval(reload, 20000);
    window.addEventListener(NOTIFICATIONS_CHANGED, reload);
    return () => {
      clearInterval(t);
      window.removeEventListener(NOTIFICATIONS_CHANGED, reload);
    };
  }, []);

  // Close when clicking anywhere else
  useEffect(() => {
    if (!open) return undefined;
    const onClick = (e) => {
      if (wrapRef.current && !wrapRef.current.contains(e.target)) setOpen(false);
    };
    document.addEventListener("mousedown", onClick);
    return () => document.removeEventListener("mousedown", onClick);
  }, [open]);

  async function openItem(item) {
    setOpen(false);
    try {
      if (!item.readFlag) {
        await securityApi.markNotificationRead(item.id);
        notifyNotificationsChanged();
      }
    } catch {
      // still navigate
    }
    if (item.module) onOpenModule?.(item.module);
  }

  async function markAll() {
    try {
      await securityApi.markAllNotificationsRead();
      notifyNotificationsChanged();
    } catch {
      // ignore
    }
  }

  return (
    <div className="ntf-bell-wrap" ref={wrapRef}>
      <button
        type="button"
        className="cm-icon-btn"
        onClick={() => setOpen((v) => !v)}
        aria-label={`${unread} unread notifications`}
        aria-expanded={open}
        title={`${unread} unread notification(s)`}
      >
        🔔
        {unread > 0 && (
          <span className="cm-notice">{unread > 99 ? "99+" : unread}</span>
        )}
      </button>

      {open && (
        <div className="ntf-popover" role="dialog" aria-label="Notifications">
          <header>
            Notifications
            {unread > 0 && (
              <button type="button" onClick={markAll}>
                Mark all read
              </button>
            )}
          </header>

          {items.length === 0 ? (
            <div className="ntf-empty">No notifications yet.</div>
          ) : (
            <ul>
              {items.map((item) => (
                <li key={item.id} className={item.readFlag ? "" : "unread"}>
                  <button type="button" onClick={() => openItem(item)}>
                    <strong>{item.title}</strong>
                    <small>
                      {item.category.toLowerCase()} · {timeAgo(item.createdAt)}
                    </small>
                  </button>
                </li>
              ))}
            </ul>
          )}

          <footer>
            <button
              type="button"
              onClick={() => {
                setOpen(false);
                onOpenModule?.("Notification Service");
              }}
            >
              View all notifications →
            </button>
          </footer>
        </div>
      )}
    </div>
  );
}
