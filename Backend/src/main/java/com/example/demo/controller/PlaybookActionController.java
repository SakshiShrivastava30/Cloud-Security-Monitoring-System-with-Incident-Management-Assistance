
package com.example.demo.controller;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import com.example.demo.entity.PlaybookAction;
import com.example.demo.service.PlaybookActionService;

@RestController
@RequestMapping("/api/playbooks/{playbookId}/actions")
public class PlaybookActionController {

    private final PlaybookActionService actionService;

    public PlaybookActionController(
            PlaybookActionService actionService) {
        this.actionService = actionService;
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'ANALYST')")
    public ResponseEntity<PlaybookAction> createAction(
            @PathVariable Long playbookId,
            @RequestBody PlaybookAction action) {

        PlaybookAction saved =
                actionService.createAction(playbookId, action);

        return ResponseEntity.status(HttpStatus.CREATED).body(saved);
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'ANALYST', 'VIEWER')")
    public ResponseEntity<List<PlaybookAction>> getActions(
            @PathVariable Long playbookId) {

        return ResponseEntity.ok(
                actionService.getActions(playbookId));
    }
}
