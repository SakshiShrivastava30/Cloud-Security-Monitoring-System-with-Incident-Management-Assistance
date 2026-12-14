package com.example.demo.service;

import com.example.demo.entity.Alert;
import com.example.demo.entity.AlertSeverity;
import com.example.demo.entity.AlertStatus;
import com.example.demo.entity.Asset;
import com.example.demo.entity.Incident;
import com.example.demo.entity.RiskScoreHistory;
import com.example.demo.repository.AlertRepository;
import com.example.demo.repository.AssetRepository;
import com.example.demo.repository.IncidentRepository;
import com.example.demo.repository.RiskScoreHistoryRepository;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Risk Scoring Engine. The scoring model is Bhuvan's:
 *
 *   threat        (0-40)  open alerts on the asset, weighted by the Knowledge
 *                         Base risk weight, severity and how often they repeat;
 *                         resolved alerts fade out over 24 hours
 *   incidents     (0-25)  incidents from those alerts, by priority and status
 *   criticality   (0-20)  how important the asset is
 *   vulnerability (0-10)  number of known weaknesses
 *   patch status  (0-5)   Patched / Pending / Outdated
 *
 * Scores are recalculated automatically (every 2 minutes and right after a
 * new alert on the asset), stored on the asset, and kept as history.
 */
@Service
public class RiskScoreService {

    private static final Logger log = LoggerFactory.getLogger(RiskScoreService.class);

    public static final double MAX_THREAT = 40;
    public static final double MAX_INCIDENT = 25;
    public static final double MAX_CRITICALITY = 20;
    public static final double MAX_VULNERABILITY = 10;
    public static final double MAX_PATCH = 5;

    private final AssetRepository assetRepository;
    private final AlertRepository alertRepository;
    private final IncidentRepository incidentRepository;
    private final KnowledgeBaseService knowledgeBaseService;
    private final RiskScoreHistoryRepository historyRepository;
    private final NotificationService notificationService;
    private final TransactionTemplate tx;

    public RiskScoreService(AssetRepository assetRepository,
                            AlertRepository alertRepository,
                            IncidentRepository incidentRepository,
                            KnowledgeBaseService knowledgeBaseService,
                            RiskScoreHistoryRepository historyRepository,
                            NotificationService notificationService,
                            PlatformTransactionManager transactionManager) {
        this.assetRepository = assetRepository;
        this.alertRepository = alertRepository;
        this.incidentRepository = incidentRepository;
        this.knowledgeBaseService = knowledgeBaseService;
        this.historyRepository = historyRepository;
        this.notificationService = notificationService;
        this.tx = new TransactionTemplate(transactionManager);
        this.tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    // =====================================================================
    // Public API
    // =====================================================================

    public static String level(int score) {
        if (score >= 85) return "CRITICAL";
        if (score >= 70) return "HIGH";
        if (score >= 40) return "MEDIUM";
        return "LOW";
    }

    /** Recalculate, store and return one asset's score with its breakdown. */
    public Map<String, Object> recalculate(String assetId) {
        Map<String, Object> result = tx.execute(status -> {
            Asset asset = assetRepository.findById(assetId)
                    .orElseThrow(() -> new IllegalArgumentException("Asset not found"));
            return store(asset, calculate(asset));
        });
        return result;
    }

    /** Recalculate every asset; returns them highest risk first. */
    public List<Map<String, Object>> recalculateAll() {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Asset a : assetRepository.findAll()) {
            try {
                out.add(recalculate(a.getId()));
            } catch (RuntimeException e) {
                log.warn("Risk score of asset {} failed: {}", a.getId(), e.getMessage());
            }
        }
        out.sort(Comparator.comparing((Map<String, Object> m) -> (Integer) m.get("score")).reversed());
        return out;
    }

    /** Called by the alert engine: recalculate once the new alert is committed. */
    public void recalculateAfterCommit(String assetId) {
        if (assetId == null || assetId.isBlank()) return;
        Runnable task = () -> {
            try {
                recalculate(assetId);
            } catch (RuntimeException e) {
                log.warn("Risk score of asset {} failed: {}", assetId, e.getMessage());
            }
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    task.run();
                }
            });
        } else {
            task.run();
        }
    }

    /** Score history of one asset for the trend chart. */
    public List<Map<String, Object>> history(String assetId, int days) {
        OffsetDateTime after = OffsetDateTime.now().minusDays(Math.max(1, Math.min(days, 30)));
        return historyRepository.findByAssetIdAndRecordedAtAfterOrderByRecordedAtAsc(assetId, after)
                .stream()
                .map(h -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("score", h.getScore());
                    m.put("recordedAt", h.getRecordedAt());
                    return m;
                })
                .toList();
    }

    @Scheduled(initialDelay = 30_000, fixedDelay = 120_000)
    public void scheduledRecalculation() {
        recalculateAll();
        try {
            tx.executeWithoutResult(s -> historyRepository.deleteOlderThan(OffsetDateTime.now().minusDays(30)));
        } catch (RuntimeException e) {
            log.warn("Risk history clean-up failed: {}", e.getMessage());
        }
    }

    // =====================================================================
    // Calculation (no database writes)
    // =====================================================================

    private Map<String, Object> calculate(Asset asset) {
        List<Alert> alerts = alertRepository.findByAssetId(asset.getId());

        List<Long> alertIds = alerts.stream().map(Alert::getId).filter(id -> id != null).toList();
        List<Incident> incidents = alertIds.isEmpty() ? List.of() : incidentRepository.findByAlertIdIn(alertIds);

        // Threat: one contribution per alert, top drivers kept for the explanation
        List<Map<String, Object>> drivers = new ArrayList<>();
        double threat = 0;
        for (Alert alert : alerts) {
            double c = alertContribution(alert);
            if (c <= 0) continue;
            threat += c;
            Map<String, Object> d = new LinkedHashMap<>();
            d.put("alertId", alert.getId());
            d.put("title", alert.getTitle());
            d.put("ruleCode", alert.getRuleCode());
            d.put("severity", alert.getSeverity() == null ? null : alert.getSeverity().name());
            d.put("status", alert.getStatus() == null ? null : alert.getStatus().name());
            d.put("occurrences", occurrences(alert));
            d.put("points", round1(c));
            drivers.add(d);
        }
        drivers.sort(Comparator.comparing((Map<String, Object> m) -> (Double) m.get("points")).reversed());
        threat = Math.min(threat, MAX_THREAT);

        double incident = 0;
        for (Incident i : incidents) {
            incident += incidentPoints(i);
        }
        incident = Math.min(incident, MAX_INCIDENT);

        double criticality = criticalityPoints(asset.getCriticality());
        double vulnerability = vulnerabilityPoints(asset.getVulnerabilities());
        double patch = patchPoints(asset.getPatchStatus());

        int score = (int) Math.round(Math.min(threat + incident + criticality + vulnerability + patch, 100));

        Map<String, Object> components = new LinkedHashMap<>();
        components.put("threat", component(threat, MAX_THREAT));
        components.put("incidents", component(incident, MAX_INCIDENT));
        components.put("criticality", component(criticality, MAX_CRITICALITY));
        components.put("vulnerabilities", component(vulnerability, MAX_VULNERABILITY));
        components.put("patch", component(patch, MAX_PATCH));

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("assetId", asset.getId());
        out.put("assetName", asset.getName());
        out.put("type", asset.getType());
        out.put("provider", asset.getProvider());
        out.put("ipAddress", asset.getIpAddress());
        out.put("criticality", asset.getCriticality());
        out.put("patchStatus", asset.getPatchStatus());
        out.put("vulnerabilities", asset.getVulnerabilities() == null ? 0 : asset.getVulnerabilities());
        out.put("score", score);
        out.put("level", level(score));
        out.put("components", components);
        out.put("openAlerts", alerts.stream().filter(a -> a.getStatus() != AlertStatus.RESOLVED).count());
        out.put("openIncidents", incidents.stream()
                .filter(i -> !"RESOLVED".equalsIgnoreCase(i.getStatus()) && !"CLOSED".equalsIgnoreCase(i.getStatus()))
                .count());
        out.put("drivers", drivers.size() > 5 ? drivers.subList(0, 5) : drivers);
        return out;
    }

    private double alertContribution(Alert alert) {
        AlertSeverity severity = alert.getSeverity() == null ? AlertSeverity.LOW : alert.getSeverity();

        // Weight from the Knowledge Base; fallback by severity when no entry exists
        Integer kbWeight = knowledgeBaseService.riskWeight(alert.getRuleCode());
        int riskWeight = kbWeight != null ? kbWeight : switch (severity) {
            case LOW -> 35;
            case MEDIUM -> 60;
            case HIGH -> 75;
            case CRITICAL -> 90;
        };

        double severityMultiplier = switch (severity) {
            case LOW -> 0.25;
            case MEDIUM -> 0.50;
            case HIGH -> 0.75;
            case CRITICAL -> 1.00;
        };

        int n = occurrences(alert);
        double occurrenceMultiplier = n <= 1 ? 1.00 : n == 2 ? 1.25 : n == 3 ? 1.40 : n == 4 ? 1.50 : 1.60;

        return (riskWeight / 100.0) * MAX_THREAT * severityMultiplier * occurrenceMultiplier
                * alertDecay(alert);
    }

    private static int occurrences(Alert alert) {
        Integer n = alert.getOccurrenceCount();
        return n == null || n < 1 ? 1 : n;
    }

    /** Open alerts count fully; resolved alerts fade out over 24 hours. */
    private static double alertDecay(Alert alert) {
        if (alert.getStatus() != AlertStatus.RESOLVED) return 1.0;
        return fade(alert.getResolvedAt());
    }

    private static double incidentPoints(Incident incident) {
        String priority = upper(incident.getPriority() != null ? incident.getPriority() : incident.getSeverity());
        double base = switch (priority) {
            case "LOW" -> 5;
            case "MEDIUM" -> 10;
            case "HIGH" -> 18;
            case "CRITICAL" -> 25;
            default -> 0;
        };
        double status = switch (upper(incident.getStatus())) {
            case "OPEN" -> 1.0;
            case "IN_PROGRESS" -> 0.60;
            case "RESOLVED" -> fade(incident.getResolvedAt());
            default -> 0.0;   // CLOSED or unknown
        };
        return base * status;
    }

    private static double fade(OffsetDateTime resolvedAt) {
        if (resolvedAt == null) return 0.0;
        double hours = Duration.between(resolvedAt, OffsetDateTime.now()).toMinutes() / 60.0;
        return Math.max(0.0, 1.0 - hours / 24.0);
    }

    private static double criticalityPoints(String criticality) {
        return switch (upper(criticality)) {
            case "LOW" -> 5;
            case "MEDIUM" -> 10;
            case "HIGH" -> 15;
            case "CRITICAL" -> 20;
            default -> 0;
        };
    }

    private static double vulnerabilityPoints(Integer count) {
        if (count == null || count <= 0) return 0;
        if (count <= 2) return 3;
        if (count <= 5) return 6;
        if (count <= 10) return 8;
        return 10;
    }

    private static double patchPoints(String patchStatus) {
        return switch (upper(patchStatus)) {
            case "PENDING" -> 3;
            case "OUTDATED" -> 5;
            default -> 0;   // PATCHED or unknown
        };
    }

    // =====================================================================
    // Storing
    // =====================================================================

    private Map<String, Object> store(Asset asset, Map<String, Object> result) {
        int score = (Integer) result.get("score");
        Integer previous = asset.getRiskScore();

        if (previous == null || previous != score) {
            asset.setRiskScore(score);
            assetRepository.save(asset);
        }

        // History: on every change, and at least once an hour
        RiskScoreHistory last = historyRepository.findFirstByAssetIdOrderByRecordedAtDesc(asset.getId()).orElse(null);
        if (last == null || last.getScore() != score
                || last.getRecordedAt().isBefore(OffsetDateTime.now().minusHours(1))) {
            RiskScoreHistory h = new RiskScoreHistory();
            h.setAssetId(asset.getId());
            h.setScore(score);
            h.setRecordedAt(OffsetDateTime.now());
            historyRepository.save(h);
        }

        // Change compared with 24 hours ago
        Integer dayAgo = historyRepository
                .findFirstByAssetIdAndRecordedAtBeforeOrderByRecordedAtDesc(asset.getId(), OffsetDateTime.now().minusHours(24))
                .map(RiskScoreHistory::getScore)
                .orElse(null);
        result.put("change24h", dayAgo == null ? null : score - dayAgo);
        result.put("previousScore", previous);

        // Tell people when an asset moves up into High or Critical
        String oldLevel = level(previous == null ? 0 : previous);
        String newLevel = level(score);
        if (rank(newLevel) > rank(oldLevel) && rank(newLevel) >= rank("HIGH") && notificationService != null) {
            notificationService.notifyAll(NotificationService.ALERT, newLevel,
                    "Risk of " + asset.getName() + " rose to " + score + " (" + cap(newLevel) + ")",
                    "Was " + (previous == null ? 0 : previous) + ". Open alerts: " + result.get("openAlerts")
                            + ", open incidents: " + result.get("openIncidents") + ".",
                    "Risk Scoring Engine", null);
        }
        return result;
    }

    private static int rank(String level) {
        return List.of("LOW", "MEDIUM", "HIGH", "CRITICAL").indexOf(level);
    }

    private static Map<String, Object> component(double points, double max) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("points", round1(points));
        m.put("max", (int) max);
        return m;
    }

    private static double round1(double v) {
        return Math.round(v * 10.0) / 10.0;
    }

    private static String upper(String s) {
        return s == null ? "" : s.trim().toUpperCase(Locale.ROOT);
    }

    private static String cap(String s) {
        return s.charAt(0) + s.substring(1).toLowerCase(Locale.ROOT);
    }
}
