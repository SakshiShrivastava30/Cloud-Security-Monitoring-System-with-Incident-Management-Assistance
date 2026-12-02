
package com.example.demo.service;

import com.example.demo.entity.Alert;
import com.example.demo.entity.Incident;
import com.example.demo.entity.IncidentActivity;
import com.example.demo.entity.Team;
import com.example.demo.entity.User;

import com.example.demo.repository.AlertRepository;
import com.example.demo.repository.IncidentRepository;
import com.example.demo.repository.TeamRepository;
import com.example.demo.repository.IncidentActivityRepository;
import com.example.demo.repository.UserRepository;

import org.springframework.data.domain.*;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

@Service
@Transactional
public class IncidentService {

    private final IncidentRepository incidentRepository;
    private final AlertRepository alertRepository;
    private final TeamRepository teamRepository;
    private final IncidentActivityRepository activityRepository;
    private final UserRepository userRepository;

    public IncidentService(
            IncidentRepository incidentRepository,
            AlertRepository alertRepository,
            TeamRepository teamRepository,
            IncidentActivityRepository activityRepository,
            UserRepository userRepository) {

        this.incidentRepository = incidentRepository;
        this.alertRepository = alertRepository;
        this.teamRepository = teamRepository;
        this.activityRepository = activityRepository;
        this.userRepository = userRepository;
    }

    // ==================================================
    // AUTOMATIC INCIDENT CREATION FROM ALERT
    // ==================================================

    public Incident createFromAlert(Long alertId, Long createdByUserId) {

        Alert alert = alertRepository.findById(alertId)
                .orElseThrow(() ->
                        new IllegalArgumentException(
                                "Alert not found: " + alertId));

        Optional<Incident> existing =
                incidentRepository.findByAlertId(alertId);

        // Existing incident: preserve current assignments.
        // Generate recommendation only if it is missing.
        if (existing.isPresent()) {

            Incident incident = existing.get();

            if (incident.getAssignedTeamId() == null
                    && (incident.getTeamRecommendationReason() == null
                    || incident.getTeamRecommendationReason().isBlank())) {

                recommendTeam(incident, alert);

                return incidentRepository.save(incident);
            }

            return incident;
        }

        // Create new incident
        Incident incident = new Incident();

        incident.setAlertId(alert.getId());
        incident.setTitle(alert.getTitle());
        incident.setDescription(alert.getDescription());

        String severity = alert.getSeverity() == null
                ? "MEDIUM"
                : alert.getSeverity().name();

        incident.setSeverity(severity);
        incident.setPriority(mapPriority(severity));
        incident.setStatus("OPEN");
        incident.setCreatedByUserId(createdByUserId);

        // Automatic team recommendation
        recommendTeam(incident, alert);

        Incident saved = incidentRepository.save(incident);

        recordActivity(
                saved,
                "CREATED",
                "Incident automatically created from alert #" + alertId
        );

        return saved;
    }

    // ==================================================
    // INTELLIGENT TEAM RECOMMENDATION
    // ==================================================

    private void recommendTeam(Incident incident, Alert alert) {

        String alertText = (
                safe(alert.getCategory()) + " " +
                safe(alert.getEventType()) + " " +
                safe(alert.getRuleCode()) + " " +
                safe(alert.getTitle()) + " " +
                safe(alert.getDescription())
        ).toUpperCase(Locale.ROOT);

        List<Team> teams = teamRepository.findAll();

        if (teams.isEmpty()) {

            incident.setTeamRecommendationReason(
                    "No security team is currently registered."
            );

            return;
        }

        Team recommendedTeam = teams.stream()
                .map(team -> new TeamScore(
                        team,
                        calculateTeamScore(team, alertText)
                ))
                .filter(result -> result.score() > 0)
                .max(Comparator.comparingInt(TeamScore::score))
                .map(TeamScore::team)
                .orElse(null);

        if (recommendedTeam != null) {

            incident.setAssignedTeamId(recommendedTeam.getId());

            incident.setTeamRecommendationReason(
                    "Recommended based on alert category, event type, " +
                    "team specialization and team name. Matched team: " +
                    recommendedTeam.getName()
            );

        } else {

            Team generalTeam = teams.stream()
                    .filter(team ->
                            containsAny(
                                    safe(team.getSpecialization())
                                            .toUpperCase(Locale.ROOT),
                                    "GENERAL",
                                    "SECURITY OPERATIONS"
                            ))
                    .findFirst()
                    .orElse(null);

            if (generalTeam != null) {

                incident.setAssignedTeamId(generalTeam.getId());

                incident.setTeamRecommendationReason(
                        "General security team recommended because " +
                        "no specialized team matched the alert."
                );

            } else {

                incident.setTeamRecommendationReason(
                        "No matching team found. Please assign an existing team."
                );
            }
        }
    }

    private int calculateTeamScore(Team team, String alertText) {

        String teamName = safe(team.getName())
                .toUpperCase(Locale.ROOT);

        String specialization = safe(team.getSpecialization())
                .toUpperCase(Locale.ROOT);

        String description = safe(team.getDescription())
                .toUpperCase(Locale.ROOT);

        String teamText = teamName + " " +
                specialization + " " + description;

        int score = 0;

        // Honeypot and credential-related alerts
        if (containsAny(
                alertText,
                "HONEYPOT",
                "API_KEY",
                "SECRET",
                "TOKEN",
                "CREDENTIAL")) {

            if (containsAny(
                    teamText,
                    "HONEYPOT",
                    "CREDENTIAL",
                    "THREAT INTELLIGENCE")) {

                score += 10;
            }
        }

        // Authentication-related alerts
        if (containsAny(
                alertText,
                "LOGIN",
                "AUTH",
                "PASSWORD",
                "IDENTITY",
                "BRUTE_FORCE",
                "UNAUTHORIZED_ACCESS")) {

            if (containsAny(
                    teamText,
                    "IDENTITY",
                    "ACCESS",
                    "AUTHENTICATION")) {

                score += 10;
            }
        }

        // Network-related alerts
        if (containsAny(
                alertText,
                "NETWORK",
                "PORT",
                "CONNECTION",
                "SOURCE_IP",
                "DNS",
                "SUSPICIOUS_IP")) {

            if (containsAny(teamText, "NETWORK")) {
                score += 10;
            }
        }

        // Endpoint and file-related alerts
        if (containsAny(
                alertText,
                "PROCESS",
                "FILE",
                "MALWARE",
                "EXECUTION",
                "MIMIKATZ",
                "PSEXEC")) {

            if (containsAny(
                    teamText,
                    "ENDPOINT",
                    "FILE",
                    "MALWARE",
                    "SUSPICIOUS ACTIVITY")) {

                score += 10;
            }
        }

        // Infrastructure-related alerts
        if (containsAny(
                alertText,
                "CPU",
                "MEMORY",
                "RESOURCE",
                "INFRASTRUCTURE")) {

            if (containsAny(
                    teamText,
                    "INFRASTRUCTURE",
                    "SYSTEM",
                    "BACKEND")) {

                score += 10;
            }
        }

        // General security fallback
        if (containsAny(specialization, "GENERAL SECURITY")) {
            score += 2;
        }

        if (containsAny(teamName, "SECURITY OPERATIONS")) {
            score += 1;
        }

        return score;
    }

    private record TeamScore(Team team, int score) {
    }

    // ==================================================
    // MANUAL INCIDENT CREATION
    // ==================================================

    public Incident createIncident(
            String title,
            String description,
            String priority,
            Long createdByUserId) {

        if (title == null || title.isBlank()) {
            throw new IllegalArgumentException(
                    "Incident title is required."
            );
        }

        Incident incident = new Incident();

        incident.setTitle(title.trim());
        incident.setDescription(description);
        incident.setPriority(validatePriority(priority));
        incident.setStatus("OPEN");
        incident.setCreatedByUserId(createdByUserId);

        Incident saved = incidentRepository.save(incident);

        recordActivity(
                saved,
                "CREATED",
                "Incident manually created."
        );

        return saved;
    }

    // ==================================================
    // GET SINGLE INCIDENT
    // ==================================================

    @Transactional(readOnly = true)
    public Incident getIncident(Long id) {

        return incidentRepository.findById(id)
                .orElseThrow(() ->
                        new IllegalArgumentException(
                                "Incident not found: " + id
                        ));
    }

    // ==================================================
    // GET ALL INCIDENTS
    // ==================================================

    @Transactional(readOnly = true)
    public Page<Incident> getAllIncidents(int page, int size) {

        validatePagination(page, size);

        Pageable pageable = PageRequest.of(
                page,
                Math.min(size, 200),
                Sort.by(Sort.Direction.DESC, "createdAt")
        );

        return incidentRepository
                .findAllByOrderByCreatedAtDesc(pageable);
    }

    // ==================================================
    // GET INCIDENTS BY STATUS
    // ==================================================

    @Transactional(readOnly = true)
    public Page<Incident> getIncidentsByStatus(
            String status,
            int page,
            int size) {

        validatePagination(page, size);

        Pageable pageable = PageRequest.of(
                page,
                Math.min(size, 200),
                Sort.by(Sort.Direction.DESC, "createdAt")
        );

        return incidentRepository
                .findByStatusOrderByCreatedAtDesc(
                        validateStatus(status),
                        pageable
                );
    }

    // ==================================================
    // ASSIGN ANALYST
    // ==================================================

    public Incident assignIncident(
            Long incidentId,
            Long analystId) {

        if (analystId == null) {
            throw new IllegalArgumentException(
                    "Analyst ID is required."
            );
        }

        Incident incident = getIncident(incidentId);

        ensureAssignable(incident);

        User analyst = userRepository.findById(analystId)
                .orElseThrow(() ->
                        new IllegalArgumentException(
                                "Analyst not found."
                        ));

        if (!Boolean.TRUE.equals(analyst.getActive())) {
            throw new IllegalStateException(
                    "Inactive users cannot be assigned to incidents."
            );
        }

        String role = safe(analyst.getRole())
                .toUpperCase(Locale.ROOT);

        if (!"ANALYST".equals(role)
                && !"ROLE_ANALYST".equals(role)) {

            throw new IllegalArgumentException(
                    "Selected user is not an Analyst."
            );
        }

        incident.setAssignedToUserId(analyst.getId());

        Incident saved = incidentRepository.save(incident);

        recordActivity(
                saved,
                "ANALYST_ASSIGNED",
                "Incident assigned to analyst: " +
                        analyst.getName() + " (" + analyst.getEmail() + ")"
        );

        return saved;
    }

    // ==================================================
    // ASSIGN TEAM
    // ==================================================

    public Incident assignTeam(
            Long incidentId,
            Long teamId) {

        if (teamId == null) {
            throw new IllegalArgumentException(
                    "Team ID is required."
            );
        }

        Incident incident = getIncident(incidentId);

        ensureAssignable(incident);

        Team team = teamRepository.findById(teamId)
                .orElseThrow(() ->
                        new IllegalArgumentException(
                                "Team not found."
                        ));

        incident.setAssignedTeamId(team.getId());

        incident.setTeamRecommendationReason(
                "Team manually assigned: " + team.getName()
        );

        Incident saved = incidentRepository.save(incident);

        recordActivity(
                saved,
                "TEAM_ASSIGNED",
                "Incident assigned to team: " + team.getName()
        );

        return saved;
    }

    // ==================================================
    // UPDATE INCIDENT STATUS
    // ==================================================

    public Incident updateStatus(
            Long incidentId,
            String status) {

        Incident incident = getIncident(incidentId);

        String newStatus = validateStatus(status);
        String oldStatus = validateStatus(incident.getStatus());

        if (oldStatus.equals(newStatus)) {
            return incident;
        }

        if ("RESOLVED".equals(oldStatus)
                && "CLOSED".equals(newStatus)) {

            incident.setStatus("CLOSED");

            Incident saved = incidentRepository.save(incident);

            recordActivity(
                    saved,
                    "CLOSED",
                    "Resolved incident closed."
            );

            return saved;
        }

        if ("OPEN".equals(oldStatus)
                && "IN_PROGRESS".equals(newStatus)) {

            incident.setStatus(newStatus);

        } else if ("IN_PROGRESS".equals(oldStatus)
                && "OPEN".equals(newStatus)) {

            incident.setStatus(newStatus);

        } else if ("RESOLVED".equals(newStatus)) {

            return resolveIncident(incidentId, null);

        } else {

            throw new IllegalStateException(
                    "Invalid incident status transition: " +
                            oldStatus + " -> " + newStatus
            );
        }

        Incident saved = incidentRepository.save(incident);

        recordActivity(
                saved,
                "STATUS_CHANGED",
                "Incident status changed from " +
                        oldStatus + " to " + newStatus
        );

        return saved;
    }

    // ==================================================
    // RESOLVE INCIDENT
    // ==================================================

    public Incident resolveIncident(
            Long incidentId,
            String resolutionNotes) {

        Incident incident = getIncident(incidentId);

        String currentStatus = validateStatus(incident.getStatus());

        if ("RESOLVED".equals(currentStatus)
                || "CLOSED".equals(currentStatus)) {

            throw new IllegalStateException(
                    "Incident is already resolved or closed."
            );
        }

        User actor = getAuthenticatedUser();

        incident.setStatus("RESOLVED");
        incident.setResolutionNotes(resolutionNotes);
        incident.setResolvedAt(OffsetDateTime.now());

        incident.setResolvedByUserId(
                actor == null ? null : actor.getId()
        );

        Incident saved = incidentRepository.save(incident);

        String resolverName = actor == null
                ? "System"
                : actor.getName();

        recordActivity(
                saved,
                "RESOLVED",
                "Incident resolved by " + resolverName +
                        (
                                resolutionNotes == null ||
                                resolutionNotes.isBlank()
                                        ? ""
                                        : ". Notes: " + resolutionNotes
                        )
        );

        return saved;
    }

    // ==================================================
    // INCIDENT ACTIVITY HISTORY
    // ==================================================

    @Transactional(readOnly = true)
    public List<IncidentActivity> getIncidentActivities(
            Long incidentId) {

        getIncident(incidentId);

        return activityRepository
                .findByIncidentIdOrderByOccurredAtDesc(incidentId);
    }

    // ==================================================
    // RECORD INCIDENT ACTIVITY
    // ==================================================

    private void recordActivity(
            Incident incident,
            String action,
            String details) {

        IncidentActivity activity = new IncidentActivity();

        activity.setIncidentId(incident.getId());
        activity.setAction(action);
        activity.setDetails(details);

        User actor = getAuthenticatedUser();

        if (actor != null) {

            activity.setActorUserId(actor.getId());
            activity.setActorName(actor.getName());
            activity.setActorEmail(actor.getEmail());
            activity.setActorRole(actor.getRole());

        } else {

            activity.setActorName("System");
            activity.setActorRole("SYSTEM");
        }

        activity.setOccurredAt(OffsetDateTime.now());

        activityRepository.save(activity);
    }

    // ==================================================
    // AUTHENTICATED USER
    // ==================================================

    private User getAuthenticatedUser() {

        Authentication authentication =
                SecurityContextHolder.getContext().getAuthentication();

        if (authentication == null
                || !authentication.isAuthenticated()
                || authentication.getName() == null
                || "anonymousUser".equals(authentication.getName())) {

            return null;
        }

        String email = authentication.getName();

        return userRepository.findByEmail(email).orElse(null);
    }

    // ==================================================
    // DELETE INCIDENT
    // ==================================================

    public void deleteIncident(Long incidentId) {

        Incident incident = getIncident(incidentId);

        if ("RESOLVED".equals(incident.getStatus())
                || "CLOSED".equals(incident.getStatus())) {

            throw new IllegalStateException(
                    "Resolved or closed incidents cannot be deleted."
            );
        }

        activityRepository.deleteByIncidentId(incidentId);

        incidentRepository.delete(incident);
    }

    // ==================================================
    // VALIDATION HELPERS
    // ==================================================

    private void ensureAssignable(Incident incident) {

        String status = validateStatus(incident.getStatus());

        if ("RESOLVED".equals(status)
                || "CLOSED".equals(status)) {

            throw new IllegalStateException(
                    "Cannot assign a resolved or closed incident."
            );
        }
    }

    private String mapPriority(String severity) {

        return switch (severity.toUpperCase(Locale.ROOT)) {
            case "CRITICAL" -> "CRITICAL";
            case "HIGH" -> "HIGH";
            case "MEDIUM" -> "MEDIUM";
            default -> "LOW";
        };
    }

    private String validatePriority(String priority) {

        if (priority == null || priority.isBlank()) {
            return "MEDIUM";
        }

        String value = priority.toUpperCase(Locale.ROOT);

        if (!value.matches("LOW|MEDIUM|HIGH|CRITICAL")) {
            throw new IllegalArgumentException(
                    "Invalid incident priority."
            );
        }

        return value;
    }

    private String validateStatus(String status) {

        if (status == null || status.isBlank()) {
            throw new IllegalArgumentException(
                    "Incident status is required."
            );
        }

        String value = status.toUpperCase(Locale.ROOT);

        if (!value.matches("OPEN|IN_PROGRESS|RESOLVED|CLOSED")) {
            throw new IllegalArgumentException(
                    "Invalid incident status."
            );
        }

        return value;
    }

    private void validatePagination(int page, int size) {

        if (page < 0 || size < 1) {
            throw new IllegalArgumentException(
                    "Invalid page or size."
            );
        }
    }

    private String safe(String value) {
        return value == null ? "" : value;
    }

    private boolean containsAny(String text, String... words) {

        for (String word : words) {

            if (text.contains(word)) {
                return true;
            }
        }

        return false;
    }
}
