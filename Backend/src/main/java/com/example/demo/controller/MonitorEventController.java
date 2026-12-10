
package com.example.demo.controller;

import com.example.demo.entity.MonitorEvent;
import com.example.demo.event.MonitorEventsSavedEvent;
import com.example.demo.repository.MonitorEventRepository;
import com.example.demo.service.AlertService;
import com.example.demo.service.MonitorEventStreamService;

import com.fasterxml.jackson.annotation.JsonProperty;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@RestController
@RequestMapping("/api/monitor/events")
public class MonitorEventController {

    private final MonitorEventRepository eventRepository;
    private final AlertService alertService;
    private final MonitorEventStreamService streamService;
    private final ApplicationEventPublisher eventPublisher;

    @Value("${monitor.agent.api-key:}")
    private String configuredApiKey;

    public MonitorEventController(
            MonitorEventRepository eventRepository,
            AlertService alertService,
            MonitorEventStreamService streamService,
            ApplicationEventPublisher eventPublisher) {

        this.eventRepository = eventRepository;
        this.alertService = alertService;
        this.streamService = streamService;
        this.eventPublisher = eventPublisher;
    }

    // ================= PYTHON AGENT: RECEIVE EVENTS =================

    @PostMapping("/batch")
    @Transactional
    public ResponseEntity<?> receiveEvents(
            @RequestHeader(value = "X-Agent-Key", required = false)
            String agentKey,
            @RequestBody List<MonitorEventRequest> requests) {

        if (!isValidAgentKey(agentKey)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of(
                            "error",
                            "Invalid monitoring agent API key"
                    ));
        }

        if (requests == null || requests.isEmpty()) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "Event list cannot be empty"));
        }

        if (requests.size() > 500) {
            return ResponseEntity.badRequest()
                    .body(Map.of(
                            "error",
                            "Maximum 500 events allowed per batch"
                    ));
        }

        List<MonitorEvent> eventsToSave = new ArrayList<>();

        Set<Long> seenIds = new HashSet<>();

        int duplicates = 0;

        try {

            for (MonitorEventRequest request : requests) {

                if (request.timestamp() == null ||
                    request.eventCategory() == null ||
                    request.eventType() == null ||
                    request.source() == null) {

                    return ResponseEntity.badRequest()
                            .body(Map.of(
                                    "error",
                                    "Required event fields are missing"
                            ));
                }

                Long sourceId = request.sourceEventId();

                if (sourceId != null) {

                    if (!seenIds.add(sourceId) ||
                        eventRepository.findBySourceEventId(sourceId).isPresent()) {

                        duplicates++;
                        continue;
                    }
                }

                MonitorEvent event = new MonitorEvent();

                event.setSourceEventId(sourceId);
                event.setAgentId(request.agentId() == null || request.agentId().isBlank()
                        ? null : request.agentId().trim());

                event.setTimestamp(
                        OffsetDateTime.parse(request.timestamp())
                );

                event.setEventCategory(request.eventCategory());
                event.setEventType(request.eventType());
                event.setSource(request.source());

                event.setUsername(request.username());
                event.setProcessId(request.processId());
                event.setParentProcessId(request.parentProcessId());
                event.setFilePath(request.filePath());

                event.setSourceIp(request.sourceIp());
                event.setDestinationIp(request.destinationIp());
                event.setDomain(request.domain());

                event.setSeverity(
                        request.severity() != null
                                ? request.severity()
                                : "unknown"
                );

                event.setDetailsJson(
                        request.detailsJson() != null
                                ? request.detailsJson()
                                : "{}"
                );

                event.setCollectionStatus(
                        request.collectionStatus() != null
                                ? request.collectionStatus()
                                : "collected"
                );

                event.setCollector(request.collector());

                eventsToSave.add(event);
            }

        } catch (DateTimeParseException exception) {

            return ResponseEntity.badRequest()
                    .body(Map.of(
                            "error",
                            "Invalid event timestamp format"
                    ));
        }

        // STEP 1: Save new monitoring events
        List<MonitorEvent> savedEvents =
                eventRepository.saveAll(eventsToSave);

        // STEP 2: Evaluate saved events using Alert Engine
        int alertsCreated = 0;

        for (MonitorEvent savedEvent : savedEvents) {

            boolean alertGenerated =
                    alertService.evaluateAndCreate(savedEvent);

            if (alertGenerated) {
                alertsCreated++;
            }
        }

        // STEP 3: Notify live dashboards. Delivered only after this
        // transaction commits (see MonitorEventStreamService).
        if (!savedEvents.isEmpty()) {
            eventPublisher.publishEvent(new MonitorEventsSavedEvent(savedEvents));
        }

        // STEP 4: Return ingestion and alert statistics
        return ResponseEntity.ok(
                Map.of(
                        "message",
                        "Monitoring events processed successfully",

                        "received",
                        requests.size(),

                        "inserted",
                        savedEvents.size(),

                        "duplicates",
                        duplicates,

                        "alertsCreated",
                        alertsCreated
                )
        );
    }

    // ================= DASHBOARD: GET ALL EVENTS =================

    @GetMapping
    public ResponseEntity<?> getEvents(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String severity,
            @RequestParam(defaultValue = "false") boolean notable,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(defaultValue = "desc") String sort) {

        if (page < 0 || size < 1) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "Invalid page or size"));
        }

        size = Math.min(size, 200);

        // Optional time window (ISO-8601 with offset, e.g. 2026-12-02T00:00:00+05:30
        // or ...Z): from is inclusive, to is exclusive. Lets the UI open any past day.
        OffsetDateTime fromTime;
        OffsetDateTime toTime;
        try {
            fromTime = (from == null || from.isBlank()) ? null : OffsetDateTime.parse(from.trim());
            toTime = (to == null || to.isBlank()) ? null : OffsetDateTime.parse(to.trim());
        } catch (DateTimeParseException e) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "Invalid from/to date. Use ISO-8601, e.g. 2026-12-02T00:00:00Z"));
        }

        Sort.Direction direction = "asc".equalsIgnoreCase(sort)
                ? Sort.Direction.ASC : Sort.Direction.DESC;

        Page<MonitorEvent> result = eventRepository.findAll(
                eventFilter(q, category, severity, notable, fromTime, toTime),
                PageRequest.of(
                        page,
                        size,
                        Sort.by(direction, "timestamp").and(Sort.by(direction, "id"))
                )
        );

        return ResponseEntity.ok(
                Map.of(
                        "events", result.getContent(),
                        "page", result.getNumber(),
                        "size", result.getSize(),
                        "totalElements", result.getTotalElements(),
                        "totalPages", result.getTotalPages()
                )
        );
    }

    // Optional filters for GET /api/monitor/events, applied in PostgreSQL so they
    // search every stored event, not just one page. Blank values are ignored.
    // notable=true hides routine noise (same rule as the dashboard feed):
    // resource snapshots, and informational events in the Windows Temp folder.
    private static Specification<MonitorEvent> eventFilter(
            String q, String category, String severity, boolean notable,
            OffsetDateTime from, OffsetDateTime to) {

        return (root, query, cb) -> {
            List<jakarta.persistence.criteria.Predicate> where = new ArrayList<>();

            if (category != null && !category.isBlank()) {
                where.add(cb.equal(cb.lower(root.get("eventCategory")),
                        category.trim().toLowerCase()));
            }
            if (severity != null && !severity.isBlank()) {
                // One value, or several separated by commas (e.g. "critical,high").
                List<String> wanted = new ArrayList<>();
                for (String part : severity.split(",")) {
                    if (!part.isBlank()) wanted.add(part.trim().toLowerCase());
                }
                if (!wanted.isEmpty()) {
                    where.add(cb.lower(cb.coalesce(root.get("severity"), "informational")).in(wanted));
                }
            }
            if (from != null) {
                where.add(cb.greaterThanOrEqualTo(root.<OffsetDateTime>get("timestamp"), from));
            }
            if (to != null) {
                where.add(cb.lessThan(root.<OffsetDateTime>get("timestamp"), to));
            }
            if (q != null && !q.isBlank()) {
                String text = q.trim().toLowerCase()
                        .replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
                String like = "%" + text + "%";
                List<jakarta.persistence.criteria.Predicate> any = new ArrayList<>();
                for (String field : List.of("filePath", "eventType", "eventCategory", "source",
                        "username", "domain", "sourceIp", "destinationIp", "collector")) {
                    any.add(cb.like(cb.lower(root.get(field)), like, '\\'));
                }
                where.add(cb.or(any.toArray(new jakarta.persistence.criteria.Predicate[0])));
            }
            if (notable) {
                where.add(cb.notLike(cb.lower(root.get("eventType")), "%snapshot%"));
                where.add(cb.or(
                        cb.isNull(root.get("filePath")),
                        cb.notLike(cb.lower(root.get("filePath")), "%\\appdata\\local\\temp\\%", '!'),  // '!' escape: backslashes are literal
                        cb.notEqual(cb.lower(cb.coalesce(root.get("severity"), "informational")),
                                "informational")));
            }
            return cb.and(where.toArray(new jakarta.persistence.criteria.Predicate[0]));
        };
    }

    // ================= DASHBOARD: LIVE EVENT STREAM (SSE) =================
    // Same access rule as GET /api/monitor/events (JWT with ADMIN/ANALYST/VIEWER).

    @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter streamEvents() {
        return streamService.subscribe();
    }

    // ================= API KEY VALIDATION =================

    private boolean isValidAgentKey(String suppliedKey) {

        if (configuredApiKey == null ||
            configuredApiKey.isBlank() ||
            suppliedKey == null) {

            return false;
        }

        return MessageDigest.isEqual(
                configuredApiKey.getBytes(StandardCharsets.UTF_8),
                suppliedKey.getBytes(StandardCharsets.UTF_8)
        );
    }

    // ================= REQUEST DTO =================

    public record MonitorEventRequest(

            @JsonProperty("id")
            Long sourceEventId,

            @JsonProperty("timestamp")
            String timestamp,

            @JsonProperty("event_category")
            String eventCategory,

            @JsonProperty("event_type")
            String eventType,

            @JsonProperty("source")
            String source,

            @JsonProperty("username")
            String username,

            @JsonProperty("process_id")
            Integer processId,

            @JsonProperty("parent_process_id")
            Integer parentProcessId,

            @JsonProperty("file_path")
            String filePath,

            @JsonProperty("source_ip")
            String sourceIp,

            @JsonProperty("destination_ip")
            String destinationIp,

            @JsonProperty("domain")
            String domain,

            @JsonProperty("severity")
            String severity,

            @JsonProperty("details_json")
            String detailsJson,

            @JsonProperty("collection_status")
            String collectionStatus,

            @JsonProperty("collector")
            String collector,

            // Optional: sent by newer agents so alerts can be linked to the asset.
            @JsonProperty("agent_id")
            String agentId
    ) {}
}
