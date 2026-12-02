package com.example.demo.service;

import com.example.demo.entity.AlertSeverity;
import com.example.demo.entity.MonitorEvent;

import org.springframework.stereotype.Component;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * Decides whether a monitoring event should become an alert, and how serious it is.
 *
 * Each rule looks at a specific kind of event the Windows agent produces
 * (see system_monitor_script.py) and uses the agent's own findings in
 * details_json ("suspicious_reasons", "findings") to explain the alert.
 *
 * Ordinary activity (file saves, process starts without findings, network
 * connections, snapshots) never becomes an alert.
 *
 * groupKey: what the alert is "about" (a file, a user, a startup entry...).
 * AlertService folds repeats with the same rule + groupKey into one open alert.
 */
@Component
public class AlertRuleEngine {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    /** File findings that mean "an executable pretending to be a document". */
    private static final Set<String> DISGUISE_REASONS = Set.of(
            "double_extension_executable_disguised_as_document",
            "right_to_left_override_character_in_filename",
            "windows_executable_content_with_document_extension"
    );

    private static final Set<String> DEFENDER_PROTECTION_OFF = Set.of(
            "defender_realtime_protection_disabled",
            "defender_scanning_disabled",
            "defender_virus_scanning_disabled"
    );

    public Optional<AlertRuleMatch> evaluate(MonitorEvent event) {

        if (event == null) {
            return Optional.empty();
        }

        String category = normalize(event.getEventCategory());
        String eventType = lower(event.getEventType());
        String severity = normalize(event.getSeverity());
        JsonNode details = parseDetails(event.getDetailsJson());
        List<String> reasons = reasons(details);

        // ---- RULE 1: Honeypot activity (unchanged) ----
        if ("HONEYPOT".equals(category)) {
            String type = eventType.toUpperCase(Locale.ROOT);
            boolean sensitiveAccess =
                    type.contains("API_KEY")
                    || type.contains("SECRET")
                    || type.contains("TOKEN")
                    || type.contains("CREDENTIAL");

            if (sensitiveAccess) {
                return match("HONEYPOT_SENSITIVE_ACCESS",
                        "Critical Honeypot Activity",
                        "An interaction with a sensitive decoy resource was detected.",
                        AlertSeverity.CRITICAL, "honeypot:" + eventType + ":" + nz(event.getSourceIp()), null);
            }
            return match("HONEYPOT_INTERACTION",
                    "Honeypot Interaction Detected",
                    "A request interacted with the decoy honeypot service.",
                    AlertSeverity.HIGH, "honeypot:" + nz(event.getSourceIp()), null);
        }

        // ---- RULE 2: Microsoft Defender found a threat ----
        if (eventType.equals("defender_threat_detected") || eventType.equals("defender_threat_action_failed")) {
            return match("DEFENDER_THREAT",
                    "Microsoft Defender detected a threat",
                    eventType.equals("defender_threat_action_failed")
                            ? "Defender detected a threat but could not clean or quarantine it."
                            : "Defender reported a threat on this device.",
                    AlertSeverity.CRITICAL, "defender:" + nz(event.getFilePath()),
                    text(details, "threat_name", "ThreatName"));
        }
        if (eventType.equals("defender_threat_action_taken")) {
            return match("DEFENDER_THREAT_HANDLED",
                    "Microsoft Defender removed a threat",
                    "Defender detected a threat and took action. Check how it got onto the device.",
                    AlertSeverity.MEDIUM, "defender:" + nz(event.getFilePath()),
                    text(details, "threat_name", "ThreatName"));
        }

        // ---- RULE 3: Defender protection switched off ----
        if (DEFENDER_PROTECTION_OFF.contains(eventType)) {
            return match("DEFENDER_PROTECTION_DISABLED",
                    "Antivirus protection was turned off",
                    "Microsoft Defender real-time or scanning protection was disabled.",
                    AlertSeverity.HIGH, "defender-off:" + eventType, null);
        }

        // ---- RULE 4: Event log cleared (hiding tracks) ----
        if (eventType.equals("event_log_cleared") || eventType.equals("event_log_reset_or_cleared")) {
            return match("EVENT_LOG_CLEARED",
                    "Windows event log was cleared",
                    "Clearing logs is a common way to hide malicious activity.",
                    AlertSeverity.CRITICAL, "eventlog-cleared", null);
        }

        // ---- RULE 5 & 6: Suspicious files ----
        if (eventType.equals("suspicious_file_indicator")) {
            boolean disguised = reasons.stream()
                    .anyMatch(r -> DISGUISE_REASONS.stream().anyMatch(r::startsWith));
            if (disguised) {
                return match("DISGUISED_EXECUTABLE",
                        "Executable disguised as a document",
                        "A program file is pretending to be a document (e.g. invoice.pdf.exe). "
                                + "This is a common malware trick.",
                        AlertSeverity.CRITICAL, "file:" + lower(event.getFilePath()), explain(reasons));
            }
            return match("SUSPICIOUS_FILE",
                    "Suspicious file activity",
                    "A program or script appeared in a location often used by malware.",
                    fromAgentSeverity(severity, AlertSeverity.LOW),
                    "file:" + lower(event.getFilePath()), explain(reasons));
        }

        // ---- RULE 7: Suspicious process ----
        if (eventType.equals("process_created") && !reasons.isEmpty()) {
            return match("SUSPICIOUS_PROCESS",
                    "Suspicious program started",
                    "A process started with signs of misuse (unusual location or command line).",
                    fromAgentSeverity(severity, AlertSeverity.MEDIUM),
                    "process:" + lower(event.getFilePath()), explain(reasons));
        }

        // ---- RULE 8: New or changed startup entry (persistence) ----
        if (eventType.equals("startup_entry_added") || eventType.equals("startup_entry_changed")) {
            if (details.path("detected_at_monitor_start").asBoolean(false)) {
                return Optional.empty();   // existing entries found at first scan are not new
            }
            return match("STARTUP_PERSISTENCE",
                    "Program added to Windows startup",
                    "Something registered itself to run automatically at login.",
                    max(AlertSeverity.MEDIUM, fromAgentSeverity(severity, AlertSeverity.MEDIUM)),
                    "startup:" + lower(text(details, "entry")),
                    joinNonBlank(text(details, "command", "new"), explain(reasons)));
        }

        // ---- RULE 9: New Windows service installed ----
        if (eventType.equals("service_installed")) {
            return match("SERVICE_INSTALLED",
                    "New Windows service installed",
                    "A new background service was installed. Services run with high privileges.",
                    max(AlertSeverity.MEDIUM, fromAgentSeverity(severity, AlertSeverity.MEDIUM)),
                    "service:" + lower(text(details, "service")),
                    joinNonBlank(event.getFilePath(), explain(reasons)));
        }

        // ---- RULE 10: Login attacks ----
        if (eventType.equals("account_lockout")) {
            return match("ACCOUNT_LOCKOUT",
                    "User account locked out",
                    "Too many wrong passwords locked this account.",
                    AlertSeverity.HIGH, "user:" + lower(event.getUsername()), null);
        }
        if (eventType.equals("repeated_failed_logins")) {
            return match("REPEATED_FAILED_LOGINS",
                    "Repeated failed logins",
                    "Many failed login attempts in a short time (possible password guessing).",
                    fromAgentSeverity(severity, AlertSeverity.MEDIUM),
                    "logins:" + lower(event.getUsername()) + ":" + nz(event.getSourceIp()),
                    text(details, "reason"));
        }

        // ---- RULE 11: USB drive with suspicious files ----
        if (eventType.equals("removable_volume_scan_completed") && "HIGH".equals(severity)) {
            return match("REMOVABLE_MEDIA_SUSPICIOUS",
                    "Suspicious files on a USB drive",
                    "A scan of a removable drive found suspicious files.",
                    AlertSeverity.HIGH, "usb:" + lower(event.getFilePath()),
                    "suspicious files: " + details.path("suspicious_files").asString(""));
        }

        // ---- RULE 12: Weak security settings ----
        if (eventType.equals("security_posture_snapshot")
                && ("MEDIUM".equals(severity) || "HIGH".equals(severity))) {
            return match("SECURITY_POSTURE_WEAK",
                    "Weak security settings",
                    "A security setting check found a problem (e.g. firewall off, old updates).",
                    fromAgentSeverity(severity, AlertSeverity.MEDIUM), "posture",
                    explain(findings(details)));
        }

        // ---- Fallbacks for anything else the agent marks critical/high ----
        if ("CRITICAL".equals(severity)) {
            return match("CRITICAL_EVENT",
                    "Critical Security Event",
                    "A critical monitoring event requires immediate investigation.",
                    AlertSeverity.CRITICAL, "type:" + eventType + ":" + lower(event.getFilePath()),
                    explain(reasons));
        }
        if ("HIGH".equals(severity)) {
            return match("HIGH_SEVERITY_EVENT",
                    "High Severity Security Event",
                    "A high severity monitoring event requires investigation.",
                    AlertSeverity.HIGH, "type:" + eventType + ":" + lower(event.getFilePath()),
                    explain(reasons));
        }

        return Optional.empty();
    }

    // ---------------------------------------------------------------- helpers

    private static Optional<AlertRuleMatch> match(String ruleCode, String title, String description,
                                                  AlertSeverity severity, String groupKey, String explanation) {
        String key = groupKey == null ? null : groupKey.substring(0, Math.min(groupKey.length(), 500));
        return Optional.of(new AlertRuleMatch(ruleCode, title, description, severity, key,
                explanation == null || explanation.isBlank() ? null : explanation));
    }

    /** Agent severities: informational / low / medium / high (plus critical from other sources). */
    static AlertSeverity fromAgentSeverity(String normalizedSeverity, AlertSeverity fallback) {
        return switch (normalizedSeverity) {
            case "CRITICAL" -> AlertSeverity.CRITICAL;
            case "HIGH" -> AlertSeverity.HIGH;
            case "MEDIUM" -> AlertSeverity.MEDIUM;
            case "LOW" -> AlertSeverity.LOW;
            default -> fallback;
        };
    }

    static AlertSeverity max(AlertSeverity a, AlertSeverity b) {
        return a.ordinal() >= b.ordinal() ? a : b;
    }

    private static JsonNode parseDetails(String json) {
        if (json == null || json.isBlank()) {
            return JSON.createObjectNode();
        }
        try {
            JsonNode node = JSON.readTree(json);
            return node == null || !node.isObject() ? JSON.createObjectNode() : node;
        } catch (RuntimeException e) {
            return JSON.createObjectNode();
        }
    }

    /** Reasons the agent attached: "suspicious_reasons" (most collectors) or "reasons" (file heuristic). */
    private static List<String> reasons(JsonNode details) {
        List<String> out = new ArrayList<>();
        for (String field : List.of("suspicious_reasons", "reasons")) {
            for (JsonNode r : details.path(field)) {
                String reason = r.path("reason").asString("");
                if (!reason.isBlank()) out.add(reason + " (" + r.path("severity").asString("?") + ")");
            }
        }
        return out;
    }

    private static List<String> findings(JsonNode details) {
        List<String> out = new ArrayList<>();
        for (JsonNode f : details.path("findings")) {
            String reason = f.path("reason").asString("");
            if (!reason.isBlank()) out.add(reason + " (" + f.path("severity").asString("?") + ")");
        }
        return out;
    }

    private static String explain(List<String> reasons) {
        return reasons.isEmpty() ? null : "Why: " + String.join(", ", reasons);
    }

    private static String text(JsonNode details, String... fields) {
        for (String f : fields) {
            String v = details.path(f).asString("");
            if (!v.isBlank()) return v;
        }
        return "";
    }

    private static String joinNonBlank(String a, String b) {
        boolean hasA = a != null && !a.isBlank();
        boolean hasB = b != null && !b.isBlank();
        if (hasA && hasB) return a + " | " + b;
        return hasA ? a : hasB ? b : null;
    }

    private static String normalize(String value) {
        return value == null ? "" : value.trim().toUpperCase(Locale.ROOT);
    }

    private static String lower(String value) {
        return value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
    }

    private static String nz(String value) {
        return value == null ? "" : value;
    }

    // Need to keep the reason strings stable: the frontend and Knowledge Base may link on ruleCode.
    public record AlertRuleMatch(
            String ruleCode,
            String title,
            String description,
            AlertSeverity severity,
            String groupKey,
            String explanation
    ) {
    }
}
