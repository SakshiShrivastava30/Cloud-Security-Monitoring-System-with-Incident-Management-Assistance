package com.example.demo.controller;

import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Real numbers for the dashboard (replaces the hardcoded demo charts).
 * Everything is counted in PostgreSQL, so the browser never downloads raw events.
 */
@RestController
@RequestMapping("/api/dashboard")
public class DashboardController {

    private static final List<String> EVENT_SEVERITIES =
            List.of("high", "medium", "low", "informational");

    // An agent reports its asset every 10 minutes, so 25 minutes of silence = offline.
    private static final int AGENT_ONLINE_MINUTES = 25;

    private final JdbcTemplate jdbc;

    public DashboardController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @GetMapping("/summary")
    @PreAuthorize("hasAnyRole('ADMIN', 'ANALYST', 'VIEWER')")
    public ResponseEntity<Map<String, Object>> summary(
            @RequestParam(defaultValue = "24") int hours) {

        hours = Math.max(1, Math.min(hours, 168));

        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        OffsetDateTime firstHour = now.truncatedTo(ChronoUnit.HOURS).minusHours(hours - 1L);

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("generatedAt", now);
        body.put("hours", hours);

        // ---- Monitoring events ----
        Map<String, Object> events = new LinkedHashMap<>();
        events.put("total", count("SELECT COUNT(*) FROM monitor_events"));
        events.put("inWindow", count(
                "SELECT COUNT(*) FROM monitor_events WHERE event_time >= ?", firstHour));
        events.put("latestEventTime", jdbc.queryForObject(
                "SELECT MAX(event_time) FROM monitor_events", OffsetDateTime.class));
        body.put("events", events);

        // ---- Events per hour, split by severity (zero-filled) ----
        Map<OffsetDateTime, Map<String, Long>> buckets = new LinkedHashMap<>();
        for (int i = 0; i < hours; i++) {
            Map<String, Long> empty = new LinkedHashMap<>();
            EVENT_SEVERITIES.forEach(s -> empty.put(s, 0L));
            buckets.put(firstHour.plusHours(i), empty);
        }

        jdbc.query("""
                SELECT date_trunc('hour', event_time AT TIME ZONE 'UTC') AS hour_utc,
                       LOWER(COALESCE(severity, 'unknown')) AS sev,
                       COUNT(*) AS n
                FROM monitor_events
                WHERE event_time >= ?
                GROUP BY 1, 2
                """,
                rs -> {
                    OffsetDateTime hour = rs.getObject("hour_utc", LocalDateTime.class)
                            .atOffset(ZoneOffset.UTC);
                    Map<String, Long> bucket = buckets.get(hour);
                    if (bucket == null) return;
                    String sev = rs.getString("sev");
                    if (!EVENT_SEVERITIES.contains(sev)) sev = "informational";
                    bucket.merge(sev, rs.getLong("n"), Long::sum);
                },
                firstHour);

        List<Map<String, Object>> activity = new ArrayList<>();
        buckets.forEach((hour, counts) -> {
            Map<String, Object> point = new LinkedHashMap<>();
            point.put("hour", hour);
            point.putAll(counts);
            activity.add(point);
        });
        body.put("eventActivity", activity);

        // ---- Alerts ----
        Map<String, Object> alerts = new LinkedHashMap<>();
        alerts.put("total", count("SELECT COUNT(*) FROM alerts"));
        alerts.put("open", count("SELECT COUNT(*) FROM alerts WHERE status <> 'RESOLVED'"));
        alerts.put("openBySeverity", groupCount(
                "SELECT UPPER(severity), COUNT(*) FROM alerts WHERE status <> 'RESOLVED' GROUP BY 1"));
        body.put("alerts", alerts);

        // ---- Incidents ----
        Map<String, Object> incidents = new LinkedHashMap<>();
        incidents.put("total", count("SELECT COUNT(*) FROM incidents"));
        incidents.put("open", count(
                "SELECT COUNT(*) FROM incidents WHERE status NOT IN ('RESOLVED', 'CLOSED')"));
        incidents.put("bySeverity", groupCount("""
                SELECT UPPER(COALESCE(severity, priority, 'UNKNOWN')), COUNT(*)
                FROM incidents GROUP BY 1
                """));
        incidents.put("recent", jdbc.queryForList("""
                SELECT i.id, i.title, i.status, i.alert_id AS "alertId",
                       UPPER(COALESCE(i.severity, i.priority, 'MEDIUM')) AS severity,
                       i.created_at AS "createdAt", u.name AS "assignedTo"
                FROM incidents i
                LEFT JOIN users u ON u.id = i.assigned_to_user_id
                ORDER BY i.created_at DESC NULLS LAST, i.id DESC
                LIMIT 8
                """));
        incidents.put("openList", jdbc.queryForList("""
                SELECT i.id, i.title, i.status,
                       UPPER(COALESCE(i.severity, i.priority, 'MEDIUM')) AS severity
                FROM incidents i
                WHERE i.status NOT IN ('RESOLVED', 'CLOSED')
                ORDER BY CASE UPPER(COALESCE(i.severity, i.priority, 'MEDIUM'))
                           WHEN 'CRITICAL' THEN 0 WHEN 'HIGH' THEN 1
                           WHEN 'MEDIUM' THEN 2 ELSE 3 END,
                         i.created_at DESC NULLS LAST
                LIMIT 3
                """));
        body.put("incidents", incidents);

        // ---- New (unread) alerts, for the notification bell ----
        alerts.put("new", count("SELECT COUNT(*) FROM alerts WHERE status = 'NEW'"));

        // ---- Users ----
        Map<String, Object> users = new LinkedHashMap<>();
        users.put("total", count("SELECT COUNT(*) FROM users"));
        users.put("active", count("SELECT COUNT(*) FROM users WHERE active = true"));
        Map<String, Long> byRole = new LinkedHashMap<>();
        jdbc.query("SELECT UPPER(role), COUNT(*) FROM users WHERE active = true GROUP BY 1",
                rs -> { byRole.put(rs.getString(1), rs.getLong(2)); });
        users.put("byRole", byRole);
        body.put("users", users);

        // ---- Assets / infrastructure (replaces the demo Cloud Provider panel) ----
        LocalDateTime onlineSince = LocalDateTime.now().minusMinutes(AGENT_ONLINE_MINUTES);
        Map<String, Object> assets = new LinkedHashMap<>();
        assets.put("total", count("SELECT COUNT(*) FROM assets"));
        assets.put("byProvider", jdbc.queryForList("""
                SELECT COALESCE(NULLIF(TRIM(provider), ''), 'Unknown') AS provider,
                       COUNT(*) AS count,
                       COALESCE(SUM(vulnerabilities), 0) AS vulnerabilities,
                       COUNT(*) FILTER (WHERE COALESCE(vulnerabilities, 0) = 0) AS clean,
                       COUNT(*) FILTER (WHERE COALESCE(risk_score, 0) >= 70
                                        OR LOWER(criticality) = 'critical') AS "highRisk",
                       COUNT(agent_id) AS agents,
                       COUNT(agent_id) FILTER (WHERE last_seen >= ?) AS "agentsOnline"
                FROM assets
                GROUP BY 1
                ORDER BY 2 DESC
                """, onlineSince));
        Map<String, Object> agents = new LinkedHashMap<>();
        agents.put("onlineWindowMinutes", AGENT_ONLINE_MINUTES);
        agents.put("total", count("SELECT COUNT(*) FROM assets WHERE agent_id IS NOT NULL"));
        agents.put("online", count(
                "SELECT COUNT(*) FROM assets WHERE agent_id IS NOT NULL AND last_seen >= ?", onlineSince));
        agents.put("list", jdbc.queryForList("""
                SELECT id, name, ip_address AS "ipAddress", last_seen AS "lastSeen",
                       (last_seen >= ?) AS online
                FROM assets WHERE agent_id IS NOT NULL
                ORDER BY last_seen DESC NULLS LAST
                LIMIT 10
                """, onlineSince));
        assets.put("agents", agents);
        assets.put("topRisky", jdbc.queryForList("""
                SELECT id, name, provider, criticality,
                       COALESCE(risk_score, 0) AS "riskScore",
                       COALESCE(vulnerabilities, 0) AS vulnerabilities,
                       (agent_id IS NOT NULL) AS discovered
                FROM assets
                ORDER BY COALESCE(risk_score, 0) DESC,
                         COALESCE(vulnerabilities, 0) DESC,
                         CASE LOWER(COALESCE(criticality, ''))
                           WHEN 'critical' THEN 0 WHEN 'high' THEN 1
                           WHEN 'medium' THEN 2 ELSE 3 END,
                         name
                LIMIT 5
                """));
        body.put("assets", assets);

        return ResponseEntity.ok(body);
    }

    // People an incident can be assigned to (for the Incidents page dropdown)
    @GetMapping("/assignees")
    @PreAuthorize("hasAnyRole('ADMIN', 'ANALYST', 'VIEWER')")
    public List<Map<String, Object>> assignees() {
        return jdbc.queryForList("""
                SELECT id, name, email, UPPER(role) AS role
                FROM users
                WHERE active = true AND UPPER(role) IN ('ADMIN', 'ANALYST')
                ORDER BY name
                """);
    }

    // Teams an incident can be handed to (Incidents page team dropdown)
    @GetMapping("/teams")
    @PreAuthorize("hasAnyRole('ADMIN', 'ANALYST', 'VIEWER')")
    public List<Map<String, Object>> teams() {
        return jdbc.queryForList("""
                SELECT id, name, COALESCE(specialization, 'GENERAL') AS specialization
                FROM teams
                ORDER BY name
                """);
    }

    private long count(String sql, Object... args) {
        Long n = jdbc.queryForObject(sql, Long.class, args);
        return n == null ? 0 : n;
    }

    private Map<String, Long> groupCount(String sql) {
        Map<String, Long> result = new LinkedHashMap<>();
        for (String s : List.of("CRITICAL", "HIGH", "MEDIUM", "LOW")) result.put(s, 0L);
        jdbc.query(sql, rs -> {
            result.merge(rs.getString(1).toUpperCase(Locale.ROOT), rs.getLong(2), Long::sum);
        });
        return result;
    }
}
