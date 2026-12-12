package com.example.demo.service;

import org.springframework.stereotype.Service;

import com.example.demo.repository.AssetRepository;
import com.example.demo.repository.AlertRepository;
import com.example.demo.repository.IncidentRepository;
import com.example.demo.repository.KnowledgeBaseRepository;
import com.example.demo.entity.Incident;
import com.example.demo.entity.Asset;
import java.util.ArrayList;

import java.time.Duration;
import java.time.OffsetDateTime;

import com.example.demo.entity.AlertStatus;
import java.util.List;

import com.example.demo.entity.Alert;
import com.example.demo.entity.KnowledgeBaseEntry;

@Service
public class RiskScoreService {

    private final AssetRepository assetRepository;
    private final AlertRepository alertRepository;
    private final IncidentRepository incidentRepository;
    private final KnowledgeBaseRepository knowledgeBaseRepository;

    public RiskScoreService(
            AssetRepository assetRepository,
            AlertRepository alertRepository,
            IncidentRepository incidentRepository,
            KnowledgeBaseRepository knowledgeBaseRepository) {

        this.assetRepository = assetRepository;
        this.alertRepository = alertRepository;
        this.incidentRepository = incidentRepository;
        this.knowledgeBaseRepository = knowledgeBaseRepository;
    }
    private double calculateThreatScore(List<Alert> alerts) {

        double totalThreatScore = 0;

        for (Alert alert : alerts) {

            // Get risk weight from Knowledge Base
            int riskWeight = knowledgeBaseRepository
                    .findByRuleCode(alert.getRuleCode())
                    .map(KnowledgeBaseEntry::getRiskWeight)
                    .orElse(getFallbackRiskWeight(alert.getSeverity()));

            // Severity multiplier
            double severityMultiplier = switch (alert.getSeverity()) {
                case LOW -> 0.25;
                case MEDIUM -> 0.50;
                case HIGH -> 0.75;
                case CRITICAL -> 1.00;
            };

            // Occurrence multiplier
            int occurrences = alert.getOccurrenceCount();

            double occurrenceMultiplier;

            if (occurrences <= 1) {
                occurrenceMultiplier = 1.00;
            } else if (occurrences == 2) {
                occurrenceMultiplier = 1.25;
            } else if (occurrences == 3) {
                occurrenceMultiplier = 1.40;
            } else if (occurrences == 4) {
                occurrenceMultiplier = 1.50;
            } else {
                occurrenceMultiplier = 1.60;
            }

            double contribution =
                    (riskWeight / 100.0)
                    * 40
                    * severityMultiplier
                    * occurrenceMultiplier;

            double decayFactor = getAlertDecayFactor(alert);

            totalThreatScore += contribution * decayFactor;
        }

        return Math.min(totalThreatScore, 40);
    }
    private int getFallbackRiskWeight(
            com.example.demo.entity.AlertSeverity severity) {

        return switch (severity) {
            case LOW -> 35;
            case MEDIUM -> 60;
            case HIGH -> 75;
            case CRITICAL -> 90;
        };
    }

    private double getAlertDecayFactor(Alert alert) {

        if (alert.getStatus() != AlertStatus.RESOLVED) {
            return 1.0;
        }

        OffsetDateTime resolvedAt = alert.getResolvedAt();

        if (resolvedAt == null) {
            return 0.0;
        }

        double hoursPassed = Duration.between(
                resolvedAt,
                OffsetDateTime.now()
        ).toMinutes() / 60.0;

        return Math.max(0.0, 1.0 - hoursPassed / 24.0);
    }


    private double calculateIncidentScore(List<Incident> incidents) {

        double totalIncidentScore = 0;

        for (Incident incident : incidents) {

            double basePoints = switch (
                    incident.getPriority().toUpperCase()) {

                case "LOW" -> 5;
                case "MEDIUM" -> 10;
                case "HIGH" -> 18;
                case "CRITICAL" -> 25;
                default -> 0;
            };

            double statusMultiplier;

            switch (incident.getStatus().toUpperCase()) {

                case "OPEN":
                    statusMultiplier = 1.0;
                    break;

                case "IN_PROGRESS":
                    statusMultiplier = 0.60;
                    break;

                case "RESOLVED":
                    statusMultiplier = getIncidentDecayFactor(incident);
                    break;

                case "CLOSED":
                    statusMultiplier = 0.0;
                    break;

                default:
                    statusMultiplier = 0.0;
            }

            totalIncidentScore += basePoints * statusMultiplier;
        }

        return Math.min(totalIncidentScore, 25);
    }
    private double getIncidentDecayFactor(Incident incident) {

        OffsetDateTime resolvedAt = incident.getResolvedAt();

        if (resolvedAt == null) {
            return 0.0;
        }

        double hoursPassed = Duration.between(
                resolvedAt,
                OffsetDateTime.now()
        ).toMinutes() / 60.0;

        return Math.max(0.0, 1.0 - hoursPassed / 24.0);
    }
    private double calculateCriticalityScore(Asset asset) {

        if (asset.getCriticality() == null) {
            return 0;
        }

        return switch (asset.getCriticality().trim().toUpperCase()) {

            case "LOW" -> 5;
            case "MEDIUM" -> 10;
            case "HIGH" -> 15;
            case "CRITICAL" -> 20;

            default -> 0;
        };
    }
    private double calculateVulnerabilityScore(Asset asset) {

        Integer count = asset.getVulnerabilities();

        if (count == null || count <= 0) {
            return 0;
        }

        if (count <= 2) {
            return 3;
        }

        if (count <= 5) {
            return 6;
        }

        if (count <= 10) {
            return 8;
        }

        return 10;
    }
    private double calculatePatchScore(Asset asset) {

        if (asset.getPatchStatus() == null) {
            return 0;
        }

        return switch (asset.getPatchStatus().trim().toUpperCase()) {

            case "PATCHED" -> 0;
            case "PENDING" -> 3;
            case "OUTDATED" -> 5;

            default -> 0;
        };
    }
    public int calculateRiskScore(String assetId) {

        // Find the asset
        Asset asset = assetRepository.findById(assetId)
                .orElseThrow(() ->
                        new IllegalArgumentException("Asset not found"));

        // Get alerts belonging to this asset
        List<Alert> alerts = alertRepository.findByAssetId(assetId);

        // Collect alert IDs
        List<Long> alertIds = new ArrayList<>();

        for (Alert alert : alerts) {
            if (alert.getId() != null) {
                alertIds.add(alert.getId());
            }
        }

        // Get incidents linked to these alerts
        List<Incident> incidents = alertIds.isEmpty()
                ? List.of()
                : incidentRepository.findByAlertIdIn(alertIds);

        // Calculate individual scores
        double threatScore = calculateThreatScore(alerts);

        double incidentScore = calculateIncidentScore(incidents);

        double criticalityScore = calculateCriticalityScore(asset);

        double vulnerabilityScore = calculateVulnerabilityScore(asset);

        double patchScore = calculatePatchScore(asset);

        // Calculate final score
        double totalScore = threatScore
                + incidentScore
                + criticalityScore
                + vulnerabilityScore
                + patchScore;

        int finalScore = (int) Math.round(
                Math.min(totalScore, 100)
        );

        // Save calculated score in the asset
        asset.setRiskScore(finalScore);

        assetRepository.save(asset);

        return finalScore;
    }
}
