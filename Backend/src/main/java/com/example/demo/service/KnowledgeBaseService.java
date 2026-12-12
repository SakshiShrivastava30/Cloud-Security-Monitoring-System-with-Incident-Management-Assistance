
package com.example.demo.service;

import com.example.demo.entity.KnowledgeBaseEntry;
import com.example.demo.repository.KnowledgeBaseRepository;

import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class KnowledgeBaseService {

    private final KnowledgeBaseRepository repository;

    public KnowledgeBaseService(KnowledgeBaseRepository repository) {
        this.repository = repository;
    }

    // Add a new threat
    public KnowledgeBaseEntry addEntry(KnowledgeBaseEntry entry) {

        validateEntry(entry);

        String ruleCode = entry.getRuleCode().trim().toUpperCase();

        if (repository.existsByRuleCode(ruleCode)) {
            throw new IllegalArgumentException(
                    "Knowledge Base entry already exists for this rule code"
            );
        }

        entry.setRuleCode(ruleCode);
        entry.setSeverity(entry.getSeverity().trim().toUpperCase());

        return repository.save(entry);
    }

    // Get all Knowledge Base entries
    public List<KnowledgeBaseEntry> getAllEntries() {
        return repository.findAll();
    }

    // Get an entry by ID
    public KnowledgeBaseEntry getEntryById(Long id) {

        return repository.findById(id)
                .orElseThrow(() ->
                        new IllegalArgumentException(
                                "Knowledge Base entry not found"
                        )
                );
    }

    // Get an entry by rule code
    public KnowledgeBaseEntry getEntryByRuleCode(String ruleCode) {

        if (ruleCode == null || ruleCode.isBlank()) {
            throw new IllegalArgumentException("Rule code is required");
        }

        return repository.findByRuleCode(
                ruleCode.trim().toUpperCase()
        ).orElseThrow(() ->
                new IllegalArgumentException(
                        "No Knowledge Base entry found for this rule code"
                )
        );
    }
    // Update an existing entry
    public KnowledgeBaseEntry updateEntry(
            Long id,
            KnowledgeBaseEntry updatedEntry) {

        validateEntry(updatedEntry);

        KnowledgeBaseEntry existingEntry = getEntryById(id);

        String ruleCode = updatedEntry.getRuleCode()
                .trim()
                .toUpperCase();

        repository.findByRuleCode(ruleCode).ifPresent(found -> {
            if (!found.getId().equals(id)) {
                throw new IllegalArgumentException(
                        "Another entry already uses this rule code"
                );
            }
        });

        existingEntry.setRuleCode(ruleCode);
        existingEntry.setThreatName(updatedEntry.getThreatName().trim());
        existingEntry.setCategory(updatedEntry.getCategory());
        existingEntry.setDescription(updatedEntry.getDescription());
        existingEntry.setSeverity(updatedEntry.getSeverity().trim().toUpperCase());
        existingEntry.setRiskWeight(updatedEntry.getRiskWeight());
        existingEntry.setInvestigationSteps(
                updatedEntry.getInvestigationSteps()
        );
        existingEntry.setMitigationSteps(
                updatedEntry.getMitigationSteps()
        );

        return repository.save(existingEntry);
    }

    // Delete an entry
    public void deleteEntry(Long id) {
        KnowledgeBaseEntry entry = getEntryById(id);
        repository.delete(entry);
    }

    // Validate input
    private void validateEntry(KnowledgeBaseEntry entry) {

        if (entry == null) {
            throw new IllegalArgumentException(
                    "Knowledge Base entry cannot be empty"
            );
        }

        if (entry.getRuleCode() == null ||
                entry.getRuleCode().isBlank()) {
            throw new IllegalArgumentException(
                    "Rule code is required"
            );
        }

        if (entry.getThreatName() == null ||
                entry.getThreatName().isBlank()) {
            throw new IllegalArgumentException(
                    "Threat name is required"
            );
        }

        if (entry.getRiskWeight() == null ||
                entry.getRiskWeight() < 0 ||
                entry.getRiskWeight() > 100) {
            throw new IllegalArgumentException(
                    "Risk weight must be between 0 and 100"
            );
        }

        if (entry.getSeverity() == null ||
                !List.of("LOW", "MEDIUM", "HIGH", "CRITICAL")
                        .contains(entry.getSeverity().trim().toUpperCase())) {
            throw new IllegalArgumentException(
                    "Invalid severity"
            );
        }
    }
}
