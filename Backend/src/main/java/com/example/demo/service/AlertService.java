
package com.example.demo.service;

import com.example.demo.entity.Alert;
import com.example.demo.entity.AlertStatus;
import com.example.demo.entity.Asset;
import com.example.demo.entity.MonitorEvent;
import com.example.demo.repository.AlertRepository;
import com.example.demo.repository.AssetRepository;
import com.example.demo.repository.MonitorEventRepository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.OffsetDateTime;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class AlertService {

    private static final double CPU_THRESHOLD = 150.0;
    private static final double MEMORY_THRESHOLD = 30.0;
    private static final int SUSTAINED_MINUTES = 3;
    private static final long DEDUPLICATION_WINDOW_SECONDS = 300;

    private final AlertRepository alertRepository;
    private final AssetRepository assetRepository;
    private final MonitorEventRepository monitorEventRepository;
    private final AlertRuleEngine alertRuleEngine;
    private final IncidentService incidentService;

    public AlertService(
            AlertRepository alertRepository,
            AssetRepository assetRepository,
            MonitorEventRepository monitorEventRepository,
            AlertRuleEngine alertRuleEngine,
            IncidentService incidentService
    ) {
        this.alertRepository = alertRepository;
        this.assetRepository = assetRepository;
        this.monitorEventRepository = monitorEventRepository;
        this.alertRuleEngine = alertRuleEngine;
        this.incidentService = incidentService;
    }

    @Transactional
    public Optional<Alert> evaluateAndCreate(MonitorEvent event) {

        if (event == null || event.getId() == null) {
            return Optional.empty();
        }

        String category = normalize(event.getEventCategory());
        String eventType = normalize(event.getEventType());

        OffsetDateTime eventTime = event.getTimestamp() != null
                ? event.getTimestamp()
                : OffsetDateTime.now();

        long repeatedRequestCount = 0;

        if (category.equals("HONEYPOT")
                && event.getSourceIp() != null
                && !event.getSourceIp().isBlank()) {

            repeatedRequestCount =
                    monitorEventRepository
                            .countByEventCategoryAndSourceIpAndTimestampAfter(
                                    "HONEYPOT",
                                    event.getSourceIp(),
                                    eventTime.minusMinutes(5)
                            );
        }

        boolean cpuSustained = false;
        boolean memorySustained = false;

        if (eventType.equals("PROCESS_RESOURCE_SNAPSHOT")) {

            String processName = extractJsonValue(
                    event.getDetailsJson(),
                    "name"
            );

            String agentId = event.getAgentId();

            if (agentId != null && !agentId.isBlank()
                    && processName != null && !processName.isBlank()) {

                OffsetDateTime cutoff =
                        eventTime.minusMinutes(SUSTAINED_MINUTES);

                cpuSustained =
                        monitorEventRepository.hasSustainedHighMetric(
                                agentId,
                                processName,
                                "cpu_percent",
                                CPU_THRESHOLD,
                                cutoff,
                                eventTime
                        );

                memorySustained =
                        monitorEventRepository.hasSustainedHighMetric(
                                agentId,
                                processName,
                                "memory_percent",
                                MEMORY_THRESHOLD,
                                cutoff,
                                eventTime
                        );
            }
        }

        Optional<AlertRuleEngine.AlertRuleMatch> match =
                alertRuleEngine.evaluate(
                        event,
                        repeatedRequestCount,
                        cpuSustained,
                        memorySustained
                );

        if (match.isEmpty()) {
            return Optional.empty();
        }

        AlertRuleEngine.AlertRuleMatch rule = match.get();

        String deduplicationKey = createDeduplicationKey(
                rule.ruleCode(),
                event,
                eventTime
        );

        // Prevent duplicate alert creation.
        if (alertRepository.existsByDeduplicationKey(deduplicationKey)) {
            return Optional.empty();
        }

        Alert alert = new Alert();

        alert.setMonitorEventId(event.getId());

        // Connect alert with its registered asset.
        attachAssetDetails(alert, event);

        alert.setRuleCode(rule.ruleCode());
        alert.setDeduplicationKey(deduplicationKey);
        alert.setTitle(rule.title());
        alert.setDescription(rule.description());
        alert.setCategory(event.getEventCategory());
        alert.setSource(event.getSource());
        alert.setEventType(event.getEventType());
        alert.setSourceIp(event.getSourceIp());
        alert.setDomain(event.getDomain());
        alert.setSeverity(rule.severity());
        alert.setStatus(AlertStatus.NEW);
        alert.setEventTimestamp(eventTime);

        Alert savedAlert = alertRepository.save(alert);

        // Automatically create an incident for a new alert.
        incidentService.createFromAlert(savedAlert.getId(), null);

        return Optional.of(savedAlert);
    }

    /**
     * Finds the asset registered with the event's agentId.
     */
    private void attachAssetDetails(
            Alert alert,
            MonitorEvent event
    ) {

        if (alert == null || event == null) {
            return;
        }

        String agentId = event.getAgentId();

        if (agentId == null || agentId.isBlank()) {
            return;
        }

        assetRepository.findByAgentId(agentId.trim())
                .ifPresent(asset -> copyAssetDetails(alert, asset));
    }

    /**
     * Copies asset information into the alert.
     */
    private void copyAssetDetails(
            Alert alert,
            Asset asset
    ) {

        alert.setAssetId(asset.getId());
        alert.setAssetName(asset.getName());
        alert.setAssetIpAddress(asset.getIpAddress());
        alert.setAssetProvider(asset.getProvider());
    }

    /**
     * Links older alerts with assets when their event has a matching agentId.
     */
    private boolean backfillAssetDetails(Alert alert) {

        if (alert == null
                || alert.getAssetId() != null
                || alert.getMonitorEventId() == null) {
            return false;
        }

        Optional<MonitorEvent> event =
                monitorEventRepository.findById(
                        alert.getMonitorEventId()
                );

        if (event.isEmpty()) {
            return false;
        }

        String agentId = event.get().getAgentId();

        if (agentId == null || agentId.isBlank()) {
            return false;
        }

        Optional<Asset> asset =
                assetRepository.findByAgentId(agentId.trim());

        if (asset.isEmpty()) {
            return false;
        }

        copyAssetDetails(alert, asset.get());

        alertRepository.save(alert);

        return true;
    }

    @Transactional
    public Page<Alert> getAlerts(
            AlertStatus status,
            Pageable pageable
    ) {

        Page<Alert> alerts = status == null
                ? alertRepository.findAllByOrderByCreatedAtDesc(pageable)
                : alertRepository.findByStatusOrderByCreatedAtDesc(
                        status,
                        pageable
                );

        alerts.getContent().forEach(this::backfillAssetDetails);

        return alerts;
    }

    @Transactional
    public Optional<Alert> getAlert(Long id) {

        Optional<Alert> alert = alertRepository.findById(id);

        alert.ifPresent(this::backfillAssetDetails);

        return alert;
    }

    @Transactional
    public Optional<Alert> acknowledgeAlert(Long id) {

        return alertRepository.findById(id).map(alert -> {

            if (alert.getStatus() == AlertStatus.NEW) {

                alert.setStatus(AlertStatus.ACKNOWLEDGED);
                alert.setAcknowledgedAt(OffsetDateTime.now());
            }

            return alertRepository.save(alert);
        });
    }

    @Transactional
    public Optional<Alert> resolveAlert(Long id) {

        return alertRepository.findById(id).map(alert -> {

            alert.setStatus(AlertStatus.RESOLVED);

            if (alert.getResolvedAt() == null) {
                alert.setResolvedAt(OffsetDateTime.now());
            }

            return alertRepository.save(alert);
        });
    }

    /**
     * Creates a deduplication key for each alert rule.
     *
     * Suspicious file activity:
     * Same agent + same rule + same 5-minute time bucket
     * produces only one alert.
     */
    private String createDeduplicationKey(
            String ruleCode,
            MonitorEvent event,
            OffsetDateTime eventTime
    ) {

        // Honeypot repeated IP deduplication.
        if (ruleCode.equals("HONEYPOT_REPEATED_IP")) {

            String ipHash = sha256(
                    event.getSourceIp() == null
                            ? "unknown"
                            : event.getSourceIp()
            );

            long bucket = eventTime.toEpochSecond()
                    / DEDUPLICATION_WINDOW_SECONDS;

            return ruleCode + ":" + ipHash + ":" + bucket;
        }

        // Sustained CPU and memory alert deduplication.
        if (ruleCode.equals("HIGH_PROCESS_CPU")
                || ruleCode.equals("HIGH_PROCESS_MEMORY")) {

            String processName = extractJsonValue(
                    event.getDetailsJson(),
                    "name"
            );

            String identity = String.valueOf(event.getAgentId())
                    + ":" + String.valueOf(processName);

            long bucket = eventTime.toEpochSecond()
                    / DEDUPLICATION_WINDOW_SECONDS;

            return ruleCode + ":" + sha256(identity) + ":" + bucket;
        }

        // Suspicious file activity deduplication.
        if (ruleCode.equals("SUSPICIOUS_FILE_ACTIVITY")) {

            String identity = event.getAgentId();

            if (identity == null || identity.isBlank()) {
                identity = event.getSourceIp();
            }

            if (identity == null || identity.isBlank()) {
                identity = event.getDomain();
            }

            // Do not suppress events without a reliable identity.
            if (identity == null || identity.isBlank()) {
                return ruleCode + ":" + event.getId();
            }

            long bucket = eventTime.toEpochSecond()
                    / DEDUPLICATION_WINDOW_SECONDS;

            return ruleCode + ":"
                    + sha256(identity.trim())
                    + ":" + bucket;
        }

        // Default: one alert per monitoring event.
        return ruleCode + ":" + event.getId();
    }

    /**
     * Generates SHA-256 hash.
     */
    private String sha256(String value) {

        try {

            MessageDigest digest =
                    MessageDigest.getInstance("SHA-256");

            return HexFormat.of().formatHex(
                    digest.digest(
                            value.getBytes(StandardCharsets.UTF_8)
                    )
            );

        } catch (Exception exception) {

            throw new IllegalStateException(
                    "Unable to generate deduplication key",
                    exception
            );
        }
    }

    private String normalize(String value) {

        return value == null
                ? ""
                : value.trim().toUpperCase(Locale.ROOT);
    }

    private String extractJsonValue(String json, String key) {

        if (json == null || json.isBlank()) {
            return "";
        }

        Pattern pattern = Pattern.compile(
                "\"" + Pattern.quote(key)
                        + "\"\\s*:\\s*\"([^\"]*)\""
        );

        Matcher matcher = pattern.matcher(json);

        if (matcher.find()) {
            return matcher.group(1);
        }

        return "";
    }
}
