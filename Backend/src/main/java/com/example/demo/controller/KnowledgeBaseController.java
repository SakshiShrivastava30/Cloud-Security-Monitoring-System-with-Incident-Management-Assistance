
package com.example.demo.controller;

import com.example.demo.entity.KnowledgeBaseEntry;
import com.example.demo.service.KnowledgeBaseService;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/knowledge-base")
public class KnowledgeBaseController {

    private final KnowledgeBaseService knowledgeBaseService;

    public KnowledgeBaseController(
            KnowledgeBaseService knowledgeBaseService) {
        this.knowledgeBaseService = knowledgeBaseService;
    }

    // GET ALL KNOWLEDGE BASE ENTRIES

    @GetMapping
    public ResponseEntity<List<KnowledgeBaseEntry>> getAllEntries() {
        return ResponseEntity.ok(
                knowledgeBaseService.getAllEntries()
        );
    }

    // GET ENTRY BY ID

    @GetMapping("/{id}")
    public ResponseEntity<?> getEntryById(@PathVariable Long id) {
        try {
            return ResponseEntity.ok(
                    knowledgeBaseService.getEntryById(id)
            );
        } catch (IllegalArgumentException exception) {
            return ResponseEntity.notFound().build();
        }
    }

    // GET ENTRY BY RULE CODE

    @GetMapping("/rule/{ruleCode}")
    public ResponseEntity<?> getEntryByRuleCode(
            @PathVariable String ruleCode) {
        try {
            return ResponseEntity.ok(
                    knowledgeBaseService.getEntryByRuleCode(ruleCode)
            );
        } catch (IllegalArgumentException exception) {
            return ResponseEntity.notFound().build();
        }
    }

    // ADD NEW KNOWLEDGE BASE ENTRY

    @PostMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'ANALYST')")
    public ResponseEntity<?> addEntry(
            @RequestBody KnowledgeBaseEntry entry) {
        try {
            KnowledgeBaseEntry savedEntry =
                    knowledgeBaseService.addEntry(entry);

            return ResponseEntity.status(HttpStatus.CREATED)
                    .body(savedEntry);

        } catch (IllegalArgumentException exception) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", exception.getMessage()));
        }
    }

    // UPDATE KNOWLEDGE BASE ENTRY

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'ANALYST')")
    public ResponseEntity<?> updateEntry(
            @PathVariable Long id,
            @RequestBody KnowledgeBaseEntry entry) {
        try {
            return ResponseEntity.ok(
                    knowledgeBaseService.updateEntry(id, entry)
            );
        } catch (IllegalArgumentException exception) {

            if ("Knowledge Base entry not found".equals(exception.getMessage())) {
                return ResponseEntity.notFound().build();
            }

            return ResponseEntity.badRequest()
                    .body(Map.of("error", exception.getMessage()));
        }
    }

    // DELETE KNOWLEDGE BASE ENTRY

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<?> deleteEntry(@PathVariable Long id) {
        try {
            knowledgeBaseService.deleteEntry(id);

            return ResponseEntity.ok(
                    Map.of("message", "Knowledge Base entry deleted successfully")
            );

        } catch (IllegalArgumentException exception) {
            return ResponseEntity.notFound().build();
        }
    }
}
