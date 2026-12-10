package com.example.demo.controller;

import com.example.demo.entity.AuditLog;
import com.example.demo.repository.AuditLogRepository;

import jakarta.persistence.criteria.Predicate;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Audit Trail API. Read-only on purpose: audit records cannot be edited or
 * deleted through the application.
 */
@RestController
@RequestMapping("/api/audit")
@PreAuthorize("hasAnyRole('ADMIN', 'ANALYST')")
public class AuditController {

    private final AuditLogRepository repository;
    private final JdbcTemplate jdbc;

    public AuditController(AuditLogRepository repository, JdbcTemplate jdbc) {
        this.repository = repository;
        this.jdbc = jdbc;
    }

    @GetMapping
    public ResponseEntity<?> list(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String action,
            @RequestParam(required = false) String outcome,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to) {

        if (page < 0 || size < 1) {
            return ResponseEntity.badRequest().body(Map.of("error", "Invalid page or size"));
        }
        Specification<AuditLog> spec;
        try {
            spec = filter(q, action, outcome, parse(from), parse(to));
        } catch (DateTimeParseException e) {
            return ResponseEntity.badRequest().body(Map.of("error", "Invalid from/to date"));
        }

        Page<AuditLog> result = repository.findAll(spec, PageRequest.of(page, Math.min(size, 200),
                Sort.by(Sort.Direction.DESC, "occurredAt").and(Sort.by(Sort.Direction.DESC, "id"))));

        return ResponseEntity.ok(Map.of(
                "logs", result.getContent(),
                "page", result.getNumber(),
                "totalElements", result.getTotalElements(),
                "totalPages", result.getTotalPages()));
    }

    @GetMapping("/stats")
    public Map<String, Object> stats() {
        OffsetDateTime dayAgo = OffsetDateTime.now().minusHours(24);
        Map<String, Object> stats = new LinkedHashMap<>();
        stats.put("total", repository.count());
        stats.put("last24h", count("SELECT COUNT(*) FROM audit_logs WHERE occurred_at >= ?", dayAgo));
        stats.put("failedLast24h", count(
                "SELECT COUNT(*) FROM audit_logs WHERE occurred_at >= ? AND outcome = 'FAILURE'", dayAgo));
        stats.put("failedLogins24h", count(
                "SELECT COUNT(*) FROM audit_logs WHERE occurred_at >= ? AND action = 'LOGIN_FAILED'", dayAgo));
        stats.put("activeUsers24h", count(
                "SELECT COUNT(DISTINCT user_email) FROM audit_logs WHERE occurred_at >= ? AND user_email IS NOT NULL", dayAgo));
        stats.put("actions", jdbc.queryForList(
                "SELECT DISTINCT action FROM audit_logs ORDER BY action", String.class));
        return stats;
    }

    // CSV download of the filtered audit trail (newest 5000 rows)
    @GetMapping("/export")
    public ResponseEntity<String> export(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String action,
            @RequestParam(required = false) String outcome,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to) {

        List<AuditLog> rows = repository.findAll(filter(q, action, outcome, parse(from), parse(to)),
                PageRequest.of(0, 5000, Sort.by(Sort.Direction.DESC, "occurredAt"))).getContent();

        StringBuilder csv = new StringBuilder(
                "id,time,user,role,action,resource,resource_id,outcome,status,ip,details\n");
        for (AuditLog a : rows) {
            csv.append(String.join(",",
                    String.valueOf(a.getId()), cell(a.getOccurredAt()), cell(a.getUserEmail()),
                    cell(a.getUserRole()), cell(a.getAction()), cell(a.getResource()),
                    cell(a.getResourceId()), cell(a.getOutcome()), cell(a.getStatusCode()),
                    cell(a.getIpAddress()), cell(a.getDetails()))).append('\n');
        }
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"audit-trail.csv\"")
                .contentType(new MediaType("text", "csv"))
                .body(csv.toString());
    }

    private static Specification<AuditLog> filter(String q, String action, String outcome,
                                                  OffsetDateTime from, OffsetDateTime to) {
        return (root, query, cb) -> {
            List<Predicate> where = new ArrayList<>();
            if (action != null && !action.isBlank()) where.add(cb.equal(root.get("action"), action.trim()));
            if (outcome != null && !outcome.isBlank()) where.add(cb.equal(root.get("outcome"), outcome.trim()));
            if (from != null) where.add(cb.greaterThanOrEqualTo(root.<OffsetDateTime>get("occurredAt"), from));
            if (to != null) where.add(cb.lessThan(root.<OffsetDateTime>get("occurredAt"), to));
            if (q != null && !q.isBlank()) {
                String like = "%" + q.trim().toLowerCase()
                        .replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
                List<Predicate> any = new ArrayList<>();
                for (String f : List.of("userEmail", "userName", "action", "resource", "resourceId",
                        "details", "ipAddress", "path")) {
                    any.add(cb.like(cb.lower(root.get(f)), like, '\\'));
                }
                where.add(cb.or(any.toArray(new Predicate[0])));
            }
            return cb.and(where.toArray(new Predicate[0]));
        };
    }

    private static OffsetDateTime parse(String value) {
        return value == null || value.isBlank() ? null : OffsetDateTime.parse(value.trim());
    }

    private long count(String sql, Object... args) {
        Long n = jdbc.queryForObject(sql, Long.class, args);
        return n == null ? 0 : n;
    }

    private static String cell(Object value) {
        if (value == null) return "";
        String s = String.valueOf(value);
        if (s.matches("^[=+\\-@].*")) s = "'" + s;   // stop spreadsheet formula injection
        return "\"" + s.replace("\"", "\"\"") + "\"";
    }
}
