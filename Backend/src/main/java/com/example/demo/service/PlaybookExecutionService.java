
package com.example.demo.service;

import java.time.OffsetDateTime;
import java.util.Comparator;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

import com.example.demo.entity.Incident;
import com.example.demo.entity.Playbook;
import com.example.demo.entity.PlaybookAction;
import com.example.demo.entity.PlaybookExecution;
import com.example.demo.entity.PlaybookActionExecution;

import com.example.demo.repository.IncidentRepository;
import com.example.demo.repository.PlaybookRepository;
import com.example.demo.repository.PlaybookActionRepository;
import com.example.demo.repository.PlaybookExecutionRepository;
import com.example.demo.repository.PlaybookActionExecutionRepository;

@Service
public class PlaybookExecutionService {

    private final PlaybookRepository playbookRepository;
    private final IncidentRepository incidentRepository;
    private final PlaybookActionRepository actionRepository;
    private final PlaybookExecutionRepository executionRepository;
    private final PlaybookActionExecutionRepository actionExecutionRepository;

    public PlaybookExecutionService(
            PlaybookRepository playbookRepository,
            IncidentRepository incidentRepository,
            PlaybookActionRepository actionRepository,
            PlaybookExecutionRepository executionRepository,
            PlaybookActionExecutionRepository actionExecutionRepository) {

        this.playbookRepository = playbookRepository;
        this.incidentRepository = incidentRepository;
        this.actionRepository = actionRepository;
        this.executionRepository = executionRepository;
        this.actionExecutionRepository = actionExecutionRepository;
    }

    @Transactional
    public PlaybookExecution executePlaybook(Long playbookId, Long incidentId) {

        Playbook playbook = playbookRepository.findById(playbookId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Playbook not found"));

        if (!"ACTIVE".equalsIgnoreCase(playbook.getStatus())) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Only active playbooks can be executed");
        }

        Incident incident = null;

        if (incidentId != null) {
            incident = incidentRepository.findById(incidentId)
                    .orElseThrow(() -> new ResponseStatusException(
                            HttpStatus.NOT_FOUND, "Incident not found"));

            if (!playbook.getPriority().equalsIgnoreCase(incident.getPriority())) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Playbook priority does not match incident priority");
            }
        }

        List<PlaybookAction> actions = actionRepository.findByPlaybookId(playbookId);

        if (actions.isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Playbook has no actions to execute");
        }

        actions.sort(Comparator.comparing(PlaybookAction::getExecutionOrder));

        PlaybookExecution execution = new PlaybookExecution();
        execution.setPlaybook(playbook);
        execution.setIncident(incident);
        execution.setExecutionStatus("RUNNING");
        execution.setStartedAt(OffsetDateTime.now());

        execution = executionRepository.save(execution);

        boolean failed = false;

        for (PlaybookAction action : actions) {

            PlaybookActionExecution actionExecution =
                    new PlaybookActionExecution();

            actionExecution.setExecution(execution);
            actionExecution.setAction(action);
            actionExecution.setStartedAt(OffsetDateTime.now());

            try {
                if (!"NOTIFICATION".equalsIgnoreCase(action.getActionType())) {
                    throw new IllegalArgumentException("Unsupported action type");
                }

                actionExecution.setExecutionStatus("SUCCESS");
                actionExecution.setExecutionResult(
                        "Notification simulated successfully: "
                        + action.getActionConfig());

            } catch (Exception exception) {

                failed = true;
                actionExecution.setExecutionStatus("FAILED");
                actionExecution.setExecutionResult(exception.getMessage());
            }

            actionExecution.setCompletedAt(OffsetDateTime.now());
            actionExecutionRepository.save(actionExecution);
        }

        execution.setExecutionStatus(failed ? "FAILED" : "SUCCESS");
        execution.setCompletedAt(OffsetDateTime.now());
        execution.setExecutionResult(
                failed ? "One or more actions failed"
                       : "All actions executed successfully");

        return executionRepository.save(execution);
    }

    public List<PlaybookExecution> getExecutionsByPlaybook(Long playbookId) {

        if (!playbookRepository.existsById(playbookId)) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND, "Playbook not found");
        }

        return executionRepository.findByPlaybookId(playbookId);
    }

    public List<PlaybookExecution> getExecutionsByIncident(Long incidentId) {

        if (!incidentRepository.existsById(incidentId)) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND, "Incident not found");
        }

        return executionRepository.findByIncident_Id(incidentId);
    }

    public List<PlaybookActionExecution> getActionExecutions(Long executionId) {

        if (!executionRepository.existsById(executionId)) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND, "Execution not found");
        }

        return actionExecutionRepository.findByExecutionId(executionId);
    }
}
