package com.example.demo.service;

import com.example.demo.entity.SystemSetting;
import com.example.demo.entity.UserSettings;
import com.example.demo.repository.SystemSettingRepository;
import com.example.demo.repository.UserSettingsRepository;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Personal preferences and organisation-wide settings. Every system setting
 * here is read by the code that it controls, so changing it has a real effect.
 */
@Service
public class SettingsService {

    public static final String AUTO_INCIDENT_MIN_SEVERITY = "autoIncidentMinSeverity";
    public static final String ALLOW_SELF_REGISTRATION = "allowSelfRegistration";
    public static final String NOTIFICATION_RETENTION_DAYS = "notificationRetentionDays";

    public static final List<String> SEVERITIES = List.of("LOW", "MEDIUM", "HIGH", "CRITICAL");

    public static final List<String> LANDING_MODULES = List.of(
            "Dashboard / Overview", "Incident Management", "Alert Engine",
            "Honeypot Monitoring", "Vulnerability Scanner", "Asset Inventory",
            "System Activity Monitoring", "Log Management (SIEM)", "Playbook Automation",
            "Compliance Manager", "Report Generator", "Notification Service",
            "Risk Scoring Engine", "Knowledge Base");

    private static final Map<String, String> DEFAULTS = Map.of(
            AUTO_INCIDENT_MIN_SEVERITY, "HIGH",
            ALLOW_SELF_REGISTRATION, "true",
            NOTIFICATION_RETENTION_DAYS, "30");

    /** Used until an Admin saves the setting. ALLOW_SELF_REGISTRATION=false closes sign-up on public servers. */
    private final boolean selfRegistrationDefault;

    private final UserSettingsRepository userSettingsRepository;
    private final SystemSettingRepository systemSettingRepository;

    public SettingsService(UserSettingsRepository userSettingsRepository,
                           SystemSettingRepository systemSettingRepository,
                           @Value("${allow.self.registration:true}") boolean selfRegistrationDefault) {
        this.selfRegistrationDefault = selfRegistrationDefault;
        this.userSettingsRepository = userSettingsRepository;
        this.systemSettingRepository = systemSettingRepository;
    }

    // ---------------- personal preferences ----------------

    /** Stored preferences, or defaults (not saved) for a user who never changed them. */
    @Transactional(readOnly = true)
    public UserSettings forUser(Long userId) {
        return userSettingsRepository.findByUserId(userId).orElseGet(() -> {
            UserSettings s = new UserSettings();
            s.setUserId(userId);
            return s;
        });
    }

    @Transactional
    public UserSettings updateUserSettings(Long userId, Map<String, Object> body) {
        UserSettings s = userSettingsRepository.findByUserId(userId).orElseGet(() -> {
            UserSettings n = new UserSettings();
            n.setUserId(userId);
            return n;
        });

        if (body.containsKey("notifyAlerts")) s.setNotifyAlerts(bool(body.get("notifyAlerts")));
        if (body.containsKey("notifyIncidents")) s.setNotifyIncidents(bool(body.get("notifyIncidents")));
        if (body.containsKey("notifyAssignments")) s.setNotifyAssignments(bool(body.get("notifyAssignments")));
        if (body.containsKey("notifySystem")) s.setNotifySystem(bool(body.get("notifySystem")));

        if (body.containsKey("minSeverity")) {
            String sev = String.valueOf(body.get("minSeverity")).trim().toUpperCase(Locale.ROOT);
            if (!SEVERITIES.contains(sev)) {
                throw new IllegalArgumentException("Minimum severity must be one of " + SEVERITIES);
            }
            s.setMinSeverity(sev);
        }
        if (body.containsKey("landingModule")) {
            String module = String.valueOf(body.get("landingModule")).trim();
            if (!LANDING_MODULES.contains(module)) {
                throw new IllegalArgumentException("Unknown start page: " + module);
            }
            s.setLandingModule(module);
        }
        s.setUpdatedAt(OffsetDateTime.now());
        return userSettingsRepository.save(s);
    }

    // ---------------- system settings ----------------

    @Transactional(readOnly = true)
    public Map<String, Object> systemSettings() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put(AUTO_INCIDENT_MIN_SEVERITY, raw(AUTO_INCIDENT_MIN_SEVERITY));
        out.put(ALLOW_SELF_REGISTRATION, Boolean.parseBoolean(raw(ALLOW_SELF_REGISTRATION)));
        out.put(NOTIFICATION_RETENTION_DAYS, Integer.parseInt(raw(NOTIFICATION_RETENTION_DAYS)));

        SystemSetting latest = systemSettingRepository.findAll().stream()
                .filter(x -> x.getUpdatedAt() != null)
                .max((a, b) -> a.getUpdatedAt().compareTo(b.getUpdatedAt()))
                .orElse(null);
        out.put("lastUpdatedBy", latest == null ? null : latest.getUpdatedBy());
        out.put("lastUpdatedAt", latest == null ? null : latest.getUpdatedAt());
        return out;
    }

    @Transactional
    public Map<String, Object> updateSystemSettings(Map<String, Object> body, String actorEmail) {
        if (body.containsKey(AUTO_INCIDENT_MIN_SEVERITY)) {
            String v = String.valueOf(body.get(AUTO_INCIDENT_MIN_SEVERITY)).trim().toUpperCase(Locale.ROOT);
            if (!Set.of("MEDIUM", "HIGH", "CRITICAL", "OFF").contains(v)) {
                throw new IllegalArgumentException("Auto-incident level must be MEDIUM, HIGH, CRITICAL or OFF");
            }
            put(AUTO_INCIDENT_MIN_SEVERITY, v, actorEmail);
        }
        if (body.containsKey(ALLOW_SELF_REGISTRATION)) {
            put(ALLOW_SELF_REGISTRATION, String.valueOf(bool(body.get(ALLOW_SELF_REGISTRATION))), actorEmail);
        }
        if (body.containsKey(NOTIFICATION_RETENTION_DAYS)) {
            int days;
            try {
                days = Integer.parseInt(String.valueOf(body.get(NOTIFICATION_RETENTION_DAYS)).trim());
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("Retention must be a whole number of days");
            }
            if (days < 1 || days > 365) {
                throw new IllegalArgumentException("Retention must be between 1 and 365 days");
            }
            put(NOTIFICATION_RETENTION_DAYS, String.valueOf(days), actorEmail);
        }
        return systemSettings();
    }

    /** Lowest alert severity that opens an incident automatically, or null when turned off. */
    @Transactional(readOnly = true)
    public String autoIncidentMinSeverity() {
        String v = raw(AUTO_INCIDENT_MIN_SEVERITY);
        return "OFF".equals(v) ? null : v;
    }

    @Transactional(readOnly = true)
    public boolean selfRegistrationAllowed() {
        return Boolean.parseBoolean(raw(ALLOW_SELF_REGISTRATION));
    }

    @Transactional(readOnly = true)
    public int notificationRetentionDays() {
        try {
            return Integer.parseInt(raw(NOTIFICATION_RETENTION_DAYS));
        } catch (NumberFormatException e) {
            return 30;
        }
    }

    private String raw(String key) {
        return systemSettingRepository.findById(key)
                .map(SystemSetting::getValue)
                .orElseGet(() -> ALLOW_SELF_REGISTRATION.equals(key)
                        ? String.valueOf(selfRegistrationDefault)
                        : DEFAULTS.get(key));
    }

    private void put(String key, String value, String actorEmail) {
        SystemSetting s = systemSettingRepository.findById(key).orElseGet(() -> {
            SystemSetting n = new SystemSetting();
            n.setKey(key);
            return n;
        });
        s.setValue(value);
        s.setUpdatedBy(actorEmail);
        s.setUpdatedAt(OffsetDateTime.now());
        systemSettingRepository.save(s);
    }

    private static boolean bool(Object o) {
        if (o instanceof Boolean b) return b;
        String v = String.valueOf(o).trim().toLowerCase(Locale.ROOT);
        if (v.equals("true") || v.equals("false")) return Boolean.parseBoolean(v);
        throw new IllegalArgumentException("Expected true or false");
    }
}
