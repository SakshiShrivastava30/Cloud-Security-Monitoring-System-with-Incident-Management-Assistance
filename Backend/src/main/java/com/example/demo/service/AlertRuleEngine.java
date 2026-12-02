package com.example.demo.service;

import com.example.demo.entity.MonitorEvent;
import com.example.demo.entity.AlertSeverity;
import org.springframework.stereotype.Component;

import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Component
public class AlertRuleEngine {

    public Optional<AlertRuleMatch> evaluate(MonitorEvent event) {
        return evaluate(event, 0, false, false);
    }

    public Optional<AlertRuleMatch> evaluate(
            MonitorEvent event,
            long repeatedRequestCount
    ) {
        return evaluate(event, repeatedRequestCount, false, false);
    }

    public Optional<AlertRuleMatch> evaluate(
            MonitorEvent event,
            long repeatedRequestCount,
            boolean cpuSustained,
            boolean memorySustained
    ) {

        if (event == null) {
            return Optional.empty();
        }

        String category = normalize(event.getEventCategory());
        String eventType = normalize(event.getEventType());
        String severity = normalize(event.getSeverity());
        String details = event.getDetailsJson() == null
                ? ""
                : event.getDetailsJson().toLowerCase(Locale.ROOT);

        // HONEYPOT: Sensitive information access
        if (category.equals("HONEYPOT")
                && (eventType.contains("API_KEY")
                || eventType.contains("SECRET")
                || eventType.contains("TOKEN")
                || eventType.contains("CREDENTIAL"))) {

            return Optional.of(new AlertRuleMatch(
                    "HONEYPOT_SENSITIVE_ACCESS",
                    "Sensitive Honeypot Access Detected",
                    "A request attempted to access a sensitive API key, secret, token or credential endpoint.",
                    AlertSeverity.CRITICAL
            ));
        }

        // HONEYPOT: Repeated requests
        if (category.equals("HONEYPOT") && repeatedRequestCount >= 10) {

            return Optional.of(new AlertRuleMatch(
                    "HONEYPOT_REPEATED_IP",
                    "Repeated Honeypot Requests",
                    "The same source IP generated 10 or more Honeypot requests within 5 minutes.",
                    AlertSeverity.CRITICAL
            ));
        }

        // HONEYPOT: Normal interaction
        if (category.equals("HONEYPOT")) {

            return Optional.of(new AlertRuleMatch(
                    "HONEYPOT_INTERACTION",
                    "Honeypot Interaction Detected",
                    "A user or remote source interacted with the Honeypot endpoint.",
                    AlertSeverity.HIGH
            ));
        }

        // Sustained high CPU
        if (eventType.equals("PROCESS_RESOURCE_SNAPSHOT")
                && cpuSustained) {

            return Optional.of(new AlertRuleMatch(
                    "HIGH_PROCESS_CPU",
                    "High Process CPU Usage",
                    "A process has maintained CPU usage above 150% for approximately 3 minutes.",
                    AlertSeverity.HIGH
            ));
        }

        // Sustained high memory
        if (eventType.equals("PROCESS_RESOURCE_SNAPSHOT")
                && memorySustained) {

            return Optional.of(new AlertRuleMatch(
                    "HIGH_PROCESS_MEMORY",
                    "High Process Memory Usage",
                    "A process has maintained memory usage above 30% for approximately 3 minutes.",
                    AlertSeverity.HIGH
            ));
        }

        // Suspicious file indicator
        if (eventType.equals("SUSPICIOUS_FILE_INDICATOR")) {

            return Optional.of(new AlertRuleMatch(
                    "SUSPICIOUS_FILE_ACTIVITY",
                    "Suspicious File Activity",
                    "The monitoring agent detected a file activity indicator that requires investigation.",
                    severity.equals("HIGH") || severity.equals("CRITICAL")
                            ? parseSeverity(severity)
                            : AlertSeverity.LOW
            ));
        }

        // Suspicious listening ports
        if (eventType.equals("LISTENING_PORT_OPENED")) {

            String port = extractJsonValue(details, "local_port");

            if (isRiskyPort(port)) {
                return Optional.of(new AlertRuleMatch(
                        "SUSPICIOUS_LISTENING_PORT",
                        "Suspicious Listening Port",
                        "A process opened a listening port commonly associated with suspicious activity. Port: "
                                + port,
                        AlertSeverity.MEDIUM
                ));
            }
        }

        // Suspicious process names
        if (eventType.equals("PROCESS_CREATED")) {

            String processName = extractJsonValue(details, "name");

            if (isSuspiciousProcess(processName)) {
                return Optional.of(new AlertRuleMatch(
                        "SUSPICIOUS_PROCESS_CREATED",
                        "Suspicious Process Detected",
                        "A potentially suspicious process was created: " + processName,
                        AlertSeverity.HIGH
                ));
            }
        }

        // Generic critical event
        if (severity.equals("CRITICAL")) {
            return Optional.of(new AlertRuleMatch(
                    "CRITICAL_EVENT",
                    "Critical Security Event",
                    "A critical monitoring event was detected.",
                    AlertSeverity.CRITICAL
            ));
        }

        // Generic high event
        if (severity.equals("HIGH")) {
            return Optional.of(new AlertRuleMatch(
                    "HIGH_SEVERITY_EVENT",
                    "High Severity Security Event",
                    "A high-severity monitoring event was detected.",
                    AlertSeverity.HIGH
            ));
        }

        return Optional.empty();
    }

    private String normalize(String value) {
        return value == null
                ? ""
                : value.trim().toUpperCase(Locale.ROOT);
    }

    private AlertSeverity parseSeverity(String severity) {
        try {
            return AlertSeverity.valueOf(normalize(severity));
        } catch (IllegalArgumentException exception) {
            return AlertSeverity.LOW;
        }
    }

    private String extractJsonValue(String json, String key) {
        if (json == null || json.isBlank()) {
            return "";
        }

        Pattern pattern = Pattern.compile(
                "\"" + Pattern.quote(key) + "\"\\s*:\\s*(\"([^\"]*)\"|([0-9.]+))"
        );

        Matcher matcher = pattern.matcher(json);

        if (matcher.find()) {
            return matcher.group(2) != null
                    ? matcher.group(2)
                    : matcher.group(3);
        }

        return "";
    }

    private boolean isRiskyPort(String portValue) {
        try {
            int port = Integer.parseInt(portValue);

            return port == 1337
                    || port == 4444
                    || port == 5555
                    || port == 6667
                    || port == 12345
                    || port == 31337;

        } catch (NumberFormatException exception) {
            return false;
        }
    }

    private boolean isSuspiciousProcess(String processName) {
        if (processName == null) {
            return false;
        }

        String name = processName.toLowerCase(Locale.ROOT);

        return name.contains("mimikatz")
                || name.contains("procdump")
                || name.contains("psexec")
                || name.equals("nc.exe")
                || name.equals("ncat.exe")
                || name.contains("netcat")
                || name.contains("lazagne")
                || name.contains("rubeus")
                || name.contains("meterpreter");
    }

    public record AlertRuleMatch(
            String ruleCode,
            String title,
            String description,
            AlertSeverity severity
    ) {
    }
}