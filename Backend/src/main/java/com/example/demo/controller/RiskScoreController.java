package com.example.demo.controller;

import com.example.demo.service.RiskScoreService;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Risk Scoring Engine API (originally by Bhuvan). */
@RestController
@RequestMapping("/api/risk-score")
public class RiskScoreController {

    private final RiskScoreService riskScoreService;

    public RiskScoreController(RiskScoreService riskScoreService) {
        this.riskScoreService = riskScoreService;
    }

    /** Every asset with its current score and breakdown, plus an organisation summary. */
    @GetMapping
    public Map<String, Object> overview() {
        List<Map<String, Object>> assets = riskScoreService.recalculateAll();

        Map<String, Long> byLevel = new LinkedHashMap<>();
        for (String l : List.of("CRITICAL", "HIGH", "MEDIUM", "LOW")) {
            byLevel.put(l, assets.stream().filter(a -> l.equals(a.get("level"))).count());
        }
        int highest = assets.stream().mapToInt(a -> (Integer) a.get("score")).max().orElse(0);
        double average = assets.stream().mapToInt(a -> (Integer) a.get("score")).average().orElse(0);

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("assets", assets.size());
        summary.put("average", Math.round(average));
        summary.put("highest", highest);
        summary.put("organisationLevel", RiskScoreService.level(highest));
        summary.put("byLevel", byLevel);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("summary", summary);
        out.put("assets", assets);
        out.put("model", Map.of(
                "threat", RiskScoreService.MAX_THREAT,
                "incidents", RiskScoreService.MAX_INCIDENT,
                "criticality", RiskScoreService.MAX_CRITICALITY,
                "vulnerabilities", RiskScoreService.MAX_VULNERABILITY,
                "patch", RiskScoreService.MAX_PATCH));
        return out;
    }

    /** One asset: breakdown, top alerts behind the score, and history. */
    @GetMapping("/{assetId}")
    public ResponseEntity<?> asset(@PathVariable String assetId,
                                   @RequestParam(defaultValue = "7") int days) {
        try {
            Map<String, Object> result = new LinkedHashMap<>(riskScoreService.recalculate(assetId));
            result.put("history", riskScoreService.history(assetId, days));
            return ResponseEntity.ok(result);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", e.getMessage()));
        }
    }

    /** Recalculate one asset now (Bhuvan's original endpoint). */
    @PostMapping("/{assetId}/calculate")
    @PreAuthorize("hasAnyRole('ADMIN', 'ANALYST')")
    public ResponseEntity<?> calculate(@PathVariable String assetId) {
        try {
            Map<String, Object> r = riskScoreService.recalculate(assetId);
            return ResponseEntity.ok(Map.of(
                    "assetId", assetId,
                    "riskScore", r.get("score"),
                    "level", r.get("level"),
                    "message", "Risk score calculated successfully"));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", e.getMessage()));
        }
    }

    /** Recalculate every asset now. */
    @PostMapping("/recalculate")
    @PreAuthorize("hasAnyRole('ADMIN', 'ANALYST')")
    public Map<String, Object> recalculateAll() {
        List<Map<String, Object>> assets = riskScoreService.recalculateAll();
        return Map.of("recalculated", assets.size());
    }
}
