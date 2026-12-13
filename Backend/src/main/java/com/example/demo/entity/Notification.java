package com.example.demo.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.OffsetDateTime;

/**
 * One in-app notification for one user. Each user gets their own copy so
 * "read" and "dismissed" are personal.
 */
@Entity
@Table(name = "notifications", indexes = {
        @Index(name = "idx_notifications_user_read", columnList = "userId, readFlag"),
        @Index(name = "idx_notifications_created", columnList = "createdAt")
})
@Getter
@Setter
public class Notification {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long userId;

    /** ALERT, INCIDENT, ASSIGNMENT or SYSTEM */
    @Column(nullable = false, length = 20)
    private String category;

    /** LOW, MEDIUM, HIGH, CRITICAL or INFO */
    @Column(nullable = false, length = 20)
    private String severity;

    @Column(nullable = false)
    private String title;

    @Column(columnDefinition = "TEXT")
    private String message;

    /** Sidebar module to open when the notification is clicked. */
    private String module;

    /** Id of the alert, incident or user the notification is about. */
    private Long referenceId;

    @Column(nullable = false)
    private boolean readFlag = false;

    @Column(nullable = false)
    private OffsetDateTime createdAt = OffsetDateTime.now();
}
