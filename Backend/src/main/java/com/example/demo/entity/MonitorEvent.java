
package com.example.demo.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.OffsetDateTime;

@Entity
@Table(
        name = "monitor_events",
        // Speeds up "newest first" lists and dashboard time charts.
        // Created automatically with ddl-auto=update; existing rows are untouched.
        // The second index serves the per-asset USB device history.
        indexes = {
                @Index(name = "idx_monitor_events_event_time", columnList = "event_time"),
                @Index(name = "idx_monitor_events_agent_type", columnList = "agent_id, event_type")
        }
)
@Getter
@Setter
public class MonitorEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "source_event_id", unique = true)
    private Long sourceEventId;

    @Column(name = "event_time", nullable = false)
    private OffsetDateTime timestamp;

    // Permanent Agent ID of the computer that sent the event (links alerts to assets).
    @Column(name = "agent_id")
    private String agentId;

    @Column(name = "event_category", nullable = false)
    private String eventCategory;

    @Column(name = "event_type", nullable = false)
    private String eventType;

    @Column(nullable = false)
    private String source;

    private String username;

    private Integer processId;

    private Integer parentProcessId;

    @Column(columnDefinition = "TEXT")
    private String filePath;

    private String sourceIp;

    private String destinationIp;

    private String domain;

    private String severity;

    @Column(name = "details_json", columnDefinition = "TEXT")
    private String detailsJson;

    private String collectionStatus;

    private String collector;
}
