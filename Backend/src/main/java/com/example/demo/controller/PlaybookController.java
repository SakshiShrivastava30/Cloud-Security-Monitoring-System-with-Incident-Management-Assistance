
package com.example.demo.controller;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;

import java.util.List;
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

    // Create playbook
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED) // 201, idea from Bhuvan's v6
    @PreAuthorize("hasAnyRole('ADMIN', 'ANALYST')")
    public Playbook createPlaybook(@RequestBody Playbook playbook) {


        return playbookService.createPlaybook(playbook);
    }

    // Get all playbooks
    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'ANALYST', 'VIEWER')")
    public List<Playbook> getAllPlaybooks() {
        return playbookService.getAllPlaybooks();
    }

    // Get playbook by ID
    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'ANALYST', 'VIEWER')")
    public Playbook getPlaybookById(@PathVariable Long id) {
        return playbookService.getPlaybookById(id);
    }

    // Update playbook
    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'ANALYST')")
    public Playbook updatePlaybook(
            @PathVariable Long id,
            @RequestBody Playbook playbook) {
        return playbookService.updatePlaybook(id, playbook);
    }

    // Delete playbook
    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'ANALYST')")
    public String deletePlaybook(@PathVariable Long id) {
        playbookService.deletePlaybook(id);
        return "Playbook deleted successfully";
    }
}
