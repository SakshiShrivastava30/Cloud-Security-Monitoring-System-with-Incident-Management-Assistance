
package com.example.demo.service;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import com.example.demo.entity.Playbook;
import com.example.demo.entity.PlaybookAction;
import com.example.demo.repository.PlaybookActionRepository;
import com.example.demo.repository.PlaybookRepository;

@Service
public class PlaybookActionService {

    private final PlaybookActionRepository actionRepository;
    private final PlaybookRepository playbookRepository;

    public PlaybookActionService(
            PlaybookActionRepository actionRepository,
            PlaybookRepository playbookRepository) {

        this.actionRepository = actionRepository;
        this.playbookRepository = playbookRepository;
    }

    public PlaybookAction createAction(
            Long playbookId,
            PlaybookAction action) {

        Playbook playbook = playbookRepository.findById(playbookId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Playbook not found"));

        if (action == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Action is required");
        }

        if (action.getActionType() == null
                || !"NOTIFICATION".equalsIgnoreCase(
                        action.getActionType().trim())) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Only NOTIFICATION actions are supported");
        }

        if (action.getActionConfig() == null
                || action.getActionConfig().isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Action configuration is required");
        }

        if (action.getActionConfig().length() > 2000) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Action configuration cannot exceed 2000 characters");
        }

        if (action.getExecutionOrder() == null
                || action.getExecutionOrder() < 1) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Execution order must be at least 1");
        }

        boolean duplicateOrder =
                actionRepository.existsByPlaybookIdAndExecutionOrder(
                        playbookId, action.getExecutionOrder());

        if (duplicateOrder) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Execution order already exists for this playbook");
        }

        action.setPlaybook(playbook);
        action.setActionType("NOTIFICATION");
        action.setActionConfig(action.getActionConfig().trim());

        return actionRepository.save(action);
    }

    public List<PlaybookAction> getActions(Long playbookId) {

        if (!playbookRepository.existsById(playbookId)) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND, "Playbook not found");
        }

        return actionRepository.findByPlaybookId(playbookId);
    }
}
