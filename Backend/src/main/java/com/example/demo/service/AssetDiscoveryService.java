package com.example.demo.service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

import com.example.demo.entity.Asset;
import com.example.demo.repository.AssetRepository;

import tools.jackson.databind.json.JsonMapper;

/**
 * Automatic Asset Discovery: the monitoring agent reports this computer's
 * details, and we create the asset once and then keep updating the same row,
 * matched by the agent's permanent Agent ID (no duplicates).
 *
 * Only discovered fields are overwritten. Fields people set by hand in Asset
 * Inventory (owner, department, criticality, environment, risk score, name)
 * are kept.
 */
@Service
public class AssetDiscoveryService {

    private static final Logger log = LoggerFactory.getLogger(AssetDiscoveryService.class);
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final AssetRepository assetRepository;

    public AssetDiscoveryService(AssetRepository assetRepository) {
        this.assetRepository = assetRepository;
    }

    public record AssetReport(
            String agentId,
            String agentVersion,
            String hostname,
            String ipAddress,
            String macAddress,
            String operatingSystem,
            String osVersion,
            String architecture,
            String manufacturer,
            String model,
            String cpuModel,
            Integer cpuCores,
            Integer cpuThreads,
            Double ramTotalGb,
            Double ramUsedPercent,
            Double storageTotalGb,
            Double storageFreeGb,
            List<Map<String, Object>> disks,
            List<Map<String, Object>> networkInterfaces,
            String loggedInUser,
            String bootTime,
            String patchStatus,
            Map<String, Object> latestHotfix,
            List<Map<String, Object>> vulnerabilities,
            Map<String, Object> securityChecks,
            String collectedAt) {
    }

    public record DiscoveryResult(String assetId, boolean created) {
    }

    public DiscoveryResult upsert(AssetReport report) {
        try {
            return save(report);
        } catch (DataIntegrityViolationException race) {
            // Two reports from the same new agent arrived together: the other
            // one created the row first, so this one simply updates it.
            return save(report);
        }
    }

    private DiscoveryResult save(AssetReport report) {
        String agentId = report.agentId().trim();

        Asset asset = assetRepository.findByAgentId(agentId)
                .or(() -> report.hostname() == null
                        ? java.util.Optional.empty()
                        : assetRepository.findFirstByAgentIdIsNullAndNameIgnoreCase(report.hostname()))
                .orElse(null);

        boolean created = asset == null;
        LocalDateTime now = LocalDateTime.now();

        if (created) {
            asset = new Asset();
            asset.setId("AST-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase(Locale.ROOT));
            asset.setName(firstNonBlank(report.hostname(), "Agent " + agentId));
            asset.setType("Endpoint");
            asset.setProvider("On-Premise");
            asset.setRegion("Local network");
            asset.setEnvironment("Internal");
            asset.setCriticality("Medium");
            asset.setRiskScore(0); // set later by the Risk Scoring Engine
            asset.setCreatedAt(now);
        }

        asset.setAgentId(agentId);
        asset.setDiscoverySource("AGENT");
        asset.setAgentVersion(cut(report.agentVersion(), 20));
        asset.setHostname(cut(report.hostname(), 255));
        if (notBlank(report.ipAddress())) {
            asset.setIpAddress(cut(report.ipAddress(), 255));
        }
        asset.setMacAddress(cut(report.macAddress(), 50));
        asset.setOperatingSystem(cut(report.operatingSystem(), 255));
        asset.setOsVersion(cut(report.osVersion(), 255));
        asset.setArchitecture(cut(report.architecture(), 50));
        asset.setManufacturer(cut(report.manufacturer(), 255));
        asset.setModel(cut(report.model(), 255));
        asset.setCpuModel(cut(report.cpuModel(), 255));
        asset.setCpuCores(report.cpuCores());
        asset.setCpuThreads(report.cpuThreads());
        asset.setRamTotalGb(report.ramTotalGb());
        asset.setStorageTotalGb(report.storageTotalGb());
        asset.setStorageFreeGb(report.storageFreeGb());
        asset.setLoggedInUser(cut(report.loggedInUser(), 255));

        List<Map<String, Object>> findings =
                report.vulnerabilities() == null ? List.of() : report.vulnerabilities();
        asset.setVulnerabilities(findings.size());
        asset.setVulnerabilityDetails(toJson(findings));
        if (notBlank(report.patchStatus())) {
            asset.setPatchStatus(report.patchStatus());
        }

        asset.setDiscoveryDetails(toJson(Map.of(
                "disks", report.disks() == null ? List.of() : report.disks(),
                "networkInterfaces", report.networkInterfaces() == null ? List.of() : report.networkInterfaces(),
                "ramUsedPercent", report.ramUsedPercent() == null ? "" : report.ramUsedPercent(),
                "bootTime", report.bootTime() == null ? "" : report.bootTime(),
                "latestHotfix", report.latestHotfix() == null ? Map.of() : report.latestHotfix(),
                "securityChecks", report.securityChecks() == null ? Map.of() : report.securityChecks(),
                "collectedAt", report.collectedAt() == null ? "" : report.collectedAt())));

        asset.setLastSeen(now);
        asset.setLastDiscoveredAt(now);

        Asset saved = assetRepository.saveAndFlush(asset);
        if (created) {
            log.info("Asset discovery: new asset {} for agent {} ({})", saved.getId(), agentId, saved.getHostname());
        }
        return new DiscoveryResult(saved.getId(), created);
    }

    private static String toJson(Object value) {
        try {
            return JSON.writeValueAsString(value);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }

    private static String firstNonBlank(String value, String fallback) {
        return notBlank(value) ? value.trim() : fallback;
    }

    private static String cut(String value, int max) {
        if (value == null) {
            return null;
        }
        String v = value.trim();
        return v.length() > max ? v.substring(0, max) : v;
    }
}
