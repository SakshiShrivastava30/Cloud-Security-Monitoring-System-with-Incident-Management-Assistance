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
        body.put("incidents", incidents);

        return ResponseEntity.ok(body);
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
