package com.example.demo.service;

import com.example.demo.entity.AlertSeverity;
import com.example.demo.entity.MonitorEvent;

import org.junit.jupiter.api.Test;

import java.time.OffsetDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

/** Plain unit tests: no database or Spring context needed. */
class AlertRuleEngineTest {

    private final AlertRuleEngine engine = new AlertRuleEngine();

    private static MonitorEvent event(String category, String type, String severity,
                                      String path, String detailsJson) {
        MonitorEvent e = new MonitorEvent();
        e.setTimestamp(OffsetDateTime.now());
        e.setEventCategory(category);
        e.setEventType(type);
        e.setSource("test");
        e.setSeverity(severity);
        e.setFilePath(path);
        e.setDetailsJson(detailsJson);
        return e;
    }

    @Test
    void ordinaryFileEventDoesNotAlert() {
        assertTrue(engine.evaluate(event("file", "file_created", "informational",
                "C:\\Users\\me\\Downloads\\notes.txt", "{}")).isEmpty());
    }

    @Test
    void resourceSnapshotDoesNotAlert() {
        assertTrue(engine.evaluate(event("process", "process_resource_snapshot", "informational",
                null, "{}")).isEmpty());
    }

    @Test
    void mediumEventWithoutRuleDoesNotAlert() {
        assertTrue(engine.evaluate(event("system", "unexpected_shutdown", "medium", null, "{}")).isEmpty());
    }

    @Test
    void disguisedExecutableIsCritical() {
        var m = engine.evaluate(event("security", "suspicious_file_indicator", "high",
                "C:\\Users\\me\\Downloads\\invoice.pdf.exe",
                "{\"reasons\":[{\"reason\":\"double_extension_executable_disguised_as_document\",\"severity\":\"high\"}]}"))
                .orElseThrow();
        assertEquals("DISGUISED_EXECUTABLE", m.ruleCode());
        assertEquals(AlertSeverity.CRITICAL, m.severity());
        assertEquals("file:c:\\users\\me\\downloads\\invoice.pdf.exe", m.groupKey());
        assertTrue(m.explanation().contains("double_extension"));
    }

    @Test
    void scriptInDownloadsIsLowSuspiciousFile() {
        var m = engine.evaluate(event("security", "suspicious_file_indicator", "low",
                "C:\\Users\\me\\Downloads\\setup.ps1",
                "{\"reasons\":[{\"reason\":\"executable_or_script_in_downloads_directory\",\"severity\":\"low\"}]}"))
                .orElseThrow();
        assertEquals("SUSPICIOUS_FILE", m.ruleCode());
        assertEquals(AlertSeverity.LOW, m.severity());
    }

    @Test
    void suspiciousProcessUsesAgentSeverity() {
        var m = engine.evaluate(event("process", "process_created", "high",
                "C:\\Users\\me\\AppData\\Local\\Temp\\svchost.exe",
                "{\"suspicious_reasons\":[{\"reason\":\"system_process_name_running_from_unexpected_location\",\"severity\":\"high\"}]}"))
                .orElseThrow();
        assertEquals("SUSPICIOUS_PROCESS", m.ruleCode());
        assertEquals(AlertSeverity.HIGH, m.severity());
    }

    @Test
    void normalProcessStartDoesNotAlert() {
        assertTrue(engine.evaluate(event("process", "process_created", "informational",
                "C:\\Windows\\System32\\notepad.exe", "{}")).isEmpty());
    }

    @Test
    void newStartupEntryIsAtLeastMedium() {
        var m = engine.evaluate(event("security", "startup_entry_added", "medium", null,
                "{\"entry\":\"HKCU\\\\Run::Updater\",\"command\":\"C:\\\\x\\\\u.exe\",\"detected_at_monitor_start\":false}"))
                .orElseThrow();
        assertEquals("STARTUP_PERSISTENCE", m.ruleCode());
        assertEquals(AlertSeverity.MEDIUM, m.severity());
        assertEquals("startup:hkcu\\run::updater", m.groupKey());
    }

    @Test
    void startupEntriesFoundAtFirstScanDoNotAlert() {
        assertTrue(engine.evaluate(event("security", "startup_entry_added", "medium", null,
                "{\"entry\":\"HKCU\\\\Run::OneDrive\",\"detected_at_monitor_start\":true}")).isEmpty());
    }

    @Test
    void eventLogClearedIsCritical() {
        assertEquals(AlertSeverity.CRITICAL, engine.evaluate(
                event("security", "event_log_cleared", "high", null, "{}")).orElseThrow().severity());
    }

    @Test
    void defenderThreatIsCriticalAndHandledThreatIsMedium() {
        assertEquals(AlertSeverity.CRITICAL, engine.evaluate(
                event("security", "defender_threat_detected", "high", "C:\\bad.exe", "{}")).orElseThrow().severity());
        assertEquals(AlertSeverity.MEDIUM, engine.evaluate(
                event("security", "defender_threat_action_taken", "medium", "C:\\bad.exe", "{}")).orElseThrow().severity());
    }

    @Test
    void unknownHighEventStillAlertsAsHigh() {
        var m = engine.evaluate(event("system", "something_new", "high", null, "{}")).orElseThrow();
        assertEquals("HIGH_SEVERITY_EVENT", m.ruleCode());
        assertEquals(AlertSeverity.HIGH, m.severity());
    }

    @Test
    void honeypotRulesUnchanged() {
        assertEquals(AlertSeverity.CRITICAL, engine.evaluate(
                event("honeypot", "API_KEY_ACCESS", "high", null, "{}")).orElseThrow().severity());
        assertEquals(AlertSeverity.HIGH, engine.evaluate(
                event("honeypot", "LOGIN_PAGE_VISIT", "low", null, "{}")).orElseThrow().severity());
    }

    @Test
    void brokenDetailsJsonDoesNotCrash() {
        Optional<AlertRuleEngine.AlertRuleMatch> m = engine.evaluate(
                event("security", "suspicious_file_indicator", "medium", "C:\\x.bat", "{not json"));
        assertEquals("SUSPICIOUS_FILE", m.orElseThrow().ruleCode());
    }
}
