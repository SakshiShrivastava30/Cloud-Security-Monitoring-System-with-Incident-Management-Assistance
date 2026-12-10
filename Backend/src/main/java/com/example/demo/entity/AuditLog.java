package com.example.demo.entity;

import jakarta.persistence.*;
import java.time.OffsetDateTime;

/**
 * One row per security-relevant action (login, change, report...).
 * Append-only: there is no update or delete endpoint for audit logs.
 */
@Entity
@Table(
        name = "audit_logs",
        indexes = {
                @Index(name = "idx_audit_logs_occurred_at", columnList = "occurred_at"),
                @Index(name = "idx_audit_logs_user_email", columnList = "user_email")
        }
)
public class AuditLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "occurred_at", nullable = false)
    private OffsetDateTime occurredAt;

    @Column(name = "user_email")
    private String userEmail;

    private String userName;

    private String userRole;

    // e.g. LOGIN, LOGIN_FAILED, CREATE, UPDATE, DELETE, ACKNOWLEDGE, RESOLVE, EXECUTE, REPORT_GENERATED
    @Column(nullable = false, length = 60)
    private String action;

    // e.g. Alert, Incident, Playbook, User, Team, Report
    @Column(length = 60)
    private String resource;

    private String resourceId;

    @Column(length = 10)
    private String httpMethod;

    private String path;

    private Integer statusCode;

    // SUCCESS or FAILURE
    @Column(nullable = false, length = 20)
    private String outcome;

    private String ipAddress;

    @Column(columnDefinition = "TEXT")
    private String details;

    @PrePersist
    public void onCreate() {
        if (occurredAt == null) {
            occurredAt = OffsetDateTime.now();
        }
    }

    public Long getId() { return id; }
    public OffsetDateTime getOccurredAt() { return occurredAt; }
    public void setOccurredAt(OffsetDateTime occurredAt) { this.occurredAt = occurredAt; }
    public String getUserEmail() { return userEmail; }
    public void setUserEmail(String userEmail) { this.userEmail = userEmail; }
    public String getUserName() { return userName; }
    public void setUserName(String userName) { this.userName = userName; }
    public String getUserRole() { return userRole; }
    public void setUserRole(String userRole) { this.userRole = userRole; }
    public String getAction() { return action; }
    public void setAction(String action) { this.action = action; }
    public String getResource() { return resource; }
    public void setResource(String resource) { this.resource = resource; }
    public String getResourceId() { return resourceId; }
    public void setResourceId(String resourceId) { this.resourceId = resourceId; }
    public String getHttpMethod() { return httpMethod; }
    public void setHttpMethod(String httpMethod) { this.httpMethod = httpMethod; }
    public String getPath() { return path; }
    public void setPath(String path) { this.path = path; }
    public Integer getStatusCode() { return statusCode; }
    public void setStatusCode(Integer statusCode) { this.statusCode = statusCode; }
    public String getOutcome() { return outcome; }
    public void setOutcome(String outcome) { this.outcome = outcome; }
    public String getIpAddress() { return ipAddress; }
    public void setIpAddress(String ipAddress) { this.ipAddress = ipAddress; }
    public String getDetails() { return details; }
    public void setDetails(String details) { this.details = details; }
}
