package com.example.demo.service;

import com.example.demo.entity.Alert;
import com.example.demo.entity.AlertSeverity;
import com.example.demo.entity.AlertStatus;
import com.example.demo.entity.Asset;
import com.example.demo.entity.MonitorEvent;
import com.example.demo.repository.AlertRepository;
import com.example.demo.repository.AssetRepository;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.Optional;

@Service
public class AlertService {

    private static final Logger log = LoggerFactory.getLogger(AlertService.class);

    private final AlertRepository alertRepository;
    private final AlertRuleEngine alertRuleEngine;
    private final AssetRepository assetRepository;      // may be null in unit tests
    private final IncidentService incidentService;      // may be null in unit tests
    private final SettingsService settingsService;      // may be null in unit tests
    private final NotificationService notificationService; // may be null in unit tests
    private final RiskScoreService riskScoreService;       // may be null in unit tests

    @Autowired
    public AlertService(
            AlertRepository alertRepository,
            AlertRuleEngine alertRuleEngine,
            AssetRepository assetRepository,
            IncidentService incidentService,
            SettingsService settingsService,
            NotificationService notificationService,
            RiskScoreService riskScoreService) {

        this.alertRepository = alertRepository;
        this.alertRuleEngine = alertRuleEngine;
        this.assetRepository = assetRepository;
        this.incidentService = incidentService;
        this.settingsService = settingsService;
        this.notificationService = notificationService;
        this.riskScoreService = riskScoreService;
    }

    // Used by unit tests: rules and grouping only.
    public AlertService(
            AlertRepository alertRepository,
            AlertRuleEngine alertRuleEngine) {
        this(alertRepository, alertRuleEngine, null, null, null, null, null);
    }

    // Generate alert from monitoring event

    @Transactional
    public boolean evaluateAndCreate(MonitorEvent event) {

        if (event == null || event.getId() == null) {
            return false;
        }

        Optional<AlertRuleEngine.AlertRuleMatch> match =
                alertRuleEngine.evaluate(event);

        if (match.isEmpty()) {
            return false;
        }

        AlertRuleEngine.AlertRuleMatch rule = match.get();

        // Same problem still open? Count it on the existing alert instead of
        // creating a new one (e.g. the same suspicious file seen 20 times).
        if (rule.groupKey() != null) {
            Optional<Alert> open = alertRepository
                    .findFirstByRuleCodeAndGroupKeyAndStatusNotOrderByCreatedAtDesc(
                            rule.ruleCode(), rule.groupKey(), AlertStatus.RESOLVED);

            // Its incident was already resolved/closed: the old case is finished,
            // so close the old alert and treat this as a new occurrence.
            if (open.isPresent() && incidentService != null
                    && incidentService.hasFinishedIncident(open.get().getId())) {
                Alert old = open.get();
                old.setStatus(AlertStatus.RESOLVED);
                old.setResolvedAt(OffsetDateTime.now());
                alertRepository.save(old);
                open = Optional.empty();
            }

            if (open.isPresent()) {
                Alert existing = open.get();
                existing.setOccurrenceCount(existing.getOccurrenceCount() + 1);
                existing.setLastSeenAt(event.getTimestamp());
                existing.setLastMonitorEventId(event.getId());
                if (rule.severity().ordinal() > existing.getSeverity().ordinal()) {
                    existing.setSeverity(rule.severity());   // escalate, never downgrade
                }
                if (rule.explanation() != null) {
                    existing.setExplanation(rule.explanation());
                }
                alertRepository.save(existing);
                if (riskScoreService != null) {
                    riskScoreService.recalculateAfterCommit(existing.getAssetId());
                }
                // Repeat of an older HIGH/CRITICAL alert that has no incident yet
                // (e.g. raised before auto-incidents existed): open one now.
                autoCreateIncident(existing);
                return false;   // no new alert
            }
        }

        String deduplicationKey =
                rule.ruleCode() + ":" + event.getId();

        if (alertRepository.existsByDeduplicationKey(
                deduplicationKey)) {
            return false;
        }

        Alert alert = new Alert();

        alert.setMonitorEventId(event.getId());
        alert.setRuleCode(rule.ruleCode());
        alert.setDeduplicationKey(deduplicationKey);
        alert.setTitle(rule.title());
        alert.setDescription(rule.description());
        alert.setSeverity(rule.severity());
        alert.setStatus(AlertStatus.NEW);

        alert.setCategory(event.getEventCategory());
        alert.setSource(event.getSource());
        alert.setEventType(event.getEventType());
        alert.setSourceIp(event.getSourceIp());
        alert.setDomain(event.getDomain());
        alert.setEventTimestamp(event.getTimestamp());

        alert.setGroupKey(rule.groupKey());
        alert.setOccurrenceCount(1);
        alert.setLastSeenAt(event.getTimestamp());
        alert.setLastMonitorEventId(event.getId());
        alert.setExplanation(rule.explanation());

        // Link the alert to the computer it came from (Asset Inventory).
        attachAsset(alert, event);

        Alert saved = alertRepository.save(alert);

        if (riskScoreService != null) {
            riskScoreService.recalculateAfterCommit(saved.getAssetId());
        }

        if (notificationService != null) {
            notificationService.notifyAll(NotificationService.ALERT, saved.getSeverity().name(),
                    "New " + saved.getSeverity().name() + " alert: " + saved.getTitle(),
                    saved.getAssetName() != null
                            ? "On " + saved.getAssetName() + (saved.getSourceIp() != null ? " from " + saved.getSourceIp() : "")
                            : saved.getDescription(),
                    "Alert Engine", saved.getId());
        }

        // HIGH and CRITICAL alerts open an incident automatically, with a
        // recommended team. Lower ones stay alerts until an analyst escalates.
        autoCreateIncident(saved);

        return true;
    }

    private void attachAsset(Alert alert, MonitorEvent event) {
        if (assetRepository == null || event.getAgentId() == null
                || event.getAgentId().isBlank()) {
            return;
        }
        Optional<Asset> asset = assetRepository.findByAgentId(event.getAgentId().trim());
        asset.ifPresent(a -> {
            alert.setAssetId(a.getId());
            alert.setAssetName(a.getName());
            alert.setAssetIpAddress(a.getIpAddress());
            alert.setAssetProvider(a.getProvider());
        });
    }

    private void autoCreateIncident(Alert alert) {
        if (incidentService == null || alert.getSeverity() == null) {
            return;
        }
        // Level chosen by an Admin in Settings & Configuration (default HIGH, or OFF).
        String min = settingsService == null ? "HIGH" : settingsService.autoIncidentMinSeverity();
        if (min == null || alert.getSeverity().ordinal() < AlertSeverity.valueOf(min).ordinal()) {
            return;
        }
        Runnable create = () -> {
            try {
                incidentService.createFromAlertAutomatically(alert);
            } catch (RuntimeException e) {
                // Never lose the alert because of an incident problem.
                log.warn("Could not auto-create incident for alert {}: {}", alert.getId(), e.getMessage());
            }
        };
        // Create the incident only after the alert is committed, so the two
        // database transactions never wait on each other.
        if (org.springframework.transaction.support.TransactionSynchronizationManager.isSynchronizationActive()) {
            org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                    new org.springframework.transaction.support.TransactionSynchronization() {
                        @Override
                        public void afterCommit() {
                            create.run();
                        }
                    });
        } else {
            create.run();
        }
    }

    // Get alerts with optional status filter

    @Transactional(readOnly = true)
    public Page<Alert> getAlerts(
            AlertStatus status,
            Pageable pageable) {

        if (status == null) {
            return alertRepository
                    .findAllByOrderByCreatedAtDesc(pageable);
        }

        return alertRepository
                .findByStatusOrderByCreatedAtDesc(
                        status,
                        pageable
                );
    }

    // Filter by status and/or severity (either may be null)
    @Transactional(readOnly = true)
    public Page<Alert> getAlerts(
            AlertStatus status,
            AlertSeverity severity,
            Pageable pageable) {

        org.springframework.data.jpa.domain.Specification<Alert> spec = (root, query, cb) -> {
            java.util.List<jakarta.persistence.criteria.Predicate> where = new java.util.ArrayList<>();
            if (status != null) where.add(cb.equal(root.get("status"), status));
            if (severity != null) where.add(cb.equal(root.get("severity"), severity));
            if (query != null && !Long.class.equals(query.getResultType())) {
                query.orderBy(
                        cb.desc(cb.coalesce(root.<java.time.OffsetDateTime>get("lastSeenAt"),
                                root.<java.time.OffsetDateTime>get("createdAt"))),
                        cb.desc(root.get("id")));
            }
            return cb.and(where.toArray(new jakarta.persistence.criteria.Predicate[0]));
        };
        return alertRepository.findAll(spec, pageable);
    }

    // Counts across all stored alerts, for the Alert Management cards
    @Transactional(readOnly = true)
    public java.util.Map<String, Long> getStats() {
        java.util.Map<String, Long> stats = new java.util.LinkedHashMap<>();
        stats.put("total", alertRepository.count());
        for (AlertSeverity s : AlertSeverity.values()) {
            stats.put(s.name(), alertRepository.countBySeverity(s));
        }
        for (AlertStatus s : AlertStatus.values()) {
            stats.put(s.name(), alertRepository.countByStatus(s));
        }
        return stats;
    }

    // Get alert by ID

    @Transactional(readOnly = true)
    public Optional<Alert> getAlert(Long id) {
        return alertRepository.findById(id);
    }

    // Acknowledge alert

    @Transactional
    public Optional<Alert> acknowledgeAlert(Long id) {

        return alertRepository.findById(id).map(alert -> {

            if (alert.getStatus() == AlertStatus.NEW) {

                alert.setStatus(AlertStatus.ACKNOWLEDGED);
                alert.setAcknowledgedAt(OffsetDateTime.now());

                return alertRepository.save(alert);
            }

            return alert;
        });
    }

    // Resolve alert

    @Transactional
    public Optional<Alert> resolveAlert(Long id) {

        return alertRepository.findById(id).map(alert -> {

            if (alert.getStatus() != AlertStatus.RESOLVED) {

                alert.setStatus(AlertStatus.RESOLVED);
                alert.setResolvedAt(OffsetDateTime.now());

                return alertRepository.save(alert);
            }

            return alert;
        });
    }
}