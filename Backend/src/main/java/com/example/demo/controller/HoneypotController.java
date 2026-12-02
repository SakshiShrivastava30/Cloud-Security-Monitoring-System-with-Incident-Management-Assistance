
package com.example.demo.controller;

import com.example.demo.entity.MonitorEvent;
import com.example.demo.repository.MonitorEventRepository;
import com.example.demo.service.AlertService;

import jakarta.servlet.http.HttpServletRequest;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/honeypot")
public class HoneypotController {

    private static final Logger logger =
            LoggerFactory.getLogger(HoneypotController.class);

    private final MonitorEventRepository eventRepository;
    private final AlertService alertService;

    public HoneypotController(
            MonitorEventRepository eventRepository,
            AlertService alertService) {

        this.eventRepository = eventRepository;
        this.alertService = alertService;
    }

    // Normal honeypot interactions
    @RequestMapping(
            value = {"/admin", "/dashboard", "/login"},
            method = {RequestMethod.GET, RequestMethod.POST}
    )
    public ResponseEntity<Map<String, String>> handleHoneypotInteraction(
            HttpServletRequest request) {

        recordHoneypotEvent(
                request,
                "HONEYPOT_INTERACTION",
                "HIGH"
        );

        return notFoundResponse();
    }

    // Sensitive resource access
    @RequestMapping(
            value = {
                    "/api-key",
                    "/api-keys",
                    "/credentials",
                    "/secrets",
                    "/token"
            },
            method = {
                    RequestMethod.GET,
                    RequestMethod.POST,
                    RequestMethod.PUT,
                    RequestMethod.PATCH,
                    RequestMethod.DELETE
            }
    )
    public ResponseEntity<Map<String, String>> handleSensitiveAccess(
            HttpServletRequest request) {

        recordHoneypotEvent(
                request,
                "HONEYPOT_API_KEY_ACCESS",
                "CRITICAL"
        );

        return notFoundResponse();
    }

    // Save honeypot event and evaluate alert rules
    private void recordHoneypotEvent(
            HttpServletRequest request,
            String eventType,
            String severity) {

        String clientIp = getClientIp(request);

        MonitorEvent event = new MonitorEvent();

        event.setTimestamp(OffsetDateTime.now());
        event.setEventCategory("HONEYPOT");
        event.setEventType(eventType);
        event.setSource("HONEYPOT_ENDPOINT");
        event.setSourceIp(clientIp);
        event.setSeverity(severity);
        event.setCollectionStatus("collected");
        event.setCollector("SPRING_BOOT_HONEYPOT");

        String detailsJson =
                "{"
                + "\"method\":\"" + escapeJson(request.getMethod()) + "\","
                + "\"path\":\"" + escapeJson(request.getRequestURI()) + "\","
                + "\"userAgent\":\""
                + escapeJson(request.getHeader("User-Agent")) + "\""
                + "}";

        event.setDetailsJson(detailsJson);

        MonitorEvent savedEvent = eventRepository.save(event);

        logger.info(
                "HONEYPOT EVENT RECORDED | ID={} | TYPE={} | SEVERITY={} | IP={} | PATH={}",
                savedEvent.getId(),
                eventType,
                severity,
                clientIp,
                request.getRequestURI()
        );

        // Automatically evaluate the event and generate an alert
        alertService.evaluateAndCreate(savedEvent);
    }

    // Normalize local IPv6 address to IPv4 loopback
    private String getClientIp(HttpServletRequest request) {

        String ip = request.getRemoteAddr();

        if (ip == null || ip.isBlank()) {
            return "UNKNOWN";
        }

        if ("::1".equals(ip)
                || "0:0:0:0:0:0:0:1".equalsIgnoreCase(ip)) {
            return "127.0.0.1";
        }

        if ("0:0:0:0:0:0:0:0".equalsIgnoreCase(ip)) {
            return "0.0.0.0";
        }

        return ip;
    }

    // Escape special characters for valid JSON
    private String escapeJson(String value) {

        if (value == null) {
            return "";
        }

        return value
                .replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
                .replace("\r", "\\r")
                .replace("\t", "\\t");
    }

    // Return a decoy 404 response
    private ResponseEntity<Map<String, String>> notFoundResponse() {

        Map<String, String> response = new LinkedHashMap<>();
        response.put("message", "Resource not found");

        return ResponseEntity.status(404).body(response);
    }
}
