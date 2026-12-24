
package com.example.demo.controller;

import com.example.demo.entity.Asset;
import com.example.demo.service.AssetService;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/assets")
@CrossOrigin(origins = "http://localhost:5173")
public class AssetController {

    private final AssetService assetService;

    public AssetController(AssetService assetService) {
        this.assetService = assetService;
    }

    // GET: All assets
    @GetMapping
    public ResponseEntity<List<Asset>> getAllAssets() {
        return ResponseEntity.ok(assetService.getAllAssets());
    }

    // GET: Asset by ID
    @GetMapping("/{id}")
    public ResponseEntity<Asset> getAssetById(
            @PathVariable String id) {

        try {
            return ResponseEntity.ok(assetService.getAssetById(id));
        } catch (RuntimeException notFound) {
            return ResponseEntity.notFound().build();
        }
    }

    // POST: Add asset
    @PostMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'ANALYST')")
    public ResponseEntity<Asset> addAsset(
            @RequestBody Asset asset) {

        Asset savedAsset = assetService.addAsset(asset);

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(savedAsset);
    }

    // PUT: Update asset
    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'ANALYST')")
    public ResponseEntity<Asset> updateAsset(
            @PathVariable String id,
            @RequestBody Asset asset) {

        try {
            assetService.getAssetById(id);
        } catch (RuntimeException notFound) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(assetService.updateAsset(id, asset));
    }

    // DELETE: Delete asset
    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'ANALYST')")
    public ResponseEntity<String> deleteAsset(
            @PathVariable String id) {

        assetService.deleteAsset(id);

        return ResponseEntity.ok(
                "Asset deleted successfully"
        );
    }
}
