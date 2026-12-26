package com.example.demo.controller;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.example.demo.service.AssetDiscoveryService;
import com.example.demo.service.AssetDiscoveryService.AssetReport;
import com.example.demo.service.AssetDiscoveryService.DiscoveryResult;

/**
 * Receives Automatic Asset Discovery reports from the Python monitoring agent.
 * Uses the same X-Agent-Key as POST /api/monitor/events/batch.
 */
@RestController
@RequestMapping("/api/monitor/assets")
public class AssetDiscoveryController {

    private final AssetDiscoveryService discoveryService;

    @Value("${monitor.agent.api-key:}")
    private String configuredApiKey;

    public AssetDiscoveryController(AssetDiscoveryService discoveryService) {
        this.discoveryService = discoveryService;
    }

    @PostMapping("/report")
    public ResponseEntity<?> report(
            @RequestHeader(value = "X-Agent-Key", required = false) String agentKey,
            @RequestBody(required = false) AssetReport report) {

        if (!isValidAgentKey(agentKey)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "Invalid monitoring agent API key"));
        }
        if (report == null || report.agentId() == null || report.agentId().isBlank()
                || report.agentId().length() > 100) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "agentId is required (max 100 characters)"));
        }

        DiscoveryResult result = discoveryService.upsert(report);
        return ResponseEntity.ok(Map.of(
                "assetId", result.assetId(),
                "created", result.created()));
    }

    /** Polled by the agent every few seconds: has someone pressed "Start scan"? */
    @GetMapping("/pending-scan")
    public ResponseEntity<?> pendingScan(
            @RequestHeader(value = "X-Agent-Key", required = false) String agentKey,
            @RequestParam(required = false) String agentId) {

        if (!isValidAgentKey(agentKey)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "Invalid monitoring agent API key"));
        }
        if (agentId == null || agentId.isBlank() || agentId.length() > 100) {
            return ResponseEntity.badRequest().body(Map.of("error", "agentId is required"));
        }
        return ResponseEntity.ok(Map.of("scan", discoveryService.isScanPending(agentId.trim())));
    }

    /** "Start scan" in the Vulnerability Scanner: ask all agents for a fresh report. */
    @PostMapping("/scan-request")
    @PreAuthorize("hasAnyRole('ADMIN', 'ANALYST')")
    public Map<String, Object> requestScan() {
        return discoveryService.requestScan();
    }

    /** USB and removable-drive history for one asset. */
    @GetMapping("/{assetId}/devices")
    @PreAuthorize("hasAnyRole('ADMIN', 'ANALYST', 'VIEWER')")
    public List<Map<String, Object>> devices(@PathVariable String assetId,
                                             @RequestParam(defaultValue = "50") int limit) {
        return discoveryService.deviceHistory(assetId, limit);
    }

    private boolean isValidAgentKey(String suppliedKey) {
        if (configuredApiKey == null || configuredApiKey.isBlank() || suppliedKey == null) {
            return false;
        }
        return MessageDigest.isEqual(
                configuredApiKey.getBytes(StandardCharsets.UTF_8),
                suppliedKey.getBytes(StandardCharsets.UTF_8));
    }
}
