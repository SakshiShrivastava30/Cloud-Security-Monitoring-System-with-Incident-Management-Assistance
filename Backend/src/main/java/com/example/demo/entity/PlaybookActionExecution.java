
package com.example.demo.entity;

import jakarta.persistence.*;
import java.time.OffsetDateTime;

@Entity
@Table(name = "playbook_action_executions")
public class PlaybookActionExecution {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne
    @JoinColumn(name = "execution_id", nullable = false)
    private PlaybookExecution execution;

    @ManyToOne
    @JoinColumn(name = "action_id", nullable = false)
    private PlaybookAction action;

    @Column(nullable = false)
    private String executionStatus = "PENDING";

    private OffsetDateTime startedAt;

    private OffsetDateTime completedAt;

    @Column(length = 2000)
    private String executionResult;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public PlaybookExecution getExecution() {
        return execution;
    }

    public void setExecution(PlaybookExecution execution) {
        this.execution = execution;
    }

    public PlaybookAction getAction() {
        return action;
    }

    public void setAction(PlaybookAction action) {
        this.action = action;
    }

    public String getExecutionStatus() {
        return executionStatus;
    }

    public void setExecutionStatus(String executionStatus) {
        this.executionStatus = executionStatus;
    }

    public OffsetDateTime getStartedAt() {
        return startedAt;
    }

    public void setStartedAt(OffsetDateTime startedAt) {
        this.startedAt = startedAt;
    }

    public OffsetDateTime getCompletedAt() {
        return completedAt;
    }

    public void setCompletedAt(OffsetDateTime completedAt) {
        this.completedAt = completedAt;
    }

    public String getExecutionResult() {
        return executionResult;
    }

    public void setExecutionResult(String executionResult) {
        this.executionResult = executionResult;
    }
}
