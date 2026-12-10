package com.example.demo.entity;

import jakarta.persistence.*;
import java.time.OffsetDateTime;

@Entity
@Table(
    name = "alerts",
    indexes = {
        @Index(name = "idx_alerts_created_at", columnList = "created_at"),
        @Index(name = "idx_alerts_status", columnList = "status"),
        @Index(name = "idx_alerts_rule_group", columnList = "rule_code, group_key")
    }
)
public class Alert {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long monitorEventId;

    // Affected asset (filled when the event came from a discovered agent)
    @Column(name = "asset_id")
    private String assetId;

    @Column(name = "asset_name")
    private String assetName;

    @Column(name = "asset_ip_address")
    private String assetIpAddress;

    @Column(name = "asset_provider")
    private String assetProvider;

    @Column(nullable = false)
    private String ruleCode;

    @Column(nullable = false, unique = true)
    private String deduplicationKey;

    @Column(nullable = false)
    private String title;

    @Column(columnDefinition = "TEXT")
    private String description;

    private String category;
    private String source;
    private String eventType;
    private String sourceIp;
    private String domain;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private AlertSeverity severity;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private AlertStatus status;

    private OffsetDateTime eventTimestamp;

    @Column(nullable = false)
    private OffsetDateTime createdAt;

    private OffsetDateTime updatedAt;
    private OffsetDateTime acknowledgedAt;
    private OffsetDateTime resolvedAt;

    // ---- Grouping: repeats of the same problem update one open alert ----

    /** What the alert is about (file, user, startup entry...). Same rule + groupKey = same alert. */
    @Column(name = "group_key", length = 500)
    private String groupKey;

    /** How many matching events have been seen (null on alerts created before grouping = 1). */
    private Integer occurrenceCount;

    private OffsetDateTime lastSeenAt;

    private Long lastMonitorEventId;

    /** Why the rule fired, from the agent's findings (e.g. "Why: double_extension... (high)"). */
    @Column(columnDefinition = "TEXT")
    private String explanation;

    public Alert() {
    }

    @PrePersist
    protected void onCreate() {
        OffsetDateTime now = OffsetDateTime.now();

        if (createdAt == null) {
            createdAt = now;
        }

        updatedAt = now;

        if (status == null) {
            status = AlertStatus.NEW;
        }
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = OffsetDateTime.now();
    }

    // Getters and Setters

    public String getGroupKey() { return groupKey; }
    public void setGroupKey(String groupKey) { this.groupKey = groupKey; }

    public int getOccurrenceCount() { return occurrenceCount == null ? 1 : occurrenceCount; }
    public void setOccurrenceCount(Integer occurrenceCount) { this.occurrenceCount = occurrenceCount; }

    public OffsetDateTime getLastSeenAt() { return lastSeenAt != null ? lastSeenAt : eventTimestamp; }
    public void setLastSeenAt(OffsetDateTime lastSeenAt) { this.lastSeenAt = lastSeenAt; }

    public Long getLastMonitorEventId() { return lastMonitorEventId != null ? lastMonitorEventId : monitorEventId; }
    public void setLastMonitorEventId(Long lastMonitorEventId) { this.lastMonitorEventId = lastMonitorEventId; }

    public String getExplanation() { return explanation; }
    public void setExplanation(String explanation) { this.explanation = explanation; }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getMonitorEventId() {
        return monitorEventId;
    }

    public void setMonitorEventId(Long monitorEventId) {
        this.monitorEventId = monitorEventId;
    }

    public String getRuleCode() {
        return ruleCode;
    }

    public void setRuleCode(String ruleCode) {
        this.ruleCode = ruleCode;
    }

    public String getDeduplicationKey() {
        return deduplicationKey;
    }

    public void setDeduplicationKey(String deduplicationKey) {
        this.deduplicationKey = deduplicationKey;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getCategory() {
        return category;
    }

    public void setCategory(String category) {
        this.category = category;
    }

    public String getSource() {
        return source;
    }

    public void setSource(String source) {
        this.source = source;
    }

    public String getEventType() {
        return eventType;
    }

    public void setEventType(String eventType) {
        this.eventType = eventType;
    }

    public String getSourceIp() {
        return sourceIp;
    }

    public void setSourceIp(String sourceIp) {
        this.sourceIp = sourceIp;
    }

    public String getDomain() {
        return domain;
    }

    public void setDomain(String domain) {
        this.domain = domain;
    }

    public AlertSeverity getSeverity() {
        return severity;
    }

    public void setSeverity(AlertSeverity severity) {
        this.severity = severity;
    }

    public AlertStatus getStatus() {
        return status;
    }

    public void setStatus(AlertStatus status) {
        this.status = status;
    }

    public OffsetDateTime getEventTimestamp() {
        return eventTimestamp;
    }

    public void setEventTimestamp(OffsetDateTime eventTimestamp) {
        this.eventTimestamp = eventTimestamp;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(OffsetDateTime createdAt) {
        this.createdAt = createdAt;
    }

    public OffsetDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(OffsetDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }

    public OffsetDateTime getAcknowledgedAt() {
        return acknowledgedAt;
    }

    public void setAcknowledgedAt(OffsetDateTime acknowledgedAt) {
        this.acknowledgedAt = acknowledgedAt;
    }

    public OffsetDateTime getResolvedAt() {
        return resolvedAt;
    }

    public void setResolvedAt(OffsetDateTime resolvedAt) {
        this.resolvedAt = resolvedAt;
    }

    public String getAssetId() { return assetId; }
    public void setAssetId(String assetId) { this.assetId = assetId; }

    public String getAssetName() { return assetName; }
    public void setAssetName(String assetName) { this.assetName = assetName; }

    public String getAssetIpAddress() { return assetIpAddress; }
    public void setAssetIpAddress(String assetIpAddress) { this.assetIpAddress = assetIpAddress; }

    public String getAssetProvider() { return assetProvider; }
    public void setAssetProvider(String assetProvider) { this.assetProvider = assetProvider; }
}
