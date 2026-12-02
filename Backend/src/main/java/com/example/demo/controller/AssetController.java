
package com.example.demo.controller;

import com.example.demo.dto.AgentAssetSyncRequest;
import com.example.demo.entity.Asset;
import com.example.demo.service.AssetService;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;

@RestController
@RequestMapping("/api/assets")
@CrossOrigin(origins = "http://localhost:5173")
public class AssetController {

    private final AssetService assetService;

    @Value("${monitor.agent.api-key:}")
    private String configuredApiKey;

    public AssetController(AssetService assetService) {
        this.assetService = assetService;
    }

    @GetMapping
    public ResponseEntity<List<Asset>> getAllAssets() {
        return ResponseEntity.ok(assetService.getAllAssets());
    }

    @GetMapping("/{id}")
    public ResponseEntity<Asset> getAssetById(@PathVariable String id) {
        return ResponseEntity.ok(assetService.getAssetById(id));
    }

    @PostMapping
    public ResponseEntity<Asset> addAsset(@RequestBody Asset asset) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(assetService.addAsset(asset));
    }

    @PutMapping("/{id}")
    public ResponseEntity<Asset> updateAsset(
            @PathVariable String id,
            @RequestBody Asset asset) {
        return ResponseEntity.ok(assetService.updateAsset(id, asset));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<String> deleteAsset(@PathVariable String id) {
        assetService.deleteAsset(id);
        return ResponseEntity.ok("Asset deleted successfully");
    }

    // Python monitoring agent: register or update its device asset.
    @PostMapping("/agent-sync")
    public ResponseEntity<Asset> syncAgentAsset(
            @RequestHeader(value = "X-Agent-Key", required = false)
            String agentKey,
            @RequestBody AgentAssetSyncRequest request) {

        if (configuredApiKey == null || configuredApiKey.isBlank()
                || agentKey == null
                || !MessageDigest.isEqual(
                        configuredApiKey.getBytes(StandardCharsets.UTF_8),
                        agentKey.getBytes(StandardCharsets.UTF_8))) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        Asset syncedAsset = assetService.syncAgentAsset(request);

        return ResponseEntity.ok(syncedAsset);
    }
}
