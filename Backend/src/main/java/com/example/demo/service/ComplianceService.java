package com.example.demo.service;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Compliance Manager: evaluates security controls against live data
 * (assets and their agent findings, alerts, incidents, monitoring, audit
 * trail, users). Each control is mapped to CIS Controls v8 and
 * ISO/IEC 27001:2022 Annex A. Nothing here is hardcoded as "passed".
 */
@Service
public class ComplianceService {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    public static final String PASS = "PASS";
    public static final String FAIL = "FAIL";
    public static final String WARNING = "WARNING";
    public static final String NOT_APPLICABLE = "NOT_APPLICABLE";

    private final JdbcTemplate jdbc;

    public ComplianceService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private record AssetRow(String id, String name, String ip, String agentId,
                            LocalDateTime lastSeen, String patchStatus, Set<String> checks) {}

    public Map<String, Object> evaluate() {

        List<AssetRow> assets = loadAssets();
        List<AssetRow> agents = assets.stream().filter(a -> a.agentId() != null).toList();
        List<Map<String, Object>> controls = new ArrayList<>();

        // 1. Asset inventory: every agent reported in the last 24 hours
        LocalDateTime dayAgo = LocalDateTime.now().minusHours(24);
        List<String> stale = agents.stream()
                .filter(a -> a.lastSeen() == null || a.lastSeen().isBefore(dayAgo))
                .map(AssetRow::name).toList();
        controls.add(control("AC-01", "Asset inventory is current",
                "CIS 1.1", "A.5.9", "Asset Management",
                "Every monitored computer has reported to the inventory in the last 24 hours.",
                agents.isEmpty() ? NOT_APPLICABLE : stale.isEmpty() ? PASS : FAIL,
                agents.isEmpty() ? "No agent-reported assets yet."
                        : (agents.size() - stale.size()) + " of " + agents.size() + " agents reported in the last 24 hours.",
                stale, "Start the monitoring agent on these computers or retire them from the inventory."));

        // 2-6: configuration checks from the agent findings
        controls.add(findingControl(agents, "MW-01", "Malware protection is active",
                "CIS 10.1", "A.8.7", "Endpoint Protection",
                "Real-time antivirus is on and signatures are less than 7 days old.",
                Set.of("defender_realtime_off", "antivirus_off", "av_signatures_old"), null,
                "Turn on Microsoft Defender real-time protection and update definitions."));
        controls.add(findingControl(agents, "FW-01", "Host firewall is enabled",
                "CIS 4.4", "A.8.20", "Network Security",
                "The Windows firewall is on for every network profile.",
                Set.of(), "firewall_off_",
                "Turn the firewall on for Domain, Private and Public profiles."));
        controls.add(findingControl(agents, "PM-01", "Operating system is patched",
                "CIS 7.3", "A.8.8", "Vulnerability Management",
                "Windows updates installed within 60 days and no pending restart.",
                Set.of("updates_old", "reboot_pending"), null,
                "Install pending Windows updates and restart."));
        controls.add(findingControl(agents, "DP-01", "Data at rest is encrypted",
                "CIS 3.6", "A.8.24", "Data Protection",
                "The system drive is protected with BitLocker.",
                Set.of("bitlocker_off"), null,
                "Turn on BitLocker drive encryption for the system drive."));
        controls.add(findingControl(agents, "SC-01", "Secure configuration baseline",
                "CIS 4.1", "A.8.9", "Configuration Management",
                "UAC on, SMBv1 off, Guest account disabled, Remote Desktop off unless needed.",
                Set.of("uac_disabled", "smb1_enabled", "guest_enabled", "rdp_enabled"), null,
                "Apply the secure baseline: enable UAC, disable SMBv1 and Guest, restrict RDP."));

        // 7. Log collection: monitoring events received in the last 24 hours
        OffsetDateTime since = OffsetDateTime.now().minusHours(24);
        long events24h = count("SELECT COUNT(*) FROM monitor_events WHERE event_time >= ?", since);
        controls.add(control("LG-01", "Security logs are collected",
                "CIS 8.2", "A.8.15", "Logging & Monitoring",
                "Endpoint security events were received in the last 24 hours.",
                events24h > 0 ? PASS : FAIL,
                events24h + " monitoring events received in the last 24 hours.",
                List.of(), "Check that the monitor and sync services are running."));

        // 8. Audit trail: user actions are being recorded
        long audit = tableExists("audit_logs") ? count("SELECT COUNT(*) FROM audit_logs") : 0;
        controls.add(control("LG-02", "User activity is audited",
                "CIS 8.5", "A.8.15", "Logging & Monitoring",
                "Logins and changes made in the platform are recorded in a tamper-resistant audit trail.",
                audit > 0 ? PASS : WARNING,
                audit + " audit records stored. Audit records cannot be edited or deleted in the app.",
                List.of(), "Sign in and perform an action so the audit trail starts recording."));

        // 9. Alert triage: no CRITICAL/HIGH alert left NEW for more than 24 hours
        List<String> untriaged = jdbc.queryForList("""
                SELECT '#' || id || ' ' || title FROM alerts
                WHERE status = 'NEW' AND severity IN ('CRITICAL','HIGH') AND created_at < ?
                ORDER BY created_at LIMIT 20""", String.class, since);
        long untriagedCount = count("""
                SELECT COUNT(*) FROM alerts
                WHERE status = 'NEW' AND severity IN ('CRITICAL','HIGH') AND created_at < ?""", since);
        controls.add(control("IR-01", "High-risk alerts are triaged within 24 hours",
                "CIS 13.1", "A.5.25", "Incident Response",
                "CRITICAL and HIGH alerts are acknowledged or resolved within 24 hours.",
                untriagedCount == 0 ? PASS : FAIL,
                untriagedCount == 0 ? "No overdue CRITICAL/HIGH alerts."
                        : untriagedCount + " CRITICAL/HIGH alerts have been NEW for more than 24 hours.",
                untriaged, "Acknowledge or resolve these alerts in Alert Engine."));

        // 10. Incident SLA: critical 24h, high 72h
        List<String> breached = jdbc.queryForList("""
                SELECT 'INC-' || LPAD(id::text, 3, '0') || ' ' || title FROM incidents
                WHERE status IN ('OPEN','IN_PROGRESS')
                  AND ((priority = 'CRITICAL' AND created_at < ?) OR (priority = 'HIGH' AND created_at < ?))
                ORDER BY created_at LIMIT 20""", String.class, since, OffsetDateTime.now().minusHours(72));
        long openIncidents = count("SELECT COUNT(*) FROM incidents WHERE status IN ('OPEN','IN_PROGRESS')");
        controls.add(control("IR-02", "Incidents are resolved within SLA",
                "CIS 17.4", "A.5.26", "Incident Response",
                "CRITICAL incidents resolved within 24 hours, HIGH within 72 hours.",
                breached.isEmpty() ? PASS : FAIL,
                breached.isEmpty() ? openIncidents + " open incidents, none past their SLA."
                        : breached.size() + " incidents are past their SLA.",
                breached, "Assign an analyst and resolve these incidents, or run a playbook."));

        // 11. Incident ownership: open incidents have an analyst or a team
        List<String> unowned = jdbc.queryForList("""
                SELECT 'INC-' || LPAD(id::text, 3, '0') || ' ' || title FROM incidents
                WHERE status IN ('OPEN','IN_PROGRESS') AND assigned_to_user_id IS NULL
                  AND assigned_team_id IS NULL
                ORDER BY created_at LIMIT 20""", String.class);
        controls.add(control("IR-03", "Every open incident has an owner",
                "CIS 17.1", "A.5.24", "Incident Response",
                "Open incidents are assigned to an analyst or a security team.",
                openIncidents == 0 ? NOT_APPLICABLE : unowned.isEmpty() ? PASS : WARNING,
                openIncidents == 0 ? "No open incidents." : unowned.size() + " open incidents have no owner.",
                unowned, "Assign an analyst or team in Incident Management."));

        // 12. Least privilege: admins are a minority of active users
        long active = count("SELECT COUNT(*) FROM users WHERE active = true");
        long admins = count("SELECT COUNT(*) FROM users WHERE active = true AND UPPER(role) = 'ADMIN'");
        boolean privilegeOk = active > 0 && admins >= 1 && admins * 2 <= active;
        controls.add(control("AM-01", "Least privilege for admin accounts",
                "CIS 5.4", "A.8.2", "Access Control",
                "At least one admin exists and admins are no more than half of active users.",
                active == 0 ? NOT_APPLICABLE : privilegeOk ? PASS : WARNING,
                admins + " admins out of " + active + " active users.",
                List.of(), "Give day-to-day users the Analyst or Viewer role."));

        // 13. Failed logins: brute-force indicator
        if (tableExists("audit_logs")) {
            List<String> attacked = jdbc.queryForList("""
                    SELECT user_email || ' (' || COUNT(*) || ' failed)' FROM audit_logs
                    WHERE action = 'LOGIN_FAILED' AND occurred_at >= ? AND user_email IS NOT NULL
                    GROUP BY user_email HAVING COUNT(*) >= 5""", String.class, since);
            controls.add(control("AM-02", "No brute-force login attempts",
                    "CIS 6.2", "A.8.5", "Access Control",
                    "No account had 5 or more failed sign-ins in the last 24 hours.",
                    attacked.isEmpty() ? PASS : FAIL,
                    attacked.isEmpty() ? "No accounts with repeated failed sign-ins."
                            : attacked.size() + " accounts had repeated failed sign-ins.",
                    attacked, "Check these accounts, reset passwords and review the Audit Trail."));
        }

        // Score and per-area summary
        int pass = 0, fail = 0, warn = 0, na = 0;
        Map<String, int[]> byArea = new LinkedHashMap<>();
        for (Map<String, Object> c : controls) {
            String s = (String) c.get("status");
            int[] area = byArea.computeIfAbsent((String) c.get("area"), k -> new int[2]);
            switch (s) {
                case PASS -> { pass++; area[0]++; area[1]++; }
                case FAIL -> { fail++; area[1]++; }
                case WARNING -> { warn++; area[1]++; }
                default -> na++;
            }
        }
        int applicable = pass + fail + warn;
        // A warning counts as half a pass
        int score = applicable == 0 ? 0 : (int) Math.round((pass + warn * 0.5) * 100.0 / applicable);

        List<Map<String, Object>> areas = new ArrayList<>();
        byArea.forEach((name, v) -> areas.add(Map.of("area", name, "passed", v[0], "total", v[1])));

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("generatedAt", OffsetDateTime.now());
        result.put("frameworks", List.of("CIS Controls v8", "ISO/IEC 27001:2022 Annex A"));
        result.put("score", score);
        result.put("rating", score >= 85 ? "Compliant" : score >= 60 ? "Partially compliant" : "Non-compliant");
        result.put("summary", Map.of("passed", pass, "failed", fail, "warnings", warn,
                "notApplicable", na, "total", controls.size()));
        result.put("areas", areas);
        result.put("controls", controls);
        result.put("assets", assetCompliance(agents));
        return result;
    }

    // ---------------------------------------------------------------- helpers

    private Map<String, Object> findingControl(List<AssetRow> agents, String id, String title,
                                               String cis, String iso, String area, String requirement,
                                               Set<String> checks, String checkPrefix, String fix) {
        if (agents.isEmpty()) {
            return control(id, title, cis, iso, area, requirement, NOT_APPLICABLE,
                    "No agent-reported assets yet.", List.of(), fix);
        }
        List<String> failing = new ArrayList<>();
        for (AssetRow a : agents) {
            List<String> hits = a.checks().stream()
                    .filter(c -> checks.contains(c) || (checkPrefix != null && c.startsWith(checkPrefix)))
                    .toList();
            if (!hits.isEmpty()) {
                failing.add(a.name() + (a.ip() != null ? " (" + a.ip() + ")" : "") + ": "
                        + String.join(", ", hits).replace('_', ' '));
            }
        }
        return control(id, title, cis, iso, area, requirement,
                failing.isEmpty() ? PASS : FAIL,
                (agents.size() - failing.size()) + " of " + agents.size() + " assets meet this control.",
                failing, fix);
    }

    private static Map<String, Object> control(String id, String title, String cis, String iso,
                                               String area, String requirement, String status,
                                               String evidence, List<String> affected, String fix) {
        Map<String, Object> c = new LinkedHashMap<>();
        c.put("id", id);
        c.put("title", title);
        c.put("cis", cis);
        c.put("iso", iso);
        c.put("area", area);
        c.put("requirement", requirement);
        c.put("status", status);
        c.put("evidence", evidence);
        c.put("affected", affected);
        c.put("recommendation", PASS.equals(status) || NOT_APPLICABLE.equals(status) ? null : fix);
        return c;
    }

    private List<Map<String, Object>> assetCompliance(List<AssetRow> agents) {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (AssetRow a : agents) {
            Map<String, Object> r = new LinkedHashMap<>();
            r.put("id", a.id());
            r.put("name", a.name());
            r.put("ipAddress", a.ip());
            r.put("lastSeen", a.lastSeen());
            r.put("patchStatus", a.patchStatus());
            r.put("failedChecks", new ArrayList<>(a.checks()));
            r.put("compliant", a.checks().stream().noneMatch(c -> !c.startsWith("disk_full_")));
            rows.add(r);
        }
        return rows;
    }

    private List<AssetRow> loadAssets() {
        return jdbc.query("""
                SELECT id, name, ip_address, agent_id, last_seen, patch_status, vulnerability_details
                FROM assets ORDER BY name""", (rs, i) -> {
            Set<String> checks = new LinkedHashSet<>();
            String details = rs.getString("vulnerability_details");
            if (details != null && !details.isBlank()) {
                try {
                    JsonNode node = JSON.readTree(details);
                    if (node.isArray()) {
                        for (JsonNode f : node) {
                            JsonNode check = f.get("check");
                            if (check != null) checks.add(check.asString());
                        }
                    }
                } catch (RuntimeException ignored) {
                    // unreadable findings count as none
                }
            }
            var ts = rs.getTimestamp("last_seen");
            return new AssetRow(rs.getString("id"), rs.getString("name"), rs.getString("ip_address"),
                    rs.getString("agent_id"), ts == null ? null : ts.toLocalDateTime(),
                    rs.getString("patch_status"), checks);
        });
    }

    private boolean tableExists(String table) {
        Boolean exists = jdbc.queryForObject("SELECT to_regclass(?) IS NOT NULL", Boolean.class, table);
        return Boolean.TRUE.equals(exists);
    }

    private long count(String sql, Object... args) {
        Long n = jdbc.queryForObject(sql, Long.class, args);
        return n == null ? 0 : n;
    }
}
