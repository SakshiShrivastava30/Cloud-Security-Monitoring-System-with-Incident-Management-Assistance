"""
Send monitoring events from the local SQLite database to the Spring Boot API.

Usage:
    python sync_events.py                 # one-shot: send everything new, then exit
    python sync_events.py --watch         # keep running, check for new events every 5 s
    python sync_events.py --watch --interval 10

Safety rules (same in both modes):
  * The checkpoint (sync_state.monitor_api_last_id) only moves forward after the
    API has confirmed a batch, so a crash or outage never skips events.
  * The backend skips events whose source_event_id it already has, so re-sending
    a batch after a failure does not create duplicates.
  * If the backend refuses a batch because of bad data (HTTP 400), the events are
    sent one by one: good ones still arrive, and refused ones are recorded in the
    local sync_rejected table instead of blocking the sync forever.

Environment variables:
    MONITOR_AGENT_API_KEY   required; must match the backend's monitor.agent.api-key
    MONITOR_API_URL         optional; default http://localhost:8080/api/monitor/events/batch
    SYNC_INTERVAL_SECONDS   optional; default 5 (used with --watch)
    SCAN_CHECK_SECONDS             optional; default 15. How often to check whether
                                   "Start scan" was pressed in the dashboard.
    ASSET_REPORT_INTERVAL_SECONDS  optional; default 600. In --watch mode this
                            computer is also reported to Asset Inventory at start-up
                            and then on this interval (0 turns it off).
                            See asset_discovery.py. Event sync never waits on it.
"""

import argparse
import json
import os
import sqlite3
import threading
import time
import urllib.error
import urllib.request
from datetime import datetime
from pathlib import Path

from agent_tls import https_context

API_URL = os.environ.get(
    "MONITOR_API_URL", "http://localhost:8080/api/monitor/events/batch"
)

DATA_DIR = Path(os.environ.get("LOCALAPPDATA", str(Path.home()))) / "SystemMonitor"
DB_PATH = DATA_DIR / "system_monitor.db"
SYNC_STATE = "monitor_api_last_id"
BATCH_SIZE = 200          # backend accepts at most 500 per request
REQUEST_TIMEOUT = 30      # seconds
MAX_BACKOFF = 15          # seconds between retries while the backend is unreachable

try:  # optional: asset discovery lives in its own module and must never break syncing
    import asset_discovery
except Exception:  # noqa: BLE001
    asset_discovery = None


def log(message):
    print(f"[{datetime.now().strftime('%H:%M:%S')}] {message}", flush=True)


def open_db():
    conn = sqlite3.connect(str(DB_PATH), timeout=30)
    conn.execute("""
        CREATE TABLE IF NOT EXISTS sync_state (
            key TEXT PRIMARY KEY,
            value TEXT
        )
    """)
    conn.execute("""
        CREATE TABLE IF NOT EXISTS sync_rejected (
            event_id INTEGER PRIMARY KEY,
            rejected_at TEXT NOT NULL,
            reason TEXT
        )
    """)
    conn.commit()
    return conn


def has_collector_column(conn):
    return any(r[1] == "collector" for r in conn.execute("PRAGMA table_info(events)"))


def read_checkpoint(conn):
    row = conn.execute(
        "SELECT value FROM sync_state WHERE key = ?", (SYNC_STATE,)
    ).fetchone()
    return int(row[0]) if row and row[0] else 0


def save_checkpoint(conn, last_id):
    conn.execute("""
        INSERT INTO sync_state(key, value)
        VALUES (?, ?)
        ON CONFLICT(key)
        DO UPDATE SET value = excluded.value
    """, (SYNC_STATE, str(last_id)))
    conn.commit()


def pending_count(conn, last_id):
    return conn.execute(
        "SELECT COUNT(*) FROM events WHERE id > ?", (last_id,)
    ).fetchone()[0]


_AGENT_ID = None


def agent_id():
    """This computer's permanent Agent ID (same one the asset report uses),
    sent with every event so alerts can be linked to the asset."""
    global _AGENT_ID
    if _AGENT_ID is None:
        try:
            _AGENT_ID = asset_discovery.get_agent_id() if asset_discovery else ""
        except Exception:  # noqa: BLE001
            _AGENT_ID = ""
    return _AGENT_ID or None


def to_payload(row):
    return {
        "agent_id": agent_id(),
        "id": row[0],
        "timestamp": row[1],
        "event_category": row[2],
        "event_type": row[3],
        "source": row[4],
        "username": row[5],
        "process_id": row[6],
        "parent_process_id": row[7],
        "file_path": row[8],
        "source_ip": row[9],
        "destination_ip": row[10],
        "domain": row[11],
        "severity": row[12],
        "details_json": row[13] or "{}",
        "collection_status": row[14],
        # Older rows (before the monitor stored it) have no collector: sent as null.
        "collector": row[15] if len(row) > 15 else None,
    }


def post_batch(events, api_key):
    """Returns (ok, message, rejected). ok=True only when the API confirmed the batch.
    rejected=True means the backend refused the data itself (HTTP 400), so retrying
    the same batch would fail forever."""
    request = urllib.request.Request(
        API_URL,
        data=json.dumps(events).encode("utf-8"),
        headers={"Content-Type": "application/json", "X-Agent-Key": api_key},
        method="POST",
    )
    try:
        with urllib.request.urlopen(request, timeout=REQUEST_TIMEOUT,
                                    context=https_context()) as response:
            result = json.loads(response.read().decode("utf-8"))
        return True, (
            f"inserted={result.get('inserted', 0)}, "
            f"duplicates={result.get('duplicates', 0)}, "
            f"alerts={result.get('alertsCreated', 0)}"
        ), False
    except urllib.error.HTTPError as error:
        body = error.read().decode("utf-8", errors="replace")[:300]
        if error.code == 401:
            return False, ("HTTP 401: API key rejected. Check that MONITOR_AGENT_API_KEY "
                           "matches the backend's monitor.agent.api-key."), False
        return False, f"HTTP {error.code}: {body}", error.code == 400
    except (urllib.error.URLError, TimeoutError, ConnectionError) as error:
        reason = getattr(error, "reason", error)
        return False, f"Backend unreachable ({reason})", False


def send_one_by_one(conn, rows, api_key):
    """The backend refused a whole batch because of bad data. Send each event on
    its own so good events still arrive, and set aside the ones it refuses.
    Returns False if the backend stopped answering part-way (try again later)."""
    for row in rows:
        ok, message, rejected = post_batch([to_payload(row)], api_key)
        if not ok and not rejected:
            log(f"Stopped at event {row[0]}: {message}")
            return False
        if rejected:
            conn.execute(
                "INSERT OR REPLACE INTO sync_rejected(event_id, rejected_at, reason) "
                "VALUES (?, ?, ?)",
                (row[0], datetime.now().isoformat(timespec="seconds"), message[:500]),
            )
            log(f"Event {row[0]} refused by backend and set aside: {message[:150]}")
        # Move the checkpoint one event at a time, so nothing is skipped or resent.
        save_checkpoint(conn, row[0])
    return True


def sync_pending(conn, api_key, verbose=True):
    """Send all new events in batches. Returns (events_sent, ok)."""
    last_id = read_checkpoint(conn)
    total = 0
    collector_col = ", collector" if has_collector_column(conn) else ""
    while True:
        rows = conn.execute(f"""
            SELECT id, timestamp, event_category, event_type,
                   source, username, process_id, parent_process_id,
                   file_path, source_ip, destination_ip, domain,
                   severity, details_json, collection_status{collector_col}
            FROM events
            WHERE id > ?
            ORDER BY id
            LIMIT ?
        """, (last_id, BATCH_SIZE)).fetchall()

        if not rows:
            return total, True

        ok, message, rejected = post_batch([to_payload(r) for r in rows], api_key)
        if rejected:
            log(f"Backend refused batch after id {last_id} ({message[:150]}). "
                f"Sending those {len(rows)} events one by one.")
            if not send_one_by_one(conn, rows, api_key):
                return total, False
            last_id = rows[-1][0]
            total += len(rows)
            continue
        if not ok:
            log(f"Batch starting after id {last_id} not sent: {message}")
            return total, False

        # Save checkpoint only after successful API response
        last_id = rows[-1][0]
        save_checkpoint(conn, last_id)
        total += len(rows)
        if verbose:
            log(f"Batch ok up to id {last_id}: {message}")


def sent_big_backlog(conn):
    """Print per-batch progress only when catching up on a large backlog."""
    return pending_count(conn, read_checkpoint(conn)) > BATCH_SIZE


def run_once(api_key):
    conn = open_db()
    try:
        sent, ok = sync_pending(conn, api_key)
    finally:
        conn.close()
    log(f"Sync {'completed' if ok else 'stopped early'}. Events sent: {sent}")


def _asset_reporter(api_key, every):
    """Background thread: report this computer to Asset Inventory now and then
    every `every` seconds. Runs separately so slow checks never delay events."""
    check = int(os.environ.get("SCAN_CHECK_SECONDS", "15") or 15)
    while True:
        ok, message = asset_discovery.report_asset(api_key)
        log(message)
        # Wait for the next report, but check every few seconds whether someone
        # pressed "Start scan" in the dashboard; if so, report straight away.
        waited, wait_for = 0, (every if ok else min(every, 60))
        while waited < wait_for:
            time.sleep(min(check, wait_for - waited))
            waited += check
            if asset_discovery.scan_requested(api_key):
                log("Scan requested from the dashboard: sending a fresh asset report now.")
                break


def start_asset_reporter(api_key):
    every = int(os.environ.get("ASSET_REPORT_INTERVAL_SECONDS", "600") or 0)
    if asset_discovery is None or every <= 0:
        return
    threading.Thread(target=_asset_reporter, args=(api_key, max(60, every)),
                     name="asset-discovery", daemon=True).start()
    log(f"Asset discovery: reporting this computer every {max(60, every)}s.")


def run_watch(api_key, interval):
    log(f"Watch mode: checking every {interval}s. Sending to {API_URL}. Press Ctrl+C to stop.")
    start_asset_reporter(api_key)
    backoff = interval
    last_success = None
    while True:
        conn = None
        try:
            conn = open_db()
            sent, ok = sync_pending(conn, api_key, verbose=sent_big_backlog(conn))
            if ok:
                last_success = datetime.now()
                if sent:
                    log(f"Sent {sent} new event(s). Checkpoint id {read_checkpoint(conn)}.")
                backoff = interval
                wait = interval
            else:
                waiting = pending_count(conn, read_checkpoint(conn))
                since = last_success.strftime('%H:%M:%S') if last_success else "never"
                log(f"{waiting} event(s) waiting. Last successful sync: {since}. "
                    f"Retrying in {backoff}s.")
                wait = backoff
                backoff = min(backoff * 2, MAX_BACKOFF)
        except sqlite3.Error as error:
            log(f"SQLite error: {error}. Retrying in {interval}s.")
            wait = interval
        finally:
            if conn is not None:
                conn.close()
        time.sleep(wait)


def main():
    parser = argparse.ArgumentParser(description="Sync monitor events to the backend.")
    parser.add_argument("--watch", action="store_true",
                        help="keep running and send new events automatically")
    parser.add_argument("--interval", type=int,
                        default=int(os.environ.get("SYNC_INTERVAL_SECONDS", "5")),
                        help="seconds between checks in --watch mode (default 5)")
    args = parser.parse_args()

    api_key = os.environ.get("MONITOR_AGENT_API_KEY")
    if not api_key:
        print("ERROR: MONITOR_AGENT_API_KEY environment variable is missing.")
        return
    if not DB_PATH.exists():
        print(f"ERROR: SQLite database not found: {DB_PATH}")
        return

    try:
        if args.watch:
            run_watch(api_key, max(1, args.interval))
        else:
            run_once(api_key)
    except KeyboardInterrupt:
        log("Stopped by user. Progress up to the last confirmed batch is saved.")


if __name__ == "__main__":
    main()
