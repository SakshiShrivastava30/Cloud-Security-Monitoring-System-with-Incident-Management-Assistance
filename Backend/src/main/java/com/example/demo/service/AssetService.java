
package com.example.demo.service;

import com.example.demo.dto.AgentAssetSyncRequest;
import com.example.demo.entity.Asset;
import com.example.demo.repository.AssetRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Service
public class AssetService {

    private final AssetRepository assetRepository;

    public AssetService(AssetRepository assetRepository) {
        this.assetRepository = assetRepository;
    }

    // Get all assets
    public List<Asset> getAllAssets() {
        return assetRepository.findAll();
    }

    // Get asset by ID
    public Asset getAssetById(String id) {
        return assetRepository.findById(id)
                .orElseThrow(() ->
                        new RuntimeException("Asset not found: " + id));
    }

    // Add new asset
    @Transactional
    public Asset addAsset(Asset asset) {

        validateAsset(asset);

        if (asset.getId() == null || asset.getId().isBlank()) {
            asset.setId("AST-" + UUID.randomUUID()
                    .toString().substring(0, 8).toUpperCase());
        }

        if (assetRepository.existsById(asset.getId())) {
            throw new IllegalArgumentException("Asset ID already exists");
        }

        if (hasText(asset.getAgentId())
                && assetRepository.existsByAgentId(asset.getAgentId().trim())) {
            throw new IllegalArgumentException("Agent is already registered");
        }

        asset.setCreatedAt(LocalDateTime.now());

        // Calculate risk score automatically.
        asset.setRiskScore(calculateRiskScore(asset));

        return assetRepository.save(asset);
    }

    // Update asset
    @Transactional
    public Asset updateAsset(String id, Asset updatedAsset) {

        validateAsset(updatedAsset);

        Asset existingAsset = getAssetById(id);

        existingAsset.setName(updatedAsset.getName());
        existingAsset.setType(updatedAsset.getType());
        existingAsset.setProvider(updatedAsset.getProvider());
        existingAsset.setRegion(updatedAsset.getRegion());
        existingAsset.setOperatingSystem(updatedAsset.getOperatingSystem());
        existingAsset.setOwner(updatedAsset.getOwner());
        existingAsset.setDepartment(updatedAsset.getDepartment());
        existingAsset.setCriticality(updatedAsset.getCriticality());
        existingAsset.setPatchStatus(updatedAsset.getPatchStatus());
        existingAsset.setIpAddress(updatedAsset.getIpAddress());
        existingAsset.setEnvironment(updatedAsset.getEnvironment());
        existingAsset.setVulnerabilities(updatedAsset.getVulnerabilities());

        // Do not accept manually submitted risk score.
        // Recalculate using the latest asset information.
        existingAsset.setRiskScore(calculateRiskScore(existingAsset));

        // Preserve Agent ID, creation date and last seen.
        return assetRepository.save(existingAsset);
    }

    // Automatic asset registration/update from monitoring agent
    @Transactional
    public Asset syncAgentAsset(AgentAssetSyncRequest request) {

        if (request == null) {
            throw new IllegalArgumentException("Asset data is required");
        }

        if (!hasText(request.getAgentId())) {
            throw new IllegalArgumentException("Agent ID is required");
        }

        if (!hasText(request.getHostname())) {
            throw new IllegalArgumentException("Hostname is required");
        }

        if (!hasText(request.getType())) {
            throw new IllegalArgumentException("Asset type is required");
        }

        String agentId = request.getAgentId().trim();

        Asset asset = assetRepository.findByAgentId(agentId)
                .orElseGet(() -> {
                    Asset newAsset = new Asset();

                    newAsset.setId("AST-" + UUID.randomUUID()
                            .toString().substring(0, 8).toUpperCase());

                    newAsset.setAgentId(agentId);
                    newAsset.setCreatedAt(LocalDateTime.now());

                    return newAsset;
                });

        // Automatically collected fields
        asset.setAgentId(agentId);
        asset.setName(request.getHostname().trim());
        asset.setType(request.getType().trim());

        if (hasText(request.getOperatingSystem())) {
            asset.setOperatingSystem(
                    request.getOperatingSystem().trim()
            );
        }

        if (hasText(request.getIpAddress())) {
            asset.setIpAddress(request.getIpAddress().trim());
        }

        // Update last contact time
        asset.setLastSeen(LocalDateTime.now());

        // Recalculate using the latest stored security information.
        // Provider, region, owner, department, criticality,
        // patch status, environment and vulnerabilities are preserved.
        asset.setRiskScore(calculateRiskScore(asset));

        return assetRepository.save(asset);
    }

    // Automatic risk score calculation (0-100)
    private int calculateRiskScore(Asset asset) {

        int score = 0;

        // 1. Criticality contribution
        String criticality = normalize(asset.getCriticality());

        switch (criticality) {
            case "critical":
                score += 40;
                break;

            case "high":
                score += 30;
                break;

            case "medium":
                score += 20;
                break;

            case "low":
                score += 10;
                break;

            default:
                score += 10;
                break;
        }

        // 2. Vulnerability contribution
        int vulnerabilities = asset.getVulnerabilities() == null
                ? 0
                : Math.max(0, asset.getVulnerabilities());

        score += Math.min(vulnerabilities * 5, 30);

        // 3. Patch status contribution
        String patchStatus = normalize(asset.getPatchStatus());

        if (patchStatus.equals("outdated")
                || patchStatus.equals("unpatched")
                || patchStatus.equals("vulnerable")) {

            score += 30;

        } else if (patchStatus.equals("pending")
                || patchStatus.equals("patch pending")) {

            score += 15;
        }

        // Keep score between 0 and 100
        return Math.min(score, 100);
    }

    private String normalize(String value) {
        return value == null
                ? ""
                : value.trim().toLowerCase(Locale.ROOT);
    }

    // Delete asset
    @Transactional
    public void deleteAsset(String id) {
        Asset asset = getAssetById(id);
        assetRepository.delete(asset);
    }

    // Validation
    private void validateAsset(Asset asset) {

        if (asset == null) {
            throw new IllegalArgumentException("Asset data is required");
        }

        if (!hasText(asset.getName())) {
            throw new IllegalArgumentException("Asset name is required");
        }

        if (!hasText(asset.getType())) {
            throw new IllegalArgumentException("Asset type is required");
        }

        if (asset.getVulnerabilities() != null
                && asset.getVulnerabilities() < 0) {
            throw new IllegalArgumentException(
                    "Vulnerabilities cannot be negative");
        }
    }

    private boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
