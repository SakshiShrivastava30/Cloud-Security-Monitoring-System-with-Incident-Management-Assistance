package com.example.demo.controller;

import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;

/**
 * Returns playbook validation errors (400 / 404 / 409) as JSON with a readable
 * message. Without this, Spring forwards the error to /error, which Spring
 * Security blocks, so the frontend only saw "HTTP 401".
 * Scoped to the playbook controllers so other modules are unaffected.
 */
@RestControllerAdvice(assignableTypes = {
        PlaybookController.class,
        PlaybookActionController.class,
        PlaybookExecutionController.class
})
public class PlaybookErrorHandler {

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, String>> handle(ResponseStatusException ex) {
        String message = ex.getReason() != null ? ex.getReason() : ex.getMessage();
        return ResponseEntity.status(ex.getStatusCode())
                .body(Map.of("error", message));
    }
}
