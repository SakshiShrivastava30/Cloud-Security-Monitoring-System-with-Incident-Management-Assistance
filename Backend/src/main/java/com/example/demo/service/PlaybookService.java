
package com.example.demo.service;

import java.util.List;
import java.util.Set;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import com.example.demo.entity.Playbook;
import com.example.demo.repository.PlaybookRepository;
import com.example.demo.repository.PlaybookActionRepository;
import com.example.demo.repository.PlaybookExecutionRepository;

@Service
public class PlaybookService {

	private final PlaybookRepository playbookRepository;
	private final PlaybookActionRepository playbookActionRepository;
	private final PlaybookExecutionRepository playbookExecutionRepository;

    private static final Set<String> VALID_PRIORITIES =
            Set.of("LOW", "MEDIUM", "HIGH", "CRITICAL");

    private static final Set<String> VALID_STATUSES =
            Set.of("DRAFT", "ACTIVE", "INACTIVE");

    public PlaybookService(
            PlaybookRepository playbookRepository,
            PlaybookActionRepository playbookActionRepository,
            PlaybookExecutionRepository playbookExecutionRepository) {

        this.playbookRepository = playbookRepository;
        this.playbookActionRepository = playbookActionRepository;
        this.playbookExecutionRepository = playbookExecutionRepository;
    }

    public Playbook createPlaybook(Playbook playbook) {

        validatePlaybook(playbook);

        if ("ACTIVE".equals(playbook.getStatus())) {
            checkDuplicateActivePriority(
                    playbook.getPriority(), null);
        }

        return playbookRepository.save(playbook);
    }

    public List<Playbook> getAllPlaybooks() {
        return playbookRepository.findAll();
    }

    public Playbook getPlaybookById(Long id) {
        return playbookRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Playbook not found"));
    }

    public Playbook updatePlaybook(Long id, Playbook updatedPlaybook) {

        Playbook existing = getPlaybookById(id);

        validatePlaybook(updatedPlaybook);

        if ("ACTIVE".equals(updatedPlaybook.getStatus())) {
            checkDuplicateActivePriority(
                    updatedPlaybook.getPriority(), id);
        }

        existing.setName(updatedPlaybook.getName().trim());
        existing.setDescription(updatedPlaybook.getDescription());
        existing.setPriority(updatedPlaybook.getPriority().toUpperCase());
        existing.setStatus(updatedPlaybook.getStatus().toUpperCase());

        return playbookRepository.save(existing);
    }

    public void deletePlaybook(Long id) {

        Playbook existing = getPlaybookById(id);

        if (playbookActionRepository.existsByPlaybookId(id)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Cannot delete playbook because it has associated actions");
        }

        if (playbookExecutionRepository.existsByPlaybookId(id)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Cannot delete playbook because it has execution history");
        }

        playbookRepository.delete(existing);
    }
    private void validatePlaybook(Playbook playbook) {

        if (playbook == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Playbook is required");
        }

        if (playbook.getName() == null
                || playbook.getName().isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Playbook name is required");
        }

        if (playbook.getPriority() == null
                || !VALID_PRIORITIES.contains(
                        playbook.getPriority().trim().toUpperCase())) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Invalid priority");
        }

        if (playbook.getStatus() == null
                || !VALID_STATUSES.contains(
                        playbook.getStatus().trim().toUpperCase())) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Invalid playbook status");
        }

        playbook.setName(playbook.getName().trim());
        playbook.setPriority(playbook.getPriority().trim().toUpperCase());
        playbook.setStatus(playbook.getStatus().trim().toUpperCase());
    }

    private void checkDuplicateActivePriority(
            String priority, Long excludeId) {

        List<Playbook> matches =
                playbookRepository.findByPriorityIgnoreCaseAndStatusIgnoreCase(
                        priority, "ACTIVE");

        boolean duplicate = matches.stream()
                .anyMatch(playbook ->
                        !playbook.getId().equals(excludeId));

        if (duplicate) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "An active playbook already exists for this priority");
        }
    }
}
