package com.example.demo.service;

import com.example.demo.entity.KnowledgeBaseEntry;
import com.example.demo.repository.KnowledgeBaseRepository;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Knowledge Base (originally by Bhuvan). Adds a built-in entry for every rule
 * of the alert engine on startup, and gives the Risk Scoring Engine the risk
 * weight of each rule.
 */
@Service
public class KnowledgeBaseService {

    private static final Logger log = LoggerFactory.getLogger(KnowledgeBaseService.class);

    public static final List<String> SEVERITIES = List.of("LOW", "MEDIUM", "HIGH", "CRITICAL");

    private final KnowledgeBaseRepository repository;

    /** ruleCode -> risk weight, so scoring does not query once per alert. */
    private final Map<String, Integer> weightCache = new ConcurrentHashMap<>();

    public KnowledgeBaseService(KnowledgeBaseRepository repository) {
        this.repository = repository;
    }

    // ---------------- built-in entries ----------------

    /** Adds missing built-in entries. Never changes an entry someone edited. */
    @EventListener(ApplicationReadyEvent.class)
    @Transactional
    public void seedBuiltInEntries() {
        int added = 0;
        for (KnowledgeBaseEntry e : KnowledgeBaseDefaults.entries()) {
            if (!repository.existsByRuleCode(e.getRuleCode())) {
                e.setBuiltIn(true);
                e.setUpdatedBy("system");
                repository.save(e);
                added++;
            }
        }
        weightCache.clear();
        if (added > 0) {
            log.info("Knowledge Base: added {} built-in entries", added);
        }
    }

    // ---------------- reads ----------------

    @Transactional(readOnly = true)
    public List<KnowledgeBaseEntry> getAllEntries() {
        return repository.findAllByOrderByRiskWeightDescThreatNameAsc();
    }

    @Transactional(readOnly = true)
    public KnowledgeBaseEntry getEntryById(Long id) {
        return repository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Knowledge Base entry not found"));
    }

    @Transactional(readOnly = true)
    public Optional<KnowledgeBaseEntry> findByRuleCode(String ruleCode) {
        if (ruleCode == null || ruleCode.isBlank()) return Optional.empty();
        return repository.findByRuleCode(ruleCode.trim().toUpperCase(Locale.ROOT));
    }

    /** Risk weight for a rule, or null when the Knowledge Base has no entry. */
    public Integer riskWeight(String ruleCode) {
        if (ruleCode == null) return null;
        String key = ruleCode.trim().toUpperCase(Locale.ROOT);
        Integer cached = weightCache.get(key);
        if (cached != null) return cached < 0 ? null : cached;
        Integer w = repository.findByRuleCode(key).map(KnowledgeBaseEntry::getRiskWeight).orElse(null);
        weightCache.put(key, w == null ? -1 : w);
        return w;
    }

    // ---------------- changes ----------------

    @Transactional
    public KnowledgeBaseEntry addEntry(KnowledgeBaseEntry entry, String actor) {
        validateEntry(entry);
        String ruleCode = normalizeCode(entry.getRuleCode());
        if (repository.existsByRuleCode(ruleCode)) {
            throw new IllegalArgumentException("Knowledge Base entry already exists for this rule code");
        }
        entry.setId(null);   // always a new row
        entry.setRuleCode(ruleCode);
        entry.setThreatName(entry.getThreatName().trim());
        entry.setSeverity(entry.getSeverity().trim().toUpperCase(Locale.ROOT));
        entry.setBuiltIn(false);
        entry.setUpdatedBy(actor);
        weightCache.remove(ruleCode);
        return repository.save(entry);
    }

    @Transactional
    public KnowledgeBaseEntry updateEntry(Long id, KnowledgeBaseEntry updated, String actor) {
        validateEntry(updated);
        KnowledgeBaseEntry existing = getEntryById(id);
        String ruleCode = normalizeCode(updated.getRuleCode());

        // Built-in entries stay linked to their alert rule.
        if (existing.isBuiltIn() && !existing.getRuleCode().equals(ruleCode)) {
            throw new IllegalArgumentException("The rule code of a built-in entry cannot be changed");
        }
        repository.findByRuleCode(ruleCode).ifPresent(found -> {
            if (!found.getId().equals(id)) {
                throw new IllegalArgumentException("Another entry already uses this rule code");
            }
        });

        weightCache.remove(existing.getRuleCode());
        existing.setRuleCode(ruleCode);
        existing.setThreatName(updated.getThreatName().trim());
        existing.setCategory(updated.getCategory());
        existing.setDescription(updated.getDescription());
        existing.setSeverity(updated.getSeverity().trim().toUpperCase(Locale.ROOT));
        existing.setRiskWeight(updated.getRiskWeight());
        existing.setMitreTechnique(updated.getMitreTechnique());
        existing.setInvestigationSteps(updated.getInvestigationSteps());
        existing.setMitigationSteps(updated.getMitigationSteps());
        existing.setUpdatedBy(actor);
        weightCache.remove(ruleCode);
        return repository.save(existing);
    }

    @Transactional
    public void deleteEntry(Long id) {
        KnowledgeBaseEntry entry = getEntryById(id);
        if (entry.isBuiltIn()) {
            throw new IllegalStateException("Built-in entries belong to an alert rule and cannot be deleted. Edit it instead.");
        }
        weightCache.remove(entry.getRuleCode());
        repository.delete(entry);
    }

    private static String normalizeCode(String code) {
        return code.trim().toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9_]+", "_");
    }

    private void validateEntry(KnowledgeBaseEntry entry) {
        if (entry == null) {
            throw new IllegalArgumentException("Knowledge Base entry cannot be empty");
        }
        if (entry.getRuleCode() == null || entry.getRuleCode().isBlank()) {
            throw new IllegalArgumentException("Rule code is required");
        }
        if (entry.getThreatName() == null || entry.getThreatName().isBlank()) {
            throw new IllegalArgumentException("Threat name is required");
        }
        if (entry.getRiskWeight() == null || entry.getRiskWeight() < 0 || entry.getRiskWeight() > 100) {
            throw new IllegalArgumentException("Risk weight must be between 0 and 100");
        }
        if (entry.getSeverity() == null
                || !SEVERITIES.contains(entry.getSeverity().trim().toUpperCase(Locale.ROOT))) {
            throw new IllegalArgumentException("Severity must be LOW, MEDIUM, HIGH or CRITICAL");
        }
    }
}
