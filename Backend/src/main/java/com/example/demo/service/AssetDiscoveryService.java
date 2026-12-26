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
    private final org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;

    public AssetDiscoveryService(AssetRepository assetRepository,
                                 org.springframework.jdbc.core.JdbcTemplate jdbcTemplate) {
        this.assetRepository = assetRepository;
        this.jdbcTemplate = jdbcTemplate;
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
            List<Map<String, Object>> usbDevices,
            List<Map<String, Object>> listeningPorts,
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
                "usbDevices", report.usbDevices() == null ? List.of() : report.usbDevices(),
                "listeningPorts", report.listeningPorts() == null ? List.of() : report.listeningPorts(),
                "collectedAt", report.collectedAt() == null ? "" : report.collectedAt())));

        asset.setLastSeen(now);
        asset.setLastDiscoveredAt(now);
        asset.setScanRequestedAt(null); // a fresh report answers any pending "Start scan"

        Asset saved = assetRepository.saveAndFlush(asset);
        if (created) {
            log.info("Asset discovery: new asset {} for agent {} ({})", saved.getId(), agentId, saved.getHostname());
        }
        return new DiscoveryResult(saved.getId(), created);
    }

    /** "Start scan": ask every agent-discovered asset for a fresh report. */
    public Map<String, Object> requestScan() {
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime onlineSince = now.minusMinutes(30);
        List<Asset> agents = assetRepository.findByAgentIdIsNotNull();
        int online = 0;
        for (Asset asset : agents) {
            asset.setScanRequestedAt(now);
            if (asset.getLastSeen() != null && asset.getLastSeen().isAfter(onlineSince)) {
                online++;
            }
        }
        assetRepository.saveAll(agents);
        return Map.of("requestedAt", now.toString(), "agents", agents.size(), "online", online);
    }

    /** Polled by the agent: should it send a fresh report now? */
    public boolean isScanPending(String agentId) {
        return assetRepository.findByAgentId(agentId)
                .map(a -> a.getScanRequestedAt() != null)
                .orElse(false);
    }

    /** USB and removable-drive activity seen by this asset's agent, newest first. */
    public List<Map<String, Object>> deviceHistory(String assetId, int limit) {
        Asset asset = assetRepository.findById(assetId).orElse(null);
        if (asset == null || asset.getAgentId() == null) {
            return List.of();
        }
        return jdbcTemplate.query("""
                SELECT id, event_time, event_type, file_path, details_json FROM monitor_events
                WHERE agent_id = ? AND event_type IN ('usb_device_connected', 'usb_device_disconnected',
                      'removable_volume_detected', 'removable_volume_removed', 'removable_volume_scan_completed')
                ORDER BY event_time DESC, id DESC LIMIT ?""",
                (rs, i) -> {
                    Map<String, Object> details = parseMap(rs.getString("details_json"));
                    Map<String, Object> row = new java.util.LinkedHashMap<>();
                    java.sql.Timestamp at = rs.getTimestamp("event_time");
                    row.put("time", at == null ? null : at.toInstant().toString());
                    row.put("type", rs.getString("event_type"));
                    Object name = details.getOrDefault("name", details.get("label"));
                    row.put("name", name != null ? name : rs.getString("file_path"));
                    row.put("deviceClass", details.get("class"));
                    row.put("manufacturer", details.get("manufacturer"));
                    row.put("drive", details.getOrDefault("drive", rs.getString("file_path")));
                    return row;
                },
                asset.getAgentId(), Math.max(1, Math.min(limit, 200)));
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> parseMap(String json) {
        if (json == null || json.isBlank()) {
            return Map.of();
        }
        try {
            Object value = JSON.readValue(json, Map.class);
            return value instanceof Map<?, ?> m ? (Map<String, Object>) m : Map.of();
        } catch (RuntimeException e) {
            return Map.of();
        }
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
