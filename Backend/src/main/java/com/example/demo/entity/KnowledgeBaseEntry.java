package com.example.demo.entity;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.persistence.*;

import java.time.OffsetDateTime;

/**
 * Knowledge Base: one entry per alert rule, with what the threat is, how
 * risky it is and how to investigate and fix it. Based on Bhuvan's design.
 * The risk weight feeds the Risk Scoring Engine.
 */
@Entity
@Table(name = "knowledge_base_entries")
public class KnowledgeBaseEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true)
    private String ruleCode;

    @Column(nullable = false)
    private String threatName;

    private String category;

    @Column(columnDefinition = "TEXT")
    private String description;

    private String severity;

    /** 0-100: how much one alert of this kind adds to an asset's risk. */
    private Integer riskWeight;

    /** MITRE ATT&CK technique, e.g. "T1110 Brute Force". */
    private String mitreTechnique;

    /** One step per line. */
    @Column(columnDefinition = "TEXT")
    private String investigationSteps;

    /** One step per line. */
    @Column(columnDefinition = "TEXT")
    private String mitigationSteps;

    /** Shipped with the system for one of our alert rules; can be edited, not deleted. */
    @Column(nullable = false)
    private boolean builtIn = false;

    private String updatedBy;

    private OffsetDateTime createdAt;
    private OffsetDateTime updatedAt;

    @PrePersist
    protected void onCreate() {
        OffsetDateTime now = OffsetDateTime.now();
        if (createdAt == null) createdAt = now;
        updatedAt = now;
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = OffsetDateTime.now();
    }

    public Long getId() { return id; }
    // Read-only in JSON so a request body can never pick which row it overwrites.
    @JsonProperty(access = JsonProperty.Access.READ_ONLY)
    public void setId(Long id) { this.id = id; }

    public String getRuleCode() { return ruleCode; }
    public void setRuleCode(String ruleCode) { this.ruleCode = ruleCode; }

    public String getThreatName() { return threatName; }
    public void setThreatName(String threatName) { this.threatName = threatName; }

    public String getCategory() { return category; }
    public void setCategory(String category) { this.category = category; }

    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }

    public String getSeverity() { return severity; }
    public void setSeverity(String severity) { this.severity = severity; }

    public Integer getRiskWeight() { return riskWeight; }
    public void setRiskWeight(Integer riskWeight) { this.riskWeight = riskWeight; }

    public String getMitreTechnique() { return mitreTechnique; }
    public void setMitreTechnique(String mitreTechnique) { this.mitreTechnique = mitreTechnique; }

    public String getInvestigationSteps() { return investigationSteps; }
    public void setInvestigationSteps(String investigationSteps) { this.investigationSteps = investigationSteps; }

    public String getMitigationSteps() { return mitigationSteps; }
    public void setMitigationSteps(String mitigationSteps) { this.mitigationSteps = mitigationSteps; }

    public boolean isBuiltIn() { return builtIn; }
    @JsonProperty(access = JsonProperty.Access.READ_ONLY)
    public void setBuiltIn(boolean builtIn) { this.builtIn = builtIn; }

    public String getUpdatedBy() { return updatedBy; }
    @JsonProperty(access = JsonProperty.Access.READ_ONLY)
    public void setUpdatedBy(String updatedBy) { this.updatedBy = updatedBy; }

    public OffsetDateTime getCreatedAt() { return createdAt; }
    public OffsetDateTime getUpdatedAt() { return updatedAt; }
}
