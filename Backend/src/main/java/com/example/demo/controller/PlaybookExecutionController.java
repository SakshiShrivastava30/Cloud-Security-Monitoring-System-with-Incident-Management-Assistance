
package com.example.demo.controller;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;

import java.util.List;
import com.example.demo.entity.PlaybookActionExecution;

import org.springframework.web.bind.annotation.*;

import com.example.demo.entity.PlaybookExecution;
import com.example.demo.service.PlaybookExecutionService;

@RestController
@RequestMapping("/api/playbooks")
public class PlaybookExecutionController {

    private final PlaybookExecutionService executionService;

    public PlaybookExecutionController(
            PlaybookExecutionService executionService) {
        this.executionService = executionService;
    }

    @PostMapping("/{playbookId}/execute")
    @ResponseStatus(HttpStatus.CREATED) // 201, idea from Bhuvan's v6
    @PreAuthorize("hasAnyRole('ADMIN', 'ANALYST')")
    public PlaybookExecution executePlaybook(
            @PathVariable Long playbookId,
            @RequestParam(required = false) Long incidentId) {

        return executionService.executePlaybook(playbookId, incidentId);
    }

    @GetMapping("/{playbookId}/executions")
    @PreAuthorize("hasAnyRole('ADMIN', 'ANALYST', 'VIEWER')")
    public List<PlaybookExecution> getExecutionHistory(
            @PathVariable Long playbookId) {

        return executionService.getExecutionHistory(playbookId);
    }

    @GetMapping("/executions/{executionId}/actions")
    @PreAuthorize("hasAnyRole('ADMIN', 'ANALYST', 'VIEWER')")
    public List<PlaybookActionExecution> getActionExecutionHistory(
            @PathVariable Long executionId) {
        return executionService.getActionExecutionHistory(executionId);
    }

    // Playbook runs linked to an existing incident (incidents table from main)
    @GetMapping("/incidents/{incidentId}/executions")
    @PreAuthorize("hasAnyRole('ADMIN', 'ANALYST', 'VIEWER')")
    public List<PlaybookExecution> getExecutionsByIncident(
            @PathVariable Long incidentId) {
        return executionService.getExecutionsByIncident(incidentId);
    }

}
