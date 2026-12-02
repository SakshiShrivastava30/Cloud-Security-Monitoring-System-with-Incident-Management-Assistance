
package com.example.demo.controller;

import com.example.demo.entity.Team;
import com.example.demo.entity.User;
import com.example.demo.repository.TeamRepository;
import com.example.demo.repository.UserRepository;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Locale;
import java.util.Set;

@RestController
@RequestMapping("/api/management")
@CrossOrigin(origins = "http://localhost:5173")
@Transactional
public class ManagementController {

    private final UserRepository userRepository;
    private final TeamRepository teamRepository;
    private final PasswordEncoder passwordEncoder;

    public ManagementController(
            UserRepository userRepository,
            TeamRepository teamRepository,
            PasswordEncoder passwordEncoder) {

        this.userRepository = userRepository;
        this.teamRepository = teamRepository;
        this.passwordEncoder = passwordEncoder;
    }

    // ================= REQUEST DTOs =================

    public record UserRequest(
            @NotBlank(message = "Name is required")
            @Size(max = 100, message = "Name cannot exceed 100 characters")
            String name,

            @NotBlank(message = "Email is required")
            @Email(message = "Enter a valid email address")
            String email,

            @NotBlank(message = "Password is required")
            @Size(min = 8, message = "Password must contain at least 8 characters")
            String password,

            String role
    ) {}

    public record UserUpdateRequest(
            @NotBlank(message = "Name is required")
            @Size(max = 100)
            String name,

            @NotBlank(message = "Email is required")
            @Email(message = "Enter a valid email address")
            String email,

            String role
    ) {}

    public record StatusRequest(Boolean active) {}

    public record TeamRequest(
            @NotBlank(message = "Team name is required")
            @Size(max = 100)
            String name,

            @Size(max = 500)
            String description,

            @NotBlank(message = "Team specialization is required")
            String specialization
    ) {}

    // ================= RESPONSE DTOs =================

    public record UserResponse(
            Long id,
            String name,
            String email,
            String role,
            Boolean active,
            List<Long> teamIds,
            List<String> teamNames
    ) {}

    public record AnalystResponse(
            Long id,
            String name,
            String email,
            String role
    ) {}

    public record TeamResponse(
            Long id,
            String name,
            String description,
            String specialization,
            int members,
            List<Long> memberIds,
            List<String> memberNames
    ) {}

    public record ManagementStats(
            long totalUsers,
            long activeUsers,
            long inactiveUsers,
            long administrators,
            long analysts,
            long viewers,
            long totalTeams
    ) {}

    // ================= COMMON HELPERS =================

    private User getUser(Long id) {
        return userRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "User not found"));
    }

    private Team getTeam(Long id) {
        return teamRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Team not found"));
    }

    private String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    private String normalizeRole(String role) {
        String normalized = role == null || role.isBlank()
                ? "VIEWER"
                : role.trim().toUpperCase(Locale.ROOT);

        if (!Set.of("ADMIN", "ANALYST", "VIEWER").contains(normalized)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Role must be ADMIN, ANALYST or VIEWER");
        }

        return normalized;
    }

    private String normalizeSpecialization(String specialization) {
        String normalized = specialization.trim()
                .toUpperCase(Locale.ROOT);

        if (!Set.of(
                "HONEYPOT",
                "IDENTITY_ACCESS",
                "NETWORK_SECURITY",
                "ENDPOINT_SECURITY",
                "INFRASTRUCTURE",
                "GENERAL"
        ).contains(normalized)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid team specialization");
        }

        return normalized;
    }

    private UserResponse toUserResponse(User user) {
        return new UserResponse(
                user.getId(),
                user.getName(),
                user.getEmail(),
                user.getRole(),
                user.getActive(),
                user.getTeams().stream()
                        .map(Team::getId)
                        .sorted()
                        .toList(),
                user.getTeams().stream()
                        .map(Team::getName)
                        .sorted()
                        .toList()
        );
    }

    private AnalystResponse toAnalystResponse(User user) {
        return new AnalystResponse(
                user.getId(),
                user.getName(),
                user.getEmail(),
                user.getRole()
        );
    }

    private TeamResponse toTeamResponse(Team team) {
        List<User> members = team.getUsers().stream()
                .sorted((a, b) -> a.getId().compareTo(b.getId()))
                .toList();

        return new TeamResponse(
                team.getId(),
                team.getName(),
                team.getDescription(),
                team.getSpecialization(),
                members.size(),
                members.stream().map(User::getId).toList(),
                members.stream().map(User::getName).toList()
        );
    }

    // ================= DASHBOARD STATS =================

    @GetMapping("/stats")
    public ManagementStats getStats() {
        List<User> users = userRepository.findAll();

        return new ManagementStats(
                users.size(),
                users.stream()
                        .filter(u -> Boolean.TRUE.equals(u.getActive()))
                        .count(),
                users.stream()
                        .filter(u -> !Boolean.TRUE.equals(u.getActive()))
                        .count(),
                users.stream()
                        .filter(u -> "ADMIN".equalsIgnoreCase(u.getRole()))
                        .count(),
                users.stream()
                        .filter(u -> "ANALYST".equalsIgnoreCase(u.getRole()))
                        .count(),
                users.stream()
                        .filter(u -> "VIEWER".equalsIgnoreCase(u.getRole()))
                        .count(),
                teamRepository.count()
        );
    }

    // ================= USER MANAGEMENT =================

    @GetMapping("/users")
    public List<UserResponse> getAllUsers() {
        return userRepository.findAll()
                .stream()
                .map(this::toUserResponse)
                .toList();
    }

    @GetMapping("/users/{id}")
    public UserResponse getUserById(@PathVariable Long id) {
        return toUserResponse(getUser(id));
    }

    // ================= ANALYST LIST =================

    @GetMapping("/analysts")
    public List<AnalystResponse> getActiveAnalysts() {
        return userRepository
                .findByRoleIgnoreCaseAndActiveTrueOrderByNameAsc("ANALYST")
                .stream()
                .map(this::toAnalystResponse)
                .toList();
    }

    @PostMapping("/users")
    public ResponseEntity<UserResponse> createUser(
            @Valid @RequestBody UserRequest request) {

        String email = normalizeEmail(request.email());

        if (userRepository.existsByEmail(email)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "Email already exists");
        }

        User user = new User();
        user.setName(request.name().trim());
        user.setEmail(email);
        user.setPassword(passwordEncoder.encode(request.password()));
        user.setRole(normalizeRole(request.role()));
        user.setActive(true);

        User saved = userRepository.save(user);

        return ResponseEntity.status(HttpStatus.CREATED)
                .body(toUserResponse(saved));
    }

    @PutMapping("/users/{id}")
    public UserResponse updateUser(
            @PathVariable Long id,
            @Valid @RequestBody UserUpdateRequest request) {

        User user = getUser(id);
        String email = normalizeEmail(request.email());

        userRepository.findByEmail(email)
                .filter(existing -> !existing.getId().equals(id))
                .ifPresent(existing -> {
                    throw new ResponseStatusException(
                            HttpStatus.CONFLICT, "Email already exists");
                });

        user.setName(request.name().trim());
        user.setEmail(email);
        user.setRole(normalizeRole(request.role()));

        return toUserResponse(userRepository.save(user));
    }

    @PatchMapping("/users/{id}/status")
    public UserResponse updateUserStatus(
            @PathVariable Long id,
            @RequestBody StatusRequest request) {

        if (request.active() == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Active status is required");
        }

        User user = getUser(id);
        user.setActive(request.active());

        return toUserResponse(userRepository.save(user));
    }

    @DeleteMapping("/users/{id}")
    public ResponseEntity<Void> deleteUser(@PathVariable Long id) {
        User user = getUser(id);

        for (Team team : user.getTeams()) {
            team.getUsers().remove(user);
        }

        user.getTeams().clear();
        userRepository.delete(user);

        return ResponseEntity.noContent().build();
    }

    // ================= TEAM MANAGEMENT =================

    @GetMapping("/teams")
    public List<TeamResponse> getAllTeams() {
        return teamRepository.findAll()
                .stream()
                .map(this::toTeamResponse)
                .toList();
    }

    @GetMapping("/teams/{id}")
    public TeamResponse getTeamById(@PathVariable Long id) {
        return toTeamResponse(getTeam(id));
    }

    @PostMapping("/teams")
    public ResponseEntity<TeamResponse> createTeam(
            @Valid @RequestBody TeamRequest request) {

        String name = request.name().trim();

        if (teamRepository.existsByNameIgnoreCase(name)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "Team name already exists");
        }

        Team team = new Team();
        team.setName(name);
        team.setDescription(request.description());
        team.setSpecialization(
                normalizeSpecialization(request.specialization()));

        Team saved = teamRepository.save(team);

        return ResponseEntity.status(HttpStatus.CREATED)
                .body(toTeamResponse(saved));
    }

    @PutMapping("/teams/{id}")
    public TeamResponse updateTeam(
            @PathVariable Long id,
            @Valid @RequestBody TeamRequest request) {

        Team team = getTeam(id);
        String name = request.name().trim();

        if (!team.getName().equalsIgnoreCase(name)
                && teamRepository.existsByNameIgnoreCase(name)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "Team name already exists");
        }

        team.setName(name);
        team.setDescription(request.description());
        team.setSpecialization(
                normalizeSpecialization(request.specialization()));

        return toTeamResponse(teamRepository.save(team));
    }

    @DeleteMapping("/teams/{id}")
    public ResponseEntity<Void> deleteTeam(@PathVariable Long id) {
        Team team = getTeam(id);

        for (User user : team.getUsers()) {
            user.getTeams().remove(team);
        }

        team.getUsers().clear();
        teamRepository.delete(team);

        return ResponseEntity.noContent().build();
    }

    // ================= TEAM MEMBERS =================

    @GetMapping("/teams/{teamId}/members")
    public List<UserResponse> getTeamMembers(
            @PathVariable Long teamId) {

        Team team = getTeam(teamId);

        return team.getUsers().stream()
                .map(this::toUserResponse)
                .toList();
    }

    @PostMapping("/teams/{teamId}/members/{userId}")
    public TeamResponse addMember(
            @PathVariable Long teamId,
            @PathVariable Long userId) {

        Team team = getTeam(teamId);
        User user = getUser(userId);

        if (!Boolean.TRUE.equals(user.getActive())) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Inactive users cannot be assigned to a team");
        }

        user.getTeams().add(team);
        team.getUsers().add(user);

        userRepository.save(user);

        return toTeamResponse(team);
    }

    @DeleteMapping("/teams/{teamId}/members/{userId}")
    public TeamResponse removeMember(
            @PathVariable Long teamId,
            @PathVariable Long userId) {

        Team team = getTeam(teamId);
        User user = getUser(userId);

        user.getTeams().remove(team);
        team.getUsers().remove(user);

        userRepository.save(user);

        return toTeamResponse(team);
    }
}
