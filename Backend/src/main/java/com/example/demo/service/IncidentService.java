
package com.example.demo.service;

import com.example.demo.entity.Alert;
import com.example.demo.entity.Incident;
import com.example.demo.entity.IncidentActivity;
import com.example.demo.entity.Team;
import com.example.demo.entity.User;
import com.example.demo.repository.AlertRepository;
import com.example.demo.repository.IncidentActivityRepository;
import com.example.demo.repository.IncidentRepository;
import com.example.demo.repository.TeamRepository;
import com.example.demo.repository.UserRepository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

@Service
@Transactional
public class IncidentService {

    private final IncidentRepository incidentRepository;
    private final AlertRepository alertRepository;
    private final TeamRepository teamRepository;
    private final IncidentActivityRepository activityRepository;
    private final UserRepository userRepository;
    private final NotificationService notificationService;

    public IncidentService(
            IncidentRepository incidentRepository,
            AlertRepository alertRepository,
            TeamRepository teamRepository,
            IncidentActivityRepository activityRepository,
            UserRepository userRepository,
            NotificationService notificationService) {

        this.notificationService = notificationService;

        this.incidentRepository = incidentRepository;
        this.alertRepository = alertRepository;
        this.teamRepository = teamRepository;
        this.activityRepository = activityRepository;
        this.userRepository = userRepository;
    }

    // ==========================================
    // CREATE INCIDENT FROM EXISTING ALERT
    // ==========================================

    public Incident createFromAlert(Long alertId, Long createdByUserId) {

        Alert alert = alertRepository.findById(alertId)
                .orElseThrow(() ->
                        new IllegalArgumentException("Alert not found"));

        if (incidentRepository.existsByAlertId(alertId)) {
            throw new IllegalStateException(
                    "An incident already exists for this alert");
        }

        Incident saved = incidentRepository.save(buildFromAlert(alert, createdByUserId));

        recordActivity(saved, "CREATED", "Incident created from alert #" + alertId
                + teamNote(saved));

        notifyCreated(saved);

        return saved;
    }

    // Called by the alert engine for new HIGH/CRITICAL alerts. Runs in its own
    // transaction so a problem here can never roll back the alert itself.
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Incident createFromAlertAutomatically(Alert alert) {

        if (alert == null || alert.getId() == null
                || incidentRepository.existsByAlertId(alert.getId())) {
            return null;
        }

        Incident saved = incidentRepository.save(buildFromAlert(alert, null));

        recordActivity(saved, "CREATED", "Incident automatically created from "
                + alert.getSeverity() + " alert #" + alert.getId() + teamNote(saved));

        notifyCreated(saved);

        return saved;
    }

    private Incident buildFromAlert(Alert alert, Long createdByUserId) {

        Incident incident = new Incident();

        incident.setAlertId(alert.getId());
        incident.setTitle(alert.getTitle());

        String description = alert.getDescription();
        if (alert.getAssetName() != null) {
            description = (description == null ? "" : description + "\n\n")
                    + "Affected asset: " + alert.getAssetName()
                    + (alert.getAssetIpAddress() != null ? " (" + alert.getAssetIpAddress() + ")" : "");
        }
        incident.setDescription(description);

        String severity = alert.getSeverity() != null
                ? alert.getSeverity().name()
                : "MEDIUM";

        incident.setSeverity(severity);
        incident.setPriority(mapPriority(severity));

        incident.setStatus("OPEN");
        incident.setCreatedByUserId(createdByUserId);

        recommendTeam(incident, alert);

        return incident;
    }

    private String teamNote(Incident incident) {
        if (incident.getAssignedTeamId() == null) {
            return "";
        }
        return teamRepository.findById(incident.getAssignedTeamId())
                .map(t -> ". Recommended team: " + t.getName())
                .orElse("");
    }

    // ==========================================
    // TEAM RECOMMENDATION (keyword match between alert and team)
    // ==========================================

    private void recommendTeam(Incident incident, Alert alert) {

        String alertText = (safe(alert.getCategory()) + " " + safe(alert.getEventType()) + " "
                + safe(alert.getRuleCode()) + " " + safe(alert.getTitle()) + " "
                + safe(alert.getDescription())).toUpperCase(Locale.ROOT);

        List<Team> teams = teamRepository.findAll();

        if (teams.isEmpty()) {
            incident.setTeamRecommendationReason(
                    "No security team is registered yet. Create teams in User Management.");
            return;
        }

        Team best = null;
        int bestScore = 0;
        for (Team team : teams) {
            int score = teamScore(team, alertText);
            if (score > bestScore) {
                best = team;
                bestScore = score;
            }
        }

        if (best != null && bestScore >= 10) {
            incident.setAssignedTeamId(best.getId());
            incident.setTeamRecommendationReason("Matched the alert type to the team's "
                    + "specialization (" + safe(best.getSpecialization()).replace('_', ' ')
                    + "): " + best.getName());
            return;
        }

        Team general = teams.stream()
                .filter(t -> "GENERAL".equalsIgnoreCase(safe(t.getSpecialization()))
                        || safe(t.getName()).toUpperCase(Locale.ROOT).contains("SECURITY OPERATIONS"))
                .min(Comparator.comparing(Team::getId))
                .orElse(null);

        if (general != null) {
            incident.setAssignedTeamId(general.getId());
            incident.setTeamRecommendationReason(
                    "No specialised team matched, so the general security team was recommended: "
                            + general.getName());
        } else {
            incident.setTeamRecommendationReason(
                    "No matching team found. Please assign a team manually.");
        }
    }

    private int teamScore(Team team, String alertText) {

        String teamText = (safe(team.getName()) + " " + safe(team.getSpecialization()).replace('_', ' ')
                + " " + safe(team.getDescription())).toUpperCase(Locale.ROOT);

        int score = 0;

        if (containsAny(alertText, "HONEYPOT", "API_KEY", "SECRET", "TOKEN", "CREDENTIAL")
                && containsAny(teamText, "HONEYPOT", "CREDENTIAL", "THREAT INTELLIGENCE")) {
            score += 10;
        }
        if (containsAny(alertText, "LOGIN", "AUTH", "PASSWORD", "IDENTITY", "BRUTE", "UNAUTHORIZED")
                && containsAny(teamText, "IDENTITY", "ACCESS", "AUTHENTICATION")) {
            score += 10;
        }
        if (containsAny(alertText, "NETWORK", "PORT", "CONNECTION", "DNS", "SUSPICIOUS_IP")
                && containsAny(teamText, "NETWORK")) {
            score += 10;
        }
        if (containsAny(alertText, "PROCESS", "FILE", "MALWARE", "EXECUT", "DISGUISED", "MIMIKATZ", "PSEXEC")
                && containsAny(teamText, "ENDPOINT", "FILE", "MALWARE")) {
            score += 10;
        }
        if (containsAny(alertText, "CPU", "MEMORY", "RESOURCE", "INFRASTRUCTURE", "DISK")
                && containsAny(teamText, "INFRASTRUCTURE", "SYSTEM")) {
            score += 10;
        }
        if ("GENERAL".equalsIgnoreCase(safe(team.getSpecialization()))) {
            score += 2;
        }
        return score;
    }

    // ==========================================
    // CREATE INCIDENT MANUALLY
    // ==========================================

    public Incident createIncident(
            String title,
            String description,
            String priority,
            Long createdByUserId) {

        if (title == null || title.isBlank()) {
            throw new IllegalArgumentException(
                    "Incident title is required");
        }

        Incident incident = new Incident();

        incident.setTitle(title.trim());
        incident.setDescription(description);
        incident.setPriority(validatePriority(priority));
        incident.setStatus("OPEN");
        incident.setCreatedByUserId(createdByUserId);

        Incident saved = incidentRepository.save(incident);

        recordActivity(saved, "CREATED", "Incident created manually.");

        notifyCreated(saved);

        return saved;
    }

    // ==========================================
    // GET INCIDENT BY ID
    // ==========================================

    @Transactional(readOnly = true)
    public Incident getIncident(Long id) {

        return incidentRepository.findById(id)
                .orElseThrow(() ->
                        new IllegalArgumentException("Incident not found"));
    }

    // ==========================================
    // GET ALL INCIDENTS WITH PAGINATION
    // ==========================================

    @Transactional(readOnly = true)
    public Page<Incident> getAllIncidents(int page, int size) {

        validatePagination(page, size);

        Pageable pageable = PageRequest.of(
                page,
                Math.min(size, 200),
                Sort.by(Sort.Direction.DESC, "createdAt")
        );

        return incidentRepository.findAllByOrderByCreatedAtDesc(pageable);
    }

    // ==========================================
    // GET INCIDENTS BY STATUS
    // ==========================================

    @Transactional(readOnly = true)
    public Page<Incident> getIncidentsByStatus(
            String status,
            int page,
            int size) {

        validatePagination(page, size);

        String validStatus = validateStatus(status);

        Pageable pageable = PageRequest.of(
                page,
                Math.min(size, 200)
        );

        return incidentRepository
                .findByStatusOrderByCreatedAtDesc(
                        validStatus,
                        pageable
                );
    }

    // ==========================================
    // ASSIGN INCIDENT TO ANALYST
    // ==========================================

    public Incident assignIncident(Long incidentId, Long analystId) {

        if (analystId == null) {
            throw new IllegalArgumentException(
                    "Analyst ID is required");
        }

        Incident incident = getIncident(incidentId);

        if ("RESOLVED".equals(incident.getStatus())
                || "CLOSED".equals(incident.getStatus())) {

            throw new IllegalStateException(
                    "Cannot assign a closed or resolved incident");
        }

        User analyst = userRepository.findById(analystId)
                .orElseThrow(() -> new IllegalArgumentException("User not found"));

        if (!Boolean.TRUE.equals(analyst.getActive())) {
            throw new IllegalStateException("Inactive users cannot be assigned to incidents");
        }

        String role = safe(analyst.getRole()).toUpperCase(Locale.ROOT).replace("ROLE_", "");
        if (!role.equals("ANALYST") && !role.equals("ADMIN")) {
            throw new IllegalArgumentException("Only Analysts or Admins can be assigned");
        }

        incident.setAssignedToUserId(analyst.getId());

        Incident saved = incidentRepository.save(incident);

        recordActivity(saved, "ANALYST_ASSIGNED", "Assigned to " + analyst.getName());

        if (notificationService != null) {
            notificationService.notifyUser(analyst.getId(), NotificationService.ASSIGNMENT,
                    severityOf(saved), "You were assigned " + code(saved),
                    saved.getTitle(), "Incident Management", saved.getId());
        }

        return saved;
    }

    // ==========================================
    // ASSIGN TEAM
    // ==========================================

    public Incident assignTeam(Long incidentId, Long teamId) {

        if (teamId == null) {
            throw new IllegalArgumentException("Team ID is required");
        }

        Incident incident = getIncident(incidentId);

        if ("RESOLVED".equals(incident.getStatus())
                || "CLOSED".equals(incident.getStatus())) {
            throw new IllegalStateException(
                    "Cannot assign a closed or resolved incident");
        }

        Team team = teamRepository.findById(teamId)
                .orElseThrow(() -> new IllegalArgumentException("Team not found"));

        incident.setAssignedTeamId(team.getId());
        incident.setTeamRecommendationReason("Team assigned manually: " + team.getName());

        Incident saved = incidentRepository.save(incident);

        recordActivity(saved, "TEAM_ASSIGNED", "Team set to " + team.getName());

        if (notificationService != null) {
            for (User member : team.getUsers()) {
                notificationService.notifyUser(member.getId(), NotificationService.ASSIGNMENT,
                        severityOf(saved), "Your team " + team.getName() + " was given " + code(saved),
                        saved.getTitle(), "Incident Management", saved.getId());
            }
        }

        return saved;
    }

    // ==========================================
    // UPDATE INCIDENT STATUS
    // ==========================================

    public Incident updateStatus(Long incidentId, String status) {

        Incident incident = getIncident(incidentId);

        String newStatus = validateStatus(status);
        String oldStatus = validateStatus(incident.getStatus());

        if (oldStatus.equals(newStatus)) {
            return incident;
        }

        if ("RESOLVED".equals(newStatus)) {
            return resolveIncident(incidentId, null);
        }

        boolean allowed = switch (oldStatus) {
            case "OPEN" -> newStatus.equals("IN_PROGRESS");
            case "IN_PROGRESS" -> newStatus.equals("OPEN");
            case "RESOLVED" -> newStatus.equals("CLOSED") || newStatus.equals("OPEN");
            default -> false;   // CLOSED is final
        };

        if (!allowed) {
            throw new IllegalStateException(
                    "Cannot change status from " + oldStatus + " to " + newStatus);
        }

        incident.setStatus(newStatus);

        if ("OPEN".equals(newStatus)) {
            incident.setResolvedAt(null);
            incident.setResolvedByUserId(null);
        }

        Incident saved = incidentRepository.save(incident);

        recordActivity(saved,
                "RESOLVED".equals(oldStatus) && "OPEN".equals(newStatus) ? "REOPENED"
                        : "CLOSED".equals(newStatus) ? "CLOSED" : "STATUS_CHANGED",
                "Status changed from " + oldStatus + " to " + newStatus);

        return saved;
    }

    // ==========================================
    // RESOLVE INCIDENT
    // ==========================================

    public Incident resolveIncident(
            Long incidentId,
            String resolutionNotes) {

        Incident incident = getIncident(incidentId);

        if ("RESOLVED".equals(incident.getStatus())
                || "CLOSED".equals(incident.getStatus())) {
            throw new IllegalStateException(
                    "Incident is already resolved or closed");
        }

        User actor = currentUser();

        incident.setStatus("RESOLVED");
        incident.setResolutionNotes(resolutionNotes);
        incident.setResolvedAt(OffsetDateTime.now());
        incident.setResolvedByUserId(actor == null ? null : actor.getId());

        Incident saved = incidentRepository.save(incident);

        resolveSourceAlert(saved);

        recordActivity(saved, "RESOLVED", "Incident resolved"
                + (resolutionNotes == null || resolutionNotes.isBlank()
                        ? "." : ". Notes: " + resolutionNotes.trim()));

        if (notificationService != null) {
            notificationService.notifyAll(NotificationService.INCIDENT, severityOf(saved),
                    code(saved) + " resolved" + (actor != null ? " by " + actor.getName() : ""),
                    saved.getTitle(), "Incident Management", saved.getId());
        }

        return saved;
    }

    // True when the alert's incident exists and is RESOLVED or CLOSED
    @Transactional(readOnly = true)
    public boolean hasFinishedIncident(Long alertId) {
        return alertId != null && incidentRepository.findByAlertId(alertId)
                .map(i -> "RESOLVED".equals(i.getStatus()) || "CLOSED".equals(i.getStatus()))
                .orElse(false);
    }

    // Resolving an incident also resolves the alert it came from, so a new
    // occurrence of the same threat raises a fresh alert and incident.
    private void resolveSourceAlert(Incident incident) {
        if (incident.getAlertId() == null) {
            return;
        }
        alertRepository.findById(incident.getAlertId()).ifPresent(alert -> {
            if (alert.getStatus() != com.example.demo.entity.AlertStatus.RESOLVED) {
                alert.setStatus(com.example.demo.entity.AlertStatus.RESOLVED);
                alert.setResolvedAt(OffsetDateTime.now());
                alertRepository.save(alert);
            }
        });
    }

    // ==========================================
    // ACTIVITY HISTORY
    // ==========================================

    @Transactional(readOnly = true)
    public List<IncidentActivity> getIncidentActivities(Long incidentId) {
        getIncident(incidentId);
        return activityRepository.findByIncidentIdOrderByOccurredAtDesc(incidentId);
    }

    // Used by other services (e.g. playbook runs) to add to the timeline.
    public void recordActivity(Incident incident, String action, String details) {

        IncidentActivity activity = new IncidentActivity();
        activity.setIncidentId(incident.getId());
        activity.setAction(action);
        activity.setDetails(details);

        User actor = currentUser();
        if (actor != null) {
            activity.setActorUserId(actor.getId());
            activity.setActorName(actor.getName());
            activity.setActorEmail(actor.getEmail());
            activity.setActorRole(actor.getRole());
        } else {
            activity.setActorName("System");
            activity.setActorRole("SYSTEM");
        }

        activityRepository.save(activity);
    }

    private User currentUser() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || auth.getName() == null
                || "anonymousUser".equals(auth.getName())) {
            return null;
        }
        return userRepository.findByEmail(auth.getName()).orElse(null);
    }

    // ==========================================
    // DELETE INCIDENT
    // ==========================================

    public void deleteIncident(Long incidentId) {

        Incident incident = getIncident(incidentId);

        activityRepository.deleteByIncidentId(incidentId);
        incidentRepository.delete(incident);
    }

    // ==========================================
    // HELPER METHODS
    // ==========================================

    private void notifyCreated(Incident incident) {
        if (notificationService == null) return;
        notificationService.notifyAll(NotificationService.INCIDENT, severityOf(incident),
                "New " + severityOf(incident) + " incident " + code(incident),
                incident.getTitle(), "Incident Management", incident.getId());
    }

    private static String severityOf(Incident incident) {
        if (incident.getSeverity() != null && !incident.getSeverity().isBlank()) {
            return incident.getSeverity().toUpperCase(Locale.ROOT);
        }
        return incident.getPriority() == null ? "MEDIUM" : incident.getPriority().toUpperCase(Locale.ROOT);
    }

    private static String code(Incident incident) {
        return "INC-" + String.format("%03d", incident.getId());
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
                    "Invalid priority");
        }

        return value;
    }

    private String validateStatus(String status) {

        if (status == null || status.isBlank()) {
            throw new IllegalArgumentException(
                    "Incident status is required");
        }

        String value = status.toUpperCase(Locale.ROOT);

        if (!value.matches("OPEN|IN_PROGRESS|RESOLVED|CLOSED")) {
            throw new IllegalArgumentException(
                    "Invalid incident status");
        }

        return value;
    }

    private void validatePagination(int page, int size) {

        if (page < 0 || size < 1) {
            throw new IllegalArgumentException(
                    "Invalid page or size");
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
