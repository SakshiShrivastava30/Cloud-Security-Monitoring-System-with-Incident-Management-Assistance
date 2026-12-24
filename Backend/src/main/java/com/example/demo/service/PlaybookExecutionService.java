
package com.example.demo.service;

import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import com.example.demo.entity.Incident;
import com.example.demo.entity.Playbook;
import com.example.demo.entity.PlaybookAction;
import com.example.demo.entity.PlaybookExecution;
import com.example.demo.entity.PlaybookActionExecution;
import com.example.demo.entity.User;
import com.example.demo.repository.UserRepository;

import com.example.demo.repository.IncidentRepository;
import com.example.demo.repository.PlaybookRepository;
import com.example.demo.repository.PlaybookActionRepository;
import com.example.demo.repository.PlaybookExecutionRepository;
import com.example.demo.repository.PlaybookActionExecutionRepository;

@Service
public class PlaybookExecutionService {

    private static final org.slf4j.Logger log =
            org.slf4j.LoggerFactory.getLogger(PlaybookExecutionService.class);

    private final IncidentRepository incidentRepository;
    private final PlaybookRepository playbookRepository;
    private final PlaybookActionRepository actionRepository;
    private final PlaybookExecutionRepository executionRepository;
    private final PlaybookActionExecutionRepository actionExecutionRepository;
    private final IncidentService incidentService;
    private final NotificationService notificationService;
    private final TransactionTemplate stepTransaction;
    private final UserRepository userRepository;

    public PlaybookExecutionService(
            PlaybookRepository playbookRepository,
            PlaybookActionRepository actionRepository,
            PlaybookExecutionRepository executionRepository,
            PlaybookActionExecutionRepository actionExecutionRepository,
            IncidentRepository incidentRepository,
            IncidentService incidentService,
            NotificationService notificationService,
            PlatformTransactionManager transactionManager,
            UserRepository userRepository) {

        this.playbookRepository = playbookRepository;
        this.actionRepository = actionRepository;
        this.executionRepository = executionRepository;
        this.actionExecutionRepository = actionExecutionRepository;
        this.incidentRepository = incidentRepository;
        this.incidentService = incidentService;
        this.userRepository = userRepository;
        this.notificationService = notificationService;
        // Incident changes run in their own small transaction, so one failing
        // step (e.g. "incident already closed") is recorded as FAILED instead
        // of rolling back the whole run.
        this.stepTransaction = new TransactionTemplate(transactionManager);
        this.stepTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    // Execute a playbook. All-or-nothing (idea from Bhuvan's v6): if anything
    // crashes mid-run, no half-saved execution records are left behind.
    @Transactional
    public PlaybookExecution executePlaybook(Long playbookId, Long incidentId) {

        // 1. Find playbook
        Playbook playbook = playbookRepository.findById(playbookId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Playbook not found"));

        // 2. Check whether playbook is ACTIVE
        if (!"ACTIVE".equalsIgnoreCase(playbook.getStatus())) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Playbook is not active");
        }

        // 3. Get actions belonging to the playbook
        List<PlaybookAction> actions =
                actionRepository.findByPlaybookId(playbookId);

        // 4. Check whether actions exist
        if (actions.isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Cannot execute playbook without actions");
        }

        // 5. Sort actions by execution order
        actions.sort(Comparator.comparing(
                PlaybookAction::getExecutionOrder,
                Comparator.nullsLast(Comparator.naturalOrder())
        ));

        // 6. Create execution record
        PlaybookExecution execution = new PlaybookExecution();

        execution.setPlaybook(playbook);

        // 7. Associate incident if incident ID is provided
        if (incidentId != null) {

            Incident incident = incidentRepository.findById(incidentId)
                    .orElseThrow(() -> new ResponseStatusException(
                            HttpStatus.NOT_FOUND,
                            "Incident not found"));

            // Only run a playbook on an incident of the same severity
            // (idea from Bhuvan's v6; incidents without severity use priority)
            String incidentLevel = incident.getSeverity() != null
                    ? incident.getSeverity() : incident.getPriority();
            if (incidentLevel != null && playbook.getSeverity() != null
                    && !playbook.getSeverity().equalsIgnoreCase(incidentLevel)) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "This " + playbook.getSeverity() + " playbook can only run on "
                                + playbook.getSeverity() + " incidents (incident is "
                                + incidentLevel.toUpperCase() + ")");
            }

            execution.setIncident(incident);
        }

        execution.setExecutionStatus("RUNNING");
        execution.setStartedAt(LocalDateTime.now());

        executionRepository.save(execution);

        // 8. Execute actions one by one
        StringBuilder result = new StringBuilder();

        boolean failed = false;

        for (PlaybookAction action : actions) {

            PlaybookActionExecution actionExecution =
                    new PlaybookActionExecution();

            actionExecution.setExecution(execution);
            actionExecution.setAction(action);
            actionExecution.setStartedAt(LocalDateTime.now());
            actionExecution.setExecutionStatus("RUNNING");

            String type = PlaybookActionService.effectiveType(action.getActionType());
            StepResult outcome = runStep(type, action, playbook, execution.getIncident());
            actionExecution.setExecutionStatus(outcome.status());
            actionExecution.setExecutionResult(outcome.message());
            if ("FAILED".equals(outcome.status())) {
                failed = true;
            }

            // 10. Record action completion time
            actionExecution.setCompletedAt(LocalDateTime.now());

            // 11. Save individual action execution
            actionExecutionRepository.save(actionExecution);

            // 12. Add action result to overall execution result
            result.append("Step ")
                    .append(action.getExecutionOrder())
                    .append(" (")
                    .append(PlaybookActionService.effectiveType(action.getActionType()))
                    .append("): ")
                    .append(actionExecution.getExecutionResult())
                    .append("\n");
        }

        // 13. Update overall execution status
        execution.setExecutionStatus(failed ? "FAILED" : "SUCCESS");

        execution.setExecutionResult(result.toString());

        execution.setCompletedAt(LocalDateTime.now());

        // 14. Save and return final execution record
        return executionRepository.save(execution);
    }

    private record StepResult(String status, String message) {
        static StepResult ok(String message) { return new StepResult("SUCCESS", message); }
        static StepResult skipped(String message) { return new StepResult("SKIPPED", message); }
        static StepResult failed(String message) { return new StepResult("FAILED", message); }
    }

    /** Carry out one step. Never throws: problems become a FAILED or SKIPPED step. */
    private StepResult runStep(String type, PlaybookAction action, Playbook playbook, Incident incident) {
        String text = action.getActionConfig() == null ? "" : action.getActionConfig().trim();
        String where = incident != null ? " for " + incCode(incident.getId()) : "";
        try {
            switch (type) {
                case PlaybookActionService.NOTIFY_TEAM -> {
                    String title = "Playbook \"" + playbook.getName() + "\"" + where;
                    String severity = playbook.getSeverity() == null ? "INFO" : playbook.getSeverity();
                    Long ref = incident != null ? incident.getId() : null;
                    String module = incident != null ? "Incident Management" : "Playbook Automation";
                    notificationService.notifyRole("ADMIN", NotificationService.INCIDENT, severity, title, text, module, ref);
                    notificationService.notifyRole("ANALYST", NotificationService.INCIDENT, severity, title, text, module, ref);
                    if (incident != null) {
                        incidentService.recordActivity(incident, "PLAYBOOK_STEP", "Team notified: " + text);
                    }
                    return StepResult.ok("Notification sent to Admins and Analysts: " + text);
                }
                case PlaybookActionService.ASSIGN_ANALYST, PlaybookActionService.SET_STATUS,
                     PlaybookActionService.ADD_NOTE -> {
                    if (incident == null) {
                        return StepResult.skipped("Skipped: this step changes an incident. Run the playbook on an incident to use it.");
                    }
                    String message = stepTransaction.execute(status -> incidentStep(type, text, playbook, incident.getId()));
                    return StepResult.ok(message);
                }
                default -> {
                    if (incident != null) {
                        incidentService.recordActivity(incident, "PLAYBOOK_STEP",
                                "Checklist step " + action.getExecutionOrder() + ": " + text);
                    }
                    return StepResult.ok("Checklist step for the analyst: " + text);
                }
            }
        } catch (RuntimeException e) {
            String reason = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            log.info("Playbook step {} failed: {}", action.getId(), reason);
            return StepResult.failed(reason);
        }
    }

    private static String incCode(Long id) {
        return "INC-" + String.format("%03d", id);
    }

    private String incidentStep(String type, String text, Playbook playbook, Long incidentId) {
        switch (type) {
            case PlaybookActionService.ASSIGN_ANALYST -> {
                User analyst = userRepository.findByEmail(text)
                        .orElseThrow(() -> new IllegalArgumentException("No user with email " + text));
                incidentService.assignIncident(incidentId, analyst.getId());
                return "Incident " + incCode(incidentId) + " assigned to " + analyst.getName();
            }
            case PlaybookActionService.SET_STATUS -> {
                if ("RESOLVED".equals(text)) {
                    incidentService.resolveIncident(incidentId, "Resolved by playbook \"" + playbook.getName() + "\"");
                } else {
                    incidentService.updateStatus(incidentId, text);
                }
                return "Incident " + incCode(incidentId) + " status set to " + text.replace('_', ' ');
            }
            default -> {
                Incident fresh = incidentService.getIncident(incidentId);
                incidentService.recordActivity(fresh, "NOTE_ADDED",
                        "Playbook \"" + playbook.getName() + "\": " + text);
                return "Note added to incident " + incCode(incidentId);
            }
        }
    }

    // Get execution history for a playbook
    public List<PlaybookExecution> getExecutionHistory(Long playbookId) {

        if (!playbookRepository.existsById(playbookId)) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Playbook not found");
        }

        return executionRepository.findByPlaybookId(playbookId);
    }

    // Get execution history for an incident
    public List<PlaybookExecution> getExecutionsByIncident(Long incidentId) {

        if (!incidentRepository.existsById(incidentId)) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Incident not found");
        }

        return executionRepository.findByIncident_Id(incidentId);
    }

    // Get individual action execution history
    public List<PlaybookActionExecution> getActionExecutionHistory(
            Long executionId) {

        if (!executionRepository.existsById(executionId)) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Execution record not found");
        }

        return actionExecutionRepository.findByExecutionId(executionId);
    }
}
