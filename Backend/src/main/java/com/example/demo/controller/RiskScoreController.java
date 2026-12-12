package com.example.demo.controller;

import org.springframework.web.bind.annotation.*;

import com.example.demo.service.RiskScoreService;

import java.util.Map;

@RestController
@RequestMapping("/api/risk-score")
public class RiskScoreController {

    private final RiskScoreService riskScoreService;

    public RiskScoreController(RiskScoreService riskScoreService) {
        this.riskScoreService = riskScoreService;
    }

    @PostMapping("/{assetId}/calculate")
    public Map<String, Object> calculateRiskScore(
            @PathVariable String assetId) {

        int riskScore = riskScoreService.calculateRiskScore(assetId);

        return Map.of(
                "assetId", assetId,
                "riskScore", riskScore,
                "message", "Risk score calculated successfully"
        );
    }
}