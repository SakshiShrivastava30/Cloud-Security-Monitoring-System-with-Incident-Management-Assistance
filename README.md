# ☁ CloudMonitor: Cloud Security Monitoring System with Incident Management Assistance

CloudMonitor is a security operations platform. It watches real computers, turns suspicious activity into alerts, opens incidents automatically, scores the risk of every asset and guides analysts through the response, all from one dashboard.

A lightweight Python agent runs on each Windows machine and records security-relevant activity. The agent sends that activity to a Spring Boot backend, which applies detection rules, groups repeats, links everything to the asset it came from, and keeps a full audit trail. The React dashboard shows it all live.

> Built as a 4-member college project (Infosys internship). Everything shown in the dashboard comes from real data. Nothing is simulated or randomly generated.

---

## Contents

- [Features](#features)
- [How it works](#how-it-works)
- [Tech stack](#tech-stack)
- [Project structure](#project-structure)
- [Getting started](#getting-started)
- [Configuration](#configuration)
- [User roles](#user-roles)
- [Using the system](#using-the-system)
- [API overview](#api-overview)
- [Security notes](#security-notes)
- [Troubleshooting](#troubleshooting)
- [Team](#team)
- [Contributing](#contributing)
- [License](#license)

---

## Features

### Monitoring and detection
| Module | What it does |
|---|---|
| **Dashboard Overview** | Live counts of assets, open incidents, vulnerabilities and users. Also shows the event activity chart, open alerts by severity, a live security feed, infrastructure status, top risky assets and quick actions. |
| **System Activity Monitoring** | Live stream (Server-Sent Events) of everything the agents record: processes, files, network connections, USB devices, sign-ins, Windows Defender and more. |
| **Log Management (SIEM)** | Searches and filters every stored event across the whole database, by date range, category and severity, 100 per page. |
| **Alert Engine** | 17 detection rules turn raw events into alerts. Repeats of the same problem are grouped ("Seen 20×"), and each alert is linked to the affected asset. Alerts can be acknowledged and resolved. |
| **Honeypot Monitoring** | Decoy admin, login, credential and API-key endpoints. Anyone who touches them raises a High or Critical alert. |
| **Vulnerability Scanner** | Findings reported by the agents (missing updates, firewall off, weak settings) for each asset. |
| **Asset Inventory** | Computers are discovered automatically by the agent (hardware, OS, IP, MAC, patch status), and assets can also be added by hand. |

### Response
| Module | What it does |
|---|---|
| **Incident Management** | High and Critical alerts open an incident automatically, with a recommended team chosen by specialization. Incidents can be assigned to an analyst or team and moved through Open → In Progress → Resolved → Closed. Each incident has an activity timeline, and resolving it also resolves its alert. |
| **Playbook Automation** | Reusable response playbooks with ordered steps that can be run against an incident. Every execution is recorded. |
| **Knowledge Base** | One entry for every alert rule. Each entry has a description, MITRE ATT&CK technique, risk weight, investigation steps and fix steps. The **Guide** buttons on alerts and incidents open this guidance. Analysts and Admins can edit entries and add their own. |
| **Risk Scoring Engine** | A 0–100 risk score for each asset, made up of threats (40), incidents (25), criticality (20), vulnerabilities (10) and patch status (5). Scores update automatically, each one shows what is driving it, and a 7-day trend is kept. Everyone is notified when an asset moves up into High or Critical. |

### Governance and administration
| Module | What it does |
|---|---|
| **Compliance Manager** | CIS Controls v8 and ISO 27001 checks calculated from live asset and alert data, with a score per framework and the assets that fail each control. |
| **Audit Trail** | Who did what, when and from which IP: sign-ins, changes, assignments and generated reports. Records are read-only and can be exported to CSV. |
| **Report Generator** | Executive, incident, alert, asset, compliance and audit reports built from live data. They can be printed or saved as PDF. |
| **Notification Service** | In-app notifications (the 🔔 bell) for new alerts, incidents, assignments, risk increases and new sign-ups. Each user chooses which ones they receive. |
| **Settings & Configuration** | Each user can edit their profile, change their password and set notification preferences and a start page. Admins also control system-wide settings: which alert levels open an incident automatically, whether self sign-up is allowed, and how long read notifications are kept. |
| **User & Team Management** | Admins manage users, roles and activation, and set up teams with a specialization. Teams are used for automatic incident routing. |

---

## How it works

```
┌────────────── Windows endpoint ───────────────┐
│ system_monitor_script.py                      │   records activity to a
│   18 collectors: Security/System/Defender     │   local SQLite database
│   logs, processes, files, network, USB,       │
│   startup items, security posture, ...        │
│                         │                     │
│ sync_events.py --watch ─┘  every 5 s          │
│ asset_discovery.py         every 10 min       │
└──────────────┬────────────────────────────────┘
               │ HTTP/JSON + X-Agent-Key  
               ▼
┌──────────── Spring Boot backend (:8080) ──────┐        ┌──────────────┐
│ /api/monitor/events/batch → Alert Engine      │◀──────▶│ PostgreSQL   │
│   → group repeats → link asset                │        └──────────────┘
│   → auto-incident (High/Critical) + team      │
│   → risk score → notifications                │
│ JWT auth · role checks · audit interceptor    │
└──────────────┬────────────────────────────────┘
               │ REST + Server-Sent Events
               ▼
┌──────────── React dashboard (:5173) ──────────┐
│ 17 modules · live feed · role-aware UI        │
└───────────────────────────────────────────────┘
```

---

## Tech stack

| Layer | Technology |
|---|---|
| Backend | Java 17+, Spring Boot 4, Spring Security (JWT), Spring Data JPA / Hibernate, JdbcTemplate, Maven Wrapper |
| Database | PostgreSQL (tables are created and updated automatically) |
| Frontend | React 19, Vite 8, plain CSS, ESLint |
| Agent | Python 3.9+, `psutil`, `watchdog`, SQLite |
| Tools | Postman workspace in `postman/`, PowerShell start scripts |

---

## Project structure

```
.
├── Backend/
│   ├── src/main/java/com/example/demo/
│   │   ├── controller/      REST endpoints
│   │   ├── service/         business logic (alert rules, incidents, risk, ...)
│   │   ├── entity/          JPA entities
│   │   ├── repository/      Spring Data repositories
│   │   ├── config/          audit interceptor, scheduling, web config
│   │   ├── filter/          JWT authentication filter
│   │   └── SecurityConfig.java
│   ├── monitor-agent/
│   │   ├── sync_events.py       sends new events to the backend
│   │   ├── asset_discovery.py   reports this computer as an asset
│   │   └── requirements.txt
│   ├── pom.xml
│   └── mvnw / mvnw.cmd
├── Frontend/cloud-monitoring-frontend/
│   └── src/
│       ├── App.jsx              module routing
│       ├── AuthPage.jsx         sign in / create account
│       ├── components/          sidebar, top bar, dashboard widgets, shared UI
│       ├── pages/               one page per module
│       ├── hooks/ services/     API client, live events
├── system_monitor_script.py     endpoint monitor (the agent)
├── scripts/                     start-backend / monitor / sync / frontend
├── start-all.ps1                starts everything in 4 windows
└── postman/                     API collection workspace
```

---

## Getting started

### Prerequisites

| Tool | Version | Check with |
|---|---|---|
| Java JDK | 17 or newer | `java -version` |
| PostgreSQL | 14 or newer | `psql --version` |
| Node.js | 20 or newer | `node -v` |
| Python | 3.9 or newer | `python --version` |
| Git | any | `git --version` |

Maven does not need to be installed, because the project ships with the Maven Wrapper (`mvnw`).

### 1. Clone the repository

```powershell
git clone https://github.com/SakshiShrivastava30/Cloud-Security-Monitoring-System-with-Incident-Management-Assistance.git
cd Cloud-Security-Monitoring-System-with-Incident-Management-Assistance
```

### 2. Create the database

```powershell
psql -U postgres -c "CREATE DATABASE cloud_security_monitoring;"
```

You don't need to create any tables. The backend creates and updates them on startup.

### 3. Install dependencies (first time only)

```powershell
cd Backend\monitor-agent
pip install -r requirements.txt
cd ..\..\Frontend\cloud-monitoring-frontend
npm install
cd ..\..
```

### 4. Set the secrets (current PowerShell session)

Pick your own values. Never commit them to Git.

```powershell
$env:MONITOR_AGENT_API_KEY = "<a long random string>"   # shared by backend and agent
$env:JWT_SECRET            = "<at least 32 random characters>"
```

To make them permanent for your Windows user, use `setx MONITOR_AGENT_API_KEY "<value>"` and open a new terminal.

### 5. Start everything

```powershell
powershell -ExecutionPolicy Bypass -File .\start-all.ps1
```

This opens four windows:

| Window | Runs |
|---|---|
| 1 – Backend | Spring Boot on `http://localhost:8080`. It asks for your PostgreSQL password, which is never stored. |
| 2 – Monitor | `system_monitor_script.py`, which records activity on this PC |
| 3 – Sync | `sync_events.py --watch`, which sends events to the backend every 5 seconds |
| 4 – Frontend | Vite dev server on `http://localhost:5173` |

The dashboard opens in your browser after about 15 seconds. Run window 2 as Administrator to include Windows Security log events.

<details>
<summary>Start each part by hand instead</summary>

```powershell
# Backend
cd Backend
$env:SPRING_DATASOURCE_URL = "jdbc:postgresql://localhost:5432/cloud_security_monitoring"
$env:SPRING_DATASOURCE_USERNAME = "postgres"
$env:SPRING_DATASOURCE_PASSWORD = Read-Host "PostgreSQL password"
.\mvnw.cmd spring-boot:run

# Monitor (new window, repository root)
python .\system_monitor_script.py

# Sync (new window)
cd Backend\monitor-agent
python .\sync_events.py --watch

# Frontend (new window)
cd Frontend\cloud-monitoring-frontend
npm run dev
```
</details>

### 6. Create the first Admin

1. Open `http://localhost:5173` and choose **Create account**. New accounts start as **Viewer**.
2. Promote yourself once in PostgreSQL:
   ```sql
   UPDATE users SET role = 'ADMIN', active = true WHERE email = 'you@example.com';
   ```
3. Sign in again. From then on you can manage users and roles in **User & Team Management**.

---

## Configuration

All configuration comes from environment variables, so there are no secrets in the repository.

### Backend

| Variable | Default | Purpose |
|---|---|---|
| `SPRING_DATASOURCE_URL` | `jdbc:postgresql://localhost:5432/cloud_security_monitoring` (set by the start script) | Database connection |
| `SPRING_DATASOURCE_USERNAME` | `postgres` | Database user |
| `SPRING_DATASOURCE_PASSWORD` | asked for at startup | Database password |
| `SPRING_JPA_HIBERNATE_DDL_AUTO` | `update` | Creates and updates tables automatically |
| `MONITOR_AGENT_API_KEY` | none | Key the agents must send in `X-Agent-Key`. Without it, event uploads get HTTP 401. |
| `JWT_SECRET` | random per start | Signs sign-in tokens. If you don't set it, everyone is signed out after a restart. |

### Agent

| Variable | Default | Purpose |
|---|---|---|
| `MONITOR_AGENT_API_KEY` | none | Must match the backend |
| `MONITOR_API_URL` | `http://localhost:8080/api/monitor/events/batch` | Where events are sent |
| `SYNC_INTERVAL_SECONDS` | `5` | How often `--watch` sends new events |
| `ASSET_REPORT_INTERVAL_SECONDS` | `600` | How often the computer is reported as an asset |
| `MONITOR_AGENT_ID` | generated once | Fixed agent ID, if you need one |

The monitor keeps its data in `%LOCALAPPDATA%\SystemMonitor`. To check that everything it needs is available, run `python system_monitor_script.py --check`.

### In the app (Settings & Configuration, Admin only)
- Which alert levels open an incident automatically: Medium, High (default), Critical or Off
- Whether self sign-up is allowed
- How many days read notifications are kept

---

## User roles

| Capability | Viewer | Analyst | Admin |
|---|:---:|:---:|:---:|
| View dashboard, alerts, incidents, logs, assets, risk, Knowledge Base, compliance, reports | ✅ | ✅ | ✅ |
| Own notifications and personal settings | ✅ | ✅ | ✅ |
| Acknowledge and resolve alerts, create, assign and resolve incidents, run playbooks | | ✅ | ✅ |
| Edit and add Knowledge Base entries, recalculate risk | | ✅ | ✅ |
| Audit Trail | | ✅ | ✅ |
| Users, teams and roles, system settings, delete Knowledge Base entries | | | ✅ |

The backend enforces every permission. The frontend only hides what you can't use.

---

## Using the system

A quick demo flow:

1. **Trigger the honeypot.** Open `http://localhost:8080/api/honeypot/admin` in a browser.
2. **Alert Engine.** A *Honeypot Interaction Detected* alert appears at the top. Click **Guide** to see the Knowledge Base response steps.
3. **Incident Management.** An incident was opened automatically, with a recommended team. Assign an analyst and the 🔔 bell notifies them.
4. **Risk Scoring Engine.** The affected asset's score goes up. Click it to see why.
5. **Resolve the incident.** Its alert resolves too, and the risk fades over the next 24 hours.
6. **Audit Trail** and **Report Generator.** Every step above was recorded and can be reported on.

---

## API overview

All endpoints are under `http://localhost:8080`. They need `Authorization: Bearer <token>` unless marked public.

| Area | Base path | Notes |
|---|---|---|
| Auth | `/api/auth` | `POST /register`, `POST /login` (form parameters, returns a JWT), `GET /registration-status`. Public. |
| Agent upload | `/api/monitor/events/batch`, `/api/monitor/assets/report` | Requires the `X-Agent-Key` header |
| Events | `/api/monitor/events` | Search, date range, paging, live stream |
| Dashboard | `/api/dashboard` | Summary, charts, teams |
| Alerts | `/api/alerts` | List, stats, acknowledge, resolve |
| Incidents | `/api/incidents` | Create (from alert or manual), assign, team, status, resolve, activities |
| Playbooks | `/api/playbooks` | Playbooks, steps, executions |
| Assets | `/api/assets` | CRUD for Asset Inventory |
| Risk | `/api/risk-score` | Overview, per-asset breakdown and history, recalculate |
| Knowledge Base | `/api/knowledge-base` | Entries, lookup by rule or alert |
| Compliance | `/api/compliance` | Framework scores and failing assets |
| Audit | `/api/audit` | Log, stats, CSV export |
| Reports | `/api/reports/{type}` | `executive`, `incidents`, `alerts`, `assets`, `compliance`, `audit` |
| Notifications | `/api/notifications` | List, unread count, mark read, delete, test |
| Settings | `/api/settings` | Profile, password, preferences, system settings |
| Management | `/api/management` | Users, roles, teams (Admin) |
| Honeypot | `/api/honeypot/*` | Decoy endpoints. Public on purpose. |

A Postman workspace is included in `postman/`.

---

## Security notes

- Passwords are hashed with BCrypt and must have 8+ characters with upper case, lower case, a number and a symbol.
- Sign-in uses stateless JWTs. Role checks run on the server with `@PreAuthorize`.
- Agents authenticate with a shared key in the `X-Agent-Key` header.
- Every change and sign-in is written to the audit trail. Passwords and request bodies are never logged.
- No credentials are kept in the repository. Use environment variables.
- The agent only observes. It never changes, deletes or blocks anything on the machine.
- CORS allows only `http://localhost:5173` by default.

---

## Troubleshooting

| Problem | Fix |
|---|---|
| Sync window shows HTTP 401 | `MONITOR_AGENT_API_KEY` must be set, and identical, for both the backend and the sync window. |
| Everyone is signed out after a restart | Set `JWT_SECRET`. |
| Port 8080 already in use | Stop the old backend: `Get-NetTCPConnection -LocalPort 8080 \| ForEach-Object { Stop-Process -Id $_.OwningProcess -Force }` |
| Backend still runs old code | `cd Backend; .\mvnw.cmd -q clean`, then start it again. |
| No Windows Security log events | Run the Monitor window as Administrator. |
| `git pull` asks "Deletion of directory … failed (y/n)" | Close Vite or VS Code, or answer `n`. Git ignores empty folders. |
| Frontend shows "Failed to fetch" | Check that the backend window shows `Started DemoApplication`. |

---

## Team

| Name |
|---|
| Sakshi Srivastava |
| Shivram Parkhi |
| Bhuvan Chivarla |
| Prachi Shahane |

---

## Contributing

1. Create a feature branch: `git checkout -b feature/<name>`
2. Make your changes. Check that `npm run build` passes in the frontend and `.\mvnw.cmd compile` passes in the backend.
3. Commit, push and open a Pull Request into `main`.
4. Never commit `.env` files, passwords, API keys or `node_modules/`.

---

## License

Released under the [MIT License](LICENSE).
