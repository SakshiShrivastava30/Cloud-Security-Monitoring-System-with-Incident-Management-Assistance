
package com.example.demo.controller;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import com.example.demo.entity.PlaybookExecution;
import com.example.demo.entity.PlaybookActionExecution;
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
    @PreAuthorize("hasAnyRole('ADMIN', 'ANALYST')")
    public ResponseEntity<PlaybookExecution> executePlaybook(
            @PathVariable Long playbookId,
            @RequestParam(required = false) Long incidentId) {

        PlaybookExecution execution =
                executionService.executePlaybook(playbookId, incidentId);

        return ResponseEntity.status(HttpStatus.CREATED).body(execution);
    }

    @GetMapping("/{playbookId}/executions")
    @PreAuthorize("hasAnyRole('ADMIN', 'ANALYST', 'VIEWER')")
    public ResponseEntity<List<PlaybookExecution>> getExecutionsByPlaybook(
            @PathVariable Long playbookId) {

        return ResponseEntity.ok(
                executionService.getExecutionsByPlaybook(playbookId));
    }

    @GetMapping("/executions/{executionId}/actions")
    @PreAuthorize("hasAnyRole('ADMIN', 'ANALYST', 'VIEWER')")
    public ResponseEntity<List<PlaybookActionExecution>> getActionExecutions(
            @PathVariable Long executionId) {

        return ResponseEntity.ok(
                executionService.getActionExecutions(executionId));
    }

    @GetMapping("/incidents/{incidentId}/executions")
    @PreAuthorize("hasAnyRole('ADMIN', 'ANALYST', 'VIEWER')")
    public ResponseEntity<List<PlaybookExecution>> getExecutionsByIncident(
            @PathVariable Long incidentId) {

        return ResponseEntity.ok(
                executionService.getExecutionsByIncident(incidentId));
    }
}
