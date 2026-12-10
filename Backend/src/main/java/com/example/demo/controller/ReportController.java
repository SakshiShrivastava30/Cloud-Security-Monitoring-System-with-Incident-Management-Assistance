package com.example.demo.controller;

import com.example.demo.service.ComplianceService;

import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Report Generator: builds a report for a period from live data.
 * Every generated report is recorded in the Audit Trail (REPORT_GENERATED).
 *
 * Types: executive, incidents, alerts, assets, compliance, audit
 */
@RestController
@RequestMapping("/api/reports")
@PreAuthorize("hasAnyRole('ADMIN', 'ANALYST', 'VIEWER')")
public class ReportController {

    private static final Set<String> TYPES =
            Set.of("executive", "incidents", "alerts", "assets", "compliance", "audit");

    private final JdbcTemplate jdbc;
    private final ComplianceService complianceService;

    public ReportController(JdbcTemplate jdbc, ComplianceService complianceService) {
        this.jdbc = jdbc;
        this.complianceService = complianceService;
    }

    @GetMapping("/{type}")
    public ResponseEntity<?> generate(
            @PathVariable String type,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            org.springframework.security.core.Authentication auth) {

        if (!TYPES.contains(type)) {
            return ResponseEntity.badRequest().body(Map.of("error", "Unknown report type. Use one of " + TYPES));
        }
        OffsetDateTime end;
        OffsetDateTime start;
        try {
            end = to == null || to.isBlank() ? OffsetDateTime.now() : OffsetDateTime.parse(to.trim());
            start = from == null || from.isBlank() ? end.minusDays(7) : OffsetDateTime.parse(from.trim());
        } catch (DateTimeParseException e) {
            return ResponseEntity.badRequest().body(Map.of("error", "Invalid from/to date"));
        }
        if (!start.isBefore(end) || Duration.between(start, end).toDays() > 366) {
            return ResponseEntity.badRequest().body(Map.of("error", "Choose a period of up to one year"));
        }
        boolean viewer = auth != null && auth.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_VIEWER"));
        if ("audit".equals(type) && viewer) {
            return ResponseEntity.status(403).body(Map.of("error", "Viewers cannot generate audit reports"));
        }

        Map<String, Object> report = new LinkedHashMap<>();
        report.put("type", type);
        report.put("from", start);
        report.put("to", end);
        report.put("generatedAt", OffsetDateTime.now());
        report.put("generatedBy", auth == null ? null : auth.getName());

        switch (type) {
            case "executive" -> {
                report.put("events", events(start, end));
                report.put("alerts", alerts(start, end));
                report.put("incidents", incidents(start, end));
                report.put("assets", assets());
                Map<String, Object> compliance = complianceService.evaluate();
                report.put("compliance", Map.of(
                        "score", compliance.get("score"),
                        "rating", compliance.get("rating"),
                        "summary", compliance.get("summary")));
            }
            case "incidents" -> report.put("incidents", incidents(start, end));
            case "alerts" -> {
                report.put("alerts", alerts(start, end));
                report.put("events", events(start, end));
            }
            case "assets" -> report.put("assets", assets());
            case "compliance" -> report.put("compliance", complianceService.evaluate());
            case "audit" -> report.put("audit", audit(start, end));
            default -> { }
        }
        return ResponseEntity.ok(report);
    }

    // ---------------------------------------------------------------- sections

    private Map<String, Object> events(OffsetDateTime start, OffsetDateTime end) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("total", count("SELECT COUNT(*) FROM monitor_events WHERE event_time >= ? AND event_time < ?", start, end));
        m.put("byCategory", jdbc.queryForList("""
                SELECT UPPER(event_category) AS name, COUNT(*) AS count FROM monitor_events
                WHERE event_time >= ? AND event_time < ?
                GROUP BY UPPER(event_category) ORDER BY count DESC LIMIT 10""", start, end));
        m.put("honeypotHits", count("""
                SELECT COUNT(*) FROM monitor_events
                WHERE UPPER(event_category) = 'HONEYPOT' AND event_time >= ? AND event_time < ?""", start, end));
        return m;
    }

    private Map<String, Object> alerts(OffsetDateTime start, OffsetDateTime end) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("total", count("SELECT COUNT(*) FROM alerts WHERE created_at >= ? AND created_at < ?", start, end));
        m.put("bySeverity", jdbc.queryForList("""
                SELECT severity AS name, COUNT(*) AS count FROM alerts
                WHERE created_at >= ? AND created_at < ? GROUP BY severity
                ORDER BY CASE severity WHEN 'CRITICAL' THEN 0 WHEN 'HIGH' THEN 1 WHEN 'MEDIUM' THEN 2 ELSE 3 END""",
                start, end));
        m.put("byStatus", jdbc.queryForList("""
                SELECT status AS name, COUNT(*) AS count FROM alerts
                WHERE created_at >= ? AND created_at < ? GROUP BY status ORDER BY count DESC""", start, end));
        m.put("topRules", jdbc.queryForList("""
                SELECT rule_code AS rule, MAX(title) AS title, COUNT(*) AS alerts,
                       COALESCE(SUM(occurrence_count), COUNT(*)) AS occurrences
                FROM alerts WHERE created_at >= ? AND created_at < ?
                GROUP BY rule_code ORDER BY occurrences DESC LIMIT 8""", start, end));
        m.put("meanTimeToAcknowledgeMinutes", jdbc.queryForObject("""
                SELECT ROUND(AVG(EXTRACT(EPOCH FROM (acknowledged_at - created_at)) / 60)::numeric, 1)
                FROM alerts WHERE acknowledged_at IS NOT NULL AND created_at >= ? AND created_at < ?""",
                Double.class, start, end));
        m.put("critical", jdbc.queryForList("""
                SELECT id, title, severity, status, created_at AS "createdAt", asset_name AS "assetName"
                FROM alerts WHERE severity IN ('CRITICAL','HIGH') AND created_at >= ? AND created_at < ?
                ORDER BY created_at DESC LIMIT 15""", start, end));
        return m;
    }

    private Map<String, Object> incidents(OffsetDateTime start, OffsetDateTime end) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("created", count("SELECT COUNT(*) FROM incidents WHERE created_at >= ? AND created_at < ?", start, end));
        m.put("resolved", count("SELECT COUNT(*) FROM incidents WHERE resolved_at >= ? AND resolved_at < ?", start, end));
        m.put("open", count("SELECT COUNT(*) FROM incidents WHERE status IN ('OPEN','IN_PROGRESS')"));
        m.put("byPriority", jdbc.queryForList("""
                SELECT priority AS name, COUNT(*) AS count FROM incidents
                WHERE created_at >= ? AND created_at < ? GROUP BY priority
                ORDER BY CASE priority WHEN 'CRITICAL' THEN 0 WHEN 'HIGH' THEN 1 WHEN 'MEDIUM' THEN 2 ELSE 3 END""",
                start, end));
        m.put("meanTimeToResolveHours", jdbc.queryForObject("""
                SELECT ROUND(AVG(EXTRACT(EPOCH FROM (resolved_at - created_at)) / 3600)::numeric, 1)
                FROM incidents WHERE resolved_at IS NOT NULL AND resolved_at >= ? AND resolved_at < ?""",
                Double.class, start, end));
        m.put("list", jdbc.queryForList("""
                SELECT i.id, i.title, i.priority, i.status, i.created_at AS "createdAt",
                       i.resolved_at AS "resolvedAt", i.alert_id AS "alertId",
                       u.name AS "assignee", t.name AS "team", i.resolution_notes AS "resolutionNotes"
                FROM incidents i
                LEFT JOIN users u ON u.id = i.assigned_to_user_id
                LEFT JOIN teams t ON t.id = i.assigned_team_id
                WHERE (i.created_at >= ? AND i.created_at < ?) OR i.status IN ('OPEN','IN_PROGRESS')
                ORDER BY i.created_at DESC LIMIT 50""", start, end));
        return m;
    }

    private Map<String, Object> assets() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("total", count("SELECT COUNT(*) FROM assets"));
        m.put("agents", count("SELECT COUNT(*) FROM assets WHERE agent_id IS NOT NULL"));
        m.put("withWeaknesses", count("SELECT COUNT(*) FROM assets WHERE COALESCE(vulnerabilities, 0) > 0"));
        m.put("totalWeaknesses", count("SELECT COALESCE(SUM(vulnerabilities), 0) FROM assets"));
        m.put("list", jdbc.queryForList("""
                SELECT id, name, ip_address AS "ipAddress", provider, operating_system AS "operatingSystem",
                       patch_status AS "patchStatus", COALESCE(vulnerabilities, 0) AS vulnerabilities,
                       COALESCE(risk_score, 0) AS "riskScore", last_seen AS "lastSeen"
                FROM assets ORDER BY COALESCE(vulnerabilities, 0) DESC, name LIMIT 50"""));
        return m;
    }

    private Map<String, Object> audit(OffsetDateTime start, OffsetDateTime end) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("total", count("SELECT COUNT(*) FROM audit_logs WHERE occurred_at >= ? AND occurred_at < ?", start, end));
        m.put("failed", count("""
                SELECT COUNT(*) FROM audit_logs WHERE outcome = 'FAILURE'
                AND occurred_at >= ? AND occurred_at < ?""", start, end));
        m.put("byAction", jdbc.queryForList("""
                SELECT action AS name, COUNT(*) AS count FROM audit_logs
                WHERE occurred_at >= ? AND occurred_at < ? GROUP BY action ORDER BY count DESC""", start, end));
        m.put("byUser", jdbc.queryForList("""
                SELECT COALESCE(user_email, 'anonymous') AS name, COUNT(*) AS count,
                       COUNT(*) FILTER (WHERE outcome = 'FAILURE') AS failed
                FROM audit_logs WHERE occurred_at >= ? AND occurred_at < ?
                GROUP BY COALESCE(user_email, 'anonymous') ORDER BY count DESC LIMIT 15""", start, end));
        m.put("recent", jdbc.queryForList("""
                SELECT occurred_at AS "occurredAt", user_email AS "user", action, details, outcome,
                       ip_address AS "ipAddress"
                FROM audit_logs WHERE occurred_at >= ? AND occurred_at < ?
                ORDER BY occurred_at DESC LIMIT 100""", start, end));
        return m;
    }

    private long count(String sql, Object... args) {
        Long n = jdbc.queryForObject(sql, Long.class, args);
        return n == null ? 0 : n;
    }
}
