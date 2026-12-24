package com.example.demo.service;

import java.util.List;
import java.util.Locale;
import java.util.Set;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import com.example.demo.entity.Playbook;
import com.example.demo.entity.PlaybookAction;
import com.example.demo.entity.User;
import com.example.demo.repository.PlaybookActionExecutionRepository;
import com.example.demo.repository.PlaybookActionRepository;
import com.example.demo.repository.PlaybookRepository;
import com.example.demo.repository.UserRepository;

@Service
public class PlaybookActionService {

    /**
     * Step types a playbook can contain.
     *  MANUAL          a checklist step the analyst does by hand; the run records it
     *  NOTIFY_TEAM     sends an in-app notification to all Admins and Analysts
     *  ASSIGN_ANALYST  assigns the linked incident to the analyst (config = email)
     *  SET_STATUS      changes the linked incident's status (config = new status)
     *  ADD_NOTE        adds a note to the linked incident's timeline
     * NOTIFICATION is the old single type; existing steps of that type run as MANUAL.
     */
    public static final String MANUAL = "MANUAL";
    public static final String NOTIFY_TEAM = "NOTIFY_TEAM";
    public static final String ASSIGN_ANALYST = "ASSIGN_ANALYST";
    public static final String SET_STATUS = "SET_STATUS";
    public static final String ADD_NOTE = "ADD_NOTE";
    public static final String LEGACY_NOTIFICATION = "NOTIFICATION";

    public static final Set<String> TYPES =
            Set.of(MANUAL, NOTIFY_TEAM, ASSIGN_ANALYST, SET_STATUS, ADD_NOTE);
    public static final Set<String> STATUSES =
            Set.of("OPEN", "IN_PROGRESS", "RESOLVED", "CLOSED");

    private final PlaybookActionRepository actionRepository;
    private final PlaybookRepository playbookRepository;
    private final PlaybookActionExecutionRepository actionExecutionRepository;
    private final UserRepository userRepository;

    public PlaybookActionService(
            PlaybookActionRepository actionRepository,
            PlaybookRepository playbookRepository,
            PlaybookActionExecutionRepository actionExecutionRepository,
            UserRepository userRepository) {

        this.actionRepository = actionRepository;
        this.playbookRepository = playbookRepository;
        this.actionExecutionRepository = actionExecutionRepository;
        this.userRepository = userRepository;
    }

    public PlaybookAction createAction(Long playbookId, PlaybookAction action) {

        Playbook playbook = playbookRepository.findById(playbookId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Playbook not found"));

        // Validate execution order
        if (action.getExecutionOrder() == null ||
                action.getExecutionOrder() < 1) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Execution order must be at least 1");
        }
        // Check duplicate execution order
        if (actionRepository.existsByPlaybookIdAndExecutionOrder(
                playbookId, action.getExecutionOrder())) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Step " + action.getExecutionOrder()
                            + " already exists in this playbook. Use another order number.");
        }

        String type = normaliseType(action.getActionType());
        action.setActionType(type);
        action.setActionConfig(validateConfig(type, action.getActionConfig()));
        action.setId(null);
        action.setPlaybook(playbook);

        return actionRepository.save(action);
    }

    /** Change a step's type and text (the order stays the same). */
    public PlaybookAction updateAction(Long playbookId, Long actionId, PlaybookAction changes) {
        PlaybookAction action = findInPlaybook(playbookId, actionId);
        String type = normaliseType(changes.getActionType());
        action.setActionType(type);
        action.setActionConfig(validateConfig(type, changes.getActionConfig()));
        return actionRepository.save(action);
    }

    /** Remove a step that has never run (steps with run history are kept for the record). */
    public void deleteAction(Long playbookId, Long actionId) {
        PlaybookAction action = findInPlaybook(playbookId, actionId);
        if (actionExecutionRepository.existsByActionId(action.getId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "This step is part of earlier runs, so it is kept for the record. Edit it instead.");
        }
        actionRepository.delete(action);
    }

    public List<PlaybookAction> getActions(Long playbookId) {
        return actionRepository.findByPlaybookId(playbookId);
    }

    /** The type a step actually runs as (old NOTIFICATION steps are manual steps). */
    public static String effectiveType(String type) {
        String t = type == null ? "" : type.trim().toUpperCase(Locale.ROOT);
        return TYPES.contains(t) ? t : MANUAL;
    }

    private PlaybookAction findInPlaybook(Long playbookId, Long actionId) {
        PlaybookAction action = actionRepository.findById(actionId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Step not found"));
        if (action.getPlaybook() == null || !action.getPlaybook().getId().equals(playbookId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Step not found in this playbook");
        }
        return action;
    }

    private String normaliseType(String type) {
        if (type == null || type.isBlank()) {
            return MANUAL;
        }
        String t = type.trim().toUpperCase(Locale.ROOT);
        if (LEGACY_NOTIFICATION.equals(t)) {
            return MANUAL;
        }
        if (!TYPES.contains(t)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Unknown step type. Use one of: " + String.join(", ", TYPES.stream().sorted().toList()));
        }
        return t;
    }

    private String validateConfig(String type, String config) {
        String value = config == null ? "" : config.trim();
        if (value.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    switch (type) {
                        case ASSIGN_ANALYST -> "Enter the email of the analyst to assign";
                        case SET_STATUS -> "Choose the new incident status";
                        default -> "Step text cannot be empty";
                    });
        }
        if (value.length() > 2000) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Step text cannot exceed 2000 characters");
        }
        if (SET_STATUS.equals(type)) {
            String status = value.toUpperCase(Locale.ROOT).replace(' ', '_');
            if (!STATUSES.contains(status)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Status must be OPEN, IN_PROGRESS, RESOLVED or CLOSED");
            }
            return status;
        }
        if (ASSIGN_ANALYST.equals(type)) {
            User user = userRepository.findByEmail(value.toLowerCase(Locale.ROOT))
                    .or(() -> userRepository.findByEmail(value))
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST,
                            "No user with that email"));
            String role = String.valueOf(user.getRole()).toUpperCase(Locale.ROOT).replace("ROLE_", "");
            if (!role.equals("ANALYST") && !role.equals("ADMIN")) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Only Analysts or Admins can be assigned");
            }
            return user.getEmail();
        }
        return value;
    }
}
