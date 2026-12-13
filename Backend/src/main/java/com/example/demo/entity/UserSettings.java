package com.example.demo.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.OffsetDateTime;

/** Personal preferences of one user (Settings & Configuration page). */
@Entity
@Table(name = "user_settings")
@Getter
@Setter
public class UserSettings {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true)
    private Long userId;

    @Column(nullable = false)
    private boolean notifyAlerts = true;

    @Column(nullable = false)
    private boolean notifyIncidents = true;

    @Column(nullable = false)
    private boolean notifyAssignments = true;

    @Column(nullable = false)
    private boolean notifySystem = true;

    /** Alerts and incidents below this severity do not create a notification. */
    @Column(nullable = false, length = 20)
    private String minSeverity = "HIGH";

    /** Module opened right after sign-in. */
    @Column(nullable = false)
    private String landingModule = "Dashboard / Overview";

    private OffsetDateTime updatedAt = OffsetDateTime.now();
}
