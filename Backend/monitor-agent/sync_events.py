
"""Sync Windows SystemMonitor SQLite events with SentinelCore."""

import json
import os
import platform
import socket
import sqlite3
import urllib.request
import urllib.error
import uuid
from pathlib import Path

API_BASE_URL = os.environ.get(
    "MONITOR_API_BASE_URL", "http://localhost:8080"
).rstrip("/")

EVENTS_URL = f"{API_BASE_URL}/api/monitor/events/batch"
ASSET_URL = f"{API_BASE_URL}/api/assets/agent-sync"

DATA_DIR = (
    Path(os.environ.get("LOCALAPPDATA", str(Path.home())))
    / "SystemMonitor"
)

DB_PATH = Path(
    os.environ.get(
        "MONITOR_DB_PATH",
        str(DATA_DIR / "system_monitor.db")
    )
)

AGENT_ID_FILE = DATA_DIR / "sentinel_agent_id.txt"
SYNC_STATE = "monitor_api_last_id"
BATCH_SIZE = 200


def get_agent_id():
    DATA_DIR.mkdir(parents=True, exist_ok=True)

    if AGENT_ID_FILE.exists():
        value = AGENT_ID_FILE.read_text(
            encoding="utf-8"
        ).strip()

        if value:
            return value

    value = str(uuid.uuid4())

    AGENT_ID_FILE.write_text(
        value,
        encoding="utf-8"
    )

    return value


def request_json(url, payload, api_key):
    body = json.dumps(payload).encode("utf-8")

    request = urllib.request.Request(
        url,
        data=body,
        headers={
            "Content-Type": "application/json",
            "X-Agent-Key": api_key
        },
        method="POST"
    )

    with urllib.request.urlopen(
        request, timeout=30
    ) as response:

        raw = response.read().decode("utf-8")

        return json.loads(raw) if raw else {}


def register_asset(agent_id, api_key):
    hostname = socket.gethostname()

    try:
        ip_address = socket.gethostbyname(hostname)
    except OSError:
        ip_address = None

    payload = {
        "agentId": agent_id,
        "hostname": hostname,
        "type": "ENDPOINT",
        "operatingSystem": (
            f"{platform.system()} {platform.release()}"
        ),
        "ipAddress": ip_address
    }

    result = request_json(
        ASSET_URL,
        payload,
        api_key
    )

    print(
        f"Asset registered/updated: "
        f"{result.get('id', hostname)}"
    )


def sync_events():
    api_key = os.environ.get("MONITOR_AGENT_API_KEY")

    if not api_key:
        raise RuntimeError(
            "MONITOR_AGENT_API_KEY environment variable is missing."
        )

    if not DB_PATH.exists():
        raise FileNotFoundError(
            f"SQLite database not found: {DB_PATH}"
        )

    agent_id = get_agent_id()

    # Register/update this Windows computer first.
    register_asset(agent_id, api_key)

    with sqlite3.connect(str(DB_PATH), timeout=30) as conn:

        conn.execute("""
            CREATE TABLE IF NOT EXISTS sync_state (
                key TEXT PRIMARY KEY,
                value TEXT
            )
        """)

        row = conn.execute(
            "SELECT value FROM sync_state WHERE key = ?",
            (SYNC_STATE,)
        ).fetchone()

        last_id = int(row[0]) if row and row[0] else 0
        total = 0

        while True:

            rows = conn.execute("""
                SELECT
                    id, timestamp, event_category,
                    event_type, source, username,
                    process_id, parent_process_id,
                    file_path, source_ip, destination_ip,
                    domain, severity, details_json,
                    collection_status
                FROM events
                WHERE id > ?
                ORDER BY id
                LIMIT ?
            """, (last_id, BATCH_SIZE)).fetchall()

            if not rows:
                break

            events = []

            for row in rows:
                events.append({
                    "id": row[0],
                    "timestamp": row[1],
                    "agent_id": agent_id,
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
                    "collector": "sentinelcore-windows-agent"
                })

            result = request_json(
                EVENTS_URL,
                events,
                api_key
            )

            print(
                "Batch successful: "
                f"inserted={result.get('inserted', 0)}, "
                f"duplicates={result.get('duplicates', 0)}, "
                f"alertsCreated={result.get('alertsCreated', 0)}"
            )

            # Save checkpoint only after successful response.
            last_id = rows[-1][0]

            conn.execute("""
                INSERT INTO sync_state(key, value)
                VALUES (?, ?)
                ON CONFLICT(key)
                DO UPDATE SET value = excluded.value
            """, (SYNC_STATE, str(last_id)))

            conn.commit()
            total += len(events)

    print(f"Sync completed. Events submitted: {total}")


if __name__ == "__main__":
    try:
        sync_events()

    except urllib.error.HTTPError as exc:
        print(
            f"API ERROR: HTTP {exc.code}: "
            f"{exc.read().decode('utf-8', errors='replace')}"
        )
        raise SystemExit(1)

    except urllib.error.URLError as exc:
        print(f"Connection error: {exc.reason}")
        raise SystemExit(1)

    except Exception as exc:
        print(f"SYNC ERROR: {exc}")
        raise SystemExit(1)
