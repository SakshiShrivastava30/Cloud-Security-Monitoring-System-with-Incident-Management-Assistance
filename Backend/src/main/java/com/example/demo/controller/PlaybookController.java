
package com.example.demo.controller;

import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import com.example.demo.entity.Playbook;
import com.example.demo.service.PlaybookService;

@RestController
@RequestMapping("/api/playbooks")
public class PlaybookController {

    private final PlaybookService playbookService;

    public PlaybookController(PlaybookService playbookService) {
        this.playbookService = playbookService;
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'ANALYST')")
    public ResponseEntity<Playbook> createPlaybook(
            @RequestBody Playbook playbook) {

        Playbook saved = playbookService.createPlaybook(playbook);

        return ResponseEntity.status(HttpStatus.CREATED).body(saved);
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'ANALYST', 'VIEWER')")
    public ResponseEntity<List<Playbook>> getAllPlaybooks() {
        return ResponseEntity.ok(playbookService.getAllPlaybooks());
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'ANALYST', 'VIEWER')")
    public ResponseEntity<Playbook> getPlaybookById(
            @PathVariable Long id) {

        return ResponseEntity.ok(
                playbookService.getPlaybookById(id));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'ANALYST')")
    public ResponseEntity<Playbook> updatePlaybook(
            @PathVariable Long id,
            @RequestBody Playbook playbook) {

        return ResponseEntity.ok(
                playbookService.updatePlaybook(id, playbook));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Map<String, String>> deletePlaybook(
            @PathVariable Long id) {

        playbookService.deletePlaybook(id);

        return ResponseEntity.ok(
                Map.of("message", "Playbook deleted successfully"));
    }
}
