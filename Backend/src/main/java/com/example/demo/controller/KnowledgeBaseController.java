package com.example.demo.controller;

import com.example.demo.entity.AlertStatus;
import com.example.demo.entity.KnowledgeBaseEntry;
import com.example.demo.repository.AlertRepository;
import com.example.demo.service.KnowledgeBaseService;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Knowledge Base API (originally by Bhuvan). Everyone can read; Analysts and Admins edit. */
@RestController
@RequestMapping("/api/knowledge-base")
public class KnowledgeBaseController {

    private final KnowledgeBaseService knowledgeBaseService;
    private final AlertRepository alertRepository;

    public KnowledgeBaseController(KnowledgeBaseService knowledgeBaseService,
                                   AlertRepository alertRepository) {
        this.knowledgeBaseService = knowledgeBaseService;
        this.alertRepository = alertRepository;
    }

    /** All entries, each with how many alerts of that kind are still open. */
    @GetMapping
    public List<Map<String, Object>> getAllEntries() {
        return knowledgeBaseService.getAllEntries().stream().map(this::withOpenAlerts).toList();
    }

    @GetMapping("/{id}")
    public ResponseEntity<?> getEntryById(@PathVariable Long id) {
        try {
            return ResponseEntity.ok(withOpenAlerts(knowledgeBaseService.getEntryById(id)));
        } catch (IllegalArgumentException e) {
            return notFound(e.getMessage());
        }
    }

    @GetMapping("/rule/{ruleCode}")
    public ResponseEntity<?> getEntryByRuleCode(@PathVariable String ruleCode) {
        return knowledgeBaseService.findByRuleCode(ruleCode)
                .<ResponseEntity<?>>map(e -> ResponseEntity.ok(withOpenAlerts(e)))
                .orElseGet(() -> notFound("No Knowledge Base entry for this rule"));
    }

    /** Guidance for one alert (used by the Alerts and Incidents pages). */
    @GetMapping("/alert/{alertId}")
    public ResponseEntity<?> getEntryForAlert(@PathVariable Long alertId) {
        return alertRepository.findById(alertId)
                .flatMap(a -> knowledgeBaseService.findByRuleCode(a.getRuleCode()))
                .<ResponseEntity<?>>map(e -> ResponseEntity.ok(withOpenAlerts(e)))
                .orElseGet(() -> notFound("No Knowledge Base entry for this alert"));
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'ANALYST')")
    public ResponseEntity<?> addEntry(@RequestBody KnowledgeBaseEntry entry) {
        try {
            return ResponseEntity.status(HttpStatus.CREATED)
                    .body(knowledgeBaseService.addEntry(entry, currentEmail()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'ANALYST')")
    public ResponseEntity<?> updateEntry(@PathVariable Long id, @RequestBody KnowledgeBaseEntry entry) {
        try {
            return ResponseEntity.ok(knowledgeBaseService.updateEntry(id, entry, currentEmail()));
        } catch (IllegalArgumentException e) {
            if ("Knowledge Base entry not found".equals(e.getMessage())) {
                return notFound(e.getMessage());
            }
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<?> deleteEntry(@PathVariable Long id) {
        try {
            knowledgeBaseService.deleteEntry(id);
            return ResponseEntity.ok(Map.of("message", "Knowledge Base entry deleted"));
        } catch (IllegalArgumentException e) {
            return notFound(e.getMessage());
        } catch (IllegalStateException e) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", e.getMessage()));
        }
    }

    private Map<String, Object> withOpenAlerts(KnowledgeBaseEntry e) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", e.getId());
        m.put("ruleCode", e.getRuleCode());
        m.put("threatName", e.getThreatName());
        m.put("category", e.getCategory());
        m.put("severity", e.getSeverity());
        m.put("riskWeight", e.getRiskWeight());
        m.put("mitreTechnique", e.getMitreTechnique());
        m.put("description", e.getDescription());
        m.put("investigationSteps", e.getInvestigationSteps());
        m.put("mitigationSteps", e.getMitigationSteps());
        m.put("builtIn", e.isBuiltIn());
        m.put("updatedBy", e.getUpdatedBy());
        m.put("updatedAt", e.getUpdatedAt());
        m.put("openAlerts", alertRepository.countByRuleCodeAndStatusNot(e.getRuleCode(), AlertStatus.RESOLVED));
        return m;
    }

    private static ResponseEntity<?> notFound(String message) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", message));
    }

    private static String currentEmail() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth == null ? null : auth.getName();
    }
}
