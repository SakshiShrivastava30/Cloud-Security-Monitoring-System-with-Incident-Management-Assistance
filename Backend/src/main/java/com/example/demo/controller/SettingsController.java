package com.example.demo.controller;

import com.example.demo.entity.Team;
import com.example.demo.entity.User;
import com.example.demo.entity.UserSettings;
import com.example.demo.repository.UserRepository;
import com.example.demo.service.AuthService;
import com.example.demo.service.SettingsService;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.Map;

/** Settings & Configuration API. */
@RestController
@RequestMapping("/api/settings")
public class SettingsController {

    private final SettingsService settingsService;
    private final AuthService authService;
    private final UserRepository userRepository;

    public SettingsController(SettingsService settingsService,
                              AuthService authService,
                              UserRepository userRepository) {
        this.settingsService = settingsService;
        this.authService = authService;
        this.userRepository = userRepository;
    }

    /** Profile and personal preferences of the signed-in user. */
    @GetMapping("/me")
    @Transactional(readOnly = true)
    public ResponseEntity<?> me() {
        User me = currentUser();
        if (me == null) return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        return ResponseEntity.ok(view(me, settingsService.forUser(me.getId())));
    }

    @PutMapping("/me/preferences")
    public ResponseEntity<?> updatePreferences(@RequestBody Map<String, Object> body) {
        User me = currentUser();
        if (me == null) return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        try {
            settingsService.updateUserSettings(me.getId(), body);
            return me();
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    /** Change display name. Returns a fresh token so the new name shows at once. */
    @PutMapping("/me/profile")
    @Transactional
    public ResponseEntity<?> updateProfile(@RequestBody Map<String, Object> body) {
        User me = currentUser();
        if (me == null) return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        Object raw = body.get("name");
        String name = raw == null ? "" : String.valueOf(raw).trim();
        if (name.isEmpty() || name.length() > 80) {
            return ResponseEntity.badRequest().body(Map.of("error", "Name must be 1 to 80 characters"));
        }
        me.setName(name);
        userRepository.save(me);
        return ResponseEntity.ok(Map.of("name", name, "token", authService.tokenFor(me)));
    }

    @PostMapping("/me/password")
    public ResponseEntity<?> changePassword(@RequestBody Map<String, String> body) {
        User me = currentUser();
        if (me == null) return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        try {
            authService.changePassword(me.getEmail(), body.get("currentPassword"), body.get("newPassword"));
            return ResponseEntity.ok(Map.of("message", "Password changed"));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    /** Organisation-wide settings: everyone signed in may read them, only Admins change them. */
    @GetMapping("/system")
    public Map<String, Object> system() {
        return settingsService.systemSettings();
    }

    @PutMapping("/system")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<?> updateSystem(@RequestBody Map<String, Object> body) {
        User me = currentUser();
        try {
            return ResponseEntity.ok(settingsService.updateSystemSettings(body, me == null ? null : me.getEmail()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    private Map<String, Object> view(User u, UserSettings s) {
        Map<String, Object> profile = new LinkedHashMap<>();
        profile.put("id", u.getId());
        profile.put("name", u.getName());
        profile.put("email", u.getEmail());
        profile.put("role", u.getRole());
        profile.put("createdAt", u.getCreatedAt());
        profile.put("teams", u.getTeams().stream().map(Team::getName).sorted().toList());

        Map<String, Object> prefs = new LinkedHashMap<>();
        prefs.put("notifyAlerts", s.isNotifyAlerts());
        prefs.put("notifyIncidents", s.isNotifyIncidents());
        prefs.put("notifyAssignments", s.isNotifyAssignments());
        prefs.put("notifySystem", s.isNotifySystem());
        prefs.put("minSeverity", s.getMinSeverity());
        prefs.put("landingModule", s.getLandingModule());

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("profile", profile);
        out.put("preferences", prefs);
        out.put("landingModules", SettingsService.LANDING_MODULES);
        return out;
    }

    private User currentUser() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || auth.getName() == null) return null;
        return userRepository.findByEmail(auth.getName()).orElse(null);
    }
}
