package com.example.demo.entity;

import jakarta.persistence.*;
import java.time.OffsetDateTime;

@Entity
@Table(name = "incident_activities")
public class IncidentActivity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long incidentId;

    @Column(nullable = false, length = 60)
    private String action;

    @Column(columnDefinition = "TEXT")
    private String details;

    private Long actorUserId;
    private String actorName;
    private String actorEmail;
    private String actorRole;

    @Column(nullable = false)
    private OffsetDateTime occurredAt;

    @PrePersist
    public void onCreate() {
        if (occurredAt == null) {
            occurredAt = OffsetDateTime.now();
        }
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Long getIncidentId() { return incidentId; }
    public void setIncidentId(Long incidentId) { this.incidentId = incidentId; }

    public String getAction() { return action; }
    public void setAction(String action) { this.action = action; }

    public String getDetails() { return details; }
    public void setDetails(String details) { this.details = details; }

    public Long getActorUserId() { return actorUserId; }
    public void setActorUserId(Long actorUserId) {
        this.actorUserId = actorUserId;
    }

    public String getActorName() { return actorName; }
    public void setActorName(String actorName) {
        this.actorName = actorName;
    }

    public String getActorEmail() { return actorEmail; }
    public void setActorEmail(String actorEmail) {
        this.actorEmail = actorEmail;
    }

    public String getActorRole() { return actorRole; }
    public void setActorRole(String actorRole) {
        this.actorRole = actorRole;
    }

    public OffsetDateTime getOccurredAt() { return occurredAt; }
    public void setOccurredAt(OffsetDateTime occurredAt) {
        this.occurredAt = occurredAt;
    }
}