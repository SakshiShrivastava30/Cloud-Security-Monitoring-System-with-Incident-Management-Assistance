package com.example.demo.controller;

import com.example.demo.entity.Notification;
import com.example.demo.entity.User;
import com.example.demo.repository.NotificationRepository;
import com.example.demo.repository.UserRepository;
import com.example.demo.service.NotificationService;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Notification Service API. Every call works on the signed-in user's own
 * notifications only.
 */
@RestController
@RequestMapping("/api/notifications")
public class NotificationController {

    private static final Set<String> CATEGORIES = Set.of(
            NotificationService.ALERT, NotificationService.INCIDENT,
            NotificationService.ASSIGNMENT, NotificationService.SYSTEM);

    private final NotificationRepository repository;
    private final UserRepository userRepository;
    private final NotificationService notificationService;

    public NotificationController(NotificationRepository repository,
                                  UserRepository userRepository,
                                  NotificationService notificationService) {
        this.repository = repository;
        this.userRepository = userRepository;
        this.notificationService = notificationService;
    }

    @GetMapping
    public ResponseEntity<?> list(@RequestParam(defaultValue = "0") int page,
                                  @RequestParam(defaultValue = "20") int size,
                                  @RequestParam(defaultValue = "false") boolean unreadOnly,
                                  @RequestParam(required = false) String category) {
        User me = currentUser();
        if (me == null) return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        if (page < 0 || size < 1 || size > 100) {
            return ResponseEntity.badRequest().body(Map.of("error", "Invalid page or size"));
        }
        Pageable p = PageRequest.of(page, size);
        String cat = category == null || category.isBlank() ? null : category.trim().toUpperCase(Locale.ROOT);
        if (cat != null && !CATEGORIES.contains(cat)) {
            return ResponseEntity.badRequest().body(Map.of("error", "Unknown category"));
        }

        Page<Notification> result;
        if (cat == null) {
            result = unreadOnly
                    ? repository.findByUserIdAndReadFlagFalseOrderByCreatedAtDescIdDesc(me.getId(), p)
                    : repository.findByUserIdOrderByCreatedAtDescIdDesc(me.getId(), p);
        } else {
            result = unreadOnly
                    ? repository.findByUserIdAndCategoryAndReadFlagFalseOrderByCreatedAtDescIdDesc(me.getId(), cat, p)
                    : repository.findByUserIdAndCategoryOrderByCreatedAtDescIdDesc(me.getId(), cat, p);
        }

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("content", result.getContent());
        body.put("page", result.getNumber());
        body.put("totalPages", result.getTotalPages());
        body.put("totalElements", result.getTotalElements());
        return ResponseEntity.ok(body);
    }

    @GetMapping("/unread-count")
    public ResponseEntity<?> unreadCount() {
        User me = currentUser();
        if (me == null) return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("total", repository.countByUserIdAndReadFlagFalse(me.getId()));
        for (String c : CATEGORIES) {
            body.put(c.toLowerCase(Locale.ROOT), repository.countByUserIdAndCategoryAndReadFlagFalse(me.getId(), c));
        }
        return ResponseEntity.ok(body);
    }

    @PostMapping("/{id}/read")
    @Transactional
    public ResponseEntity<?> markRead(@PathVariable Long id) {
        User me = currentUser();
        if (me == null) return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        return repository.findByIdAndUserId(id, me.getId())
                .<ResponseEntity<?>>map(n -> {
                    n.setReadFlag(true);
                    return ResponseEntity.ok(repository.save(n));
                })
                .orElseGet(() -> ResponseEntity.status(HttpStatus.NOT_FOUND)
                        .body(Map.of("error", "Notification not found")));
    }

    @PostMapping("/read-all")
    @Transactional
    public ResponseEntity<?> markAllRead() {
        User me = currentUser();
        if (me == null) return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        return ResponseEntity.ok(Map.of("updated", repository.markAllRead(me.getId())));
    }

    @DeleteMapping("/{id}")
    @Transactional
    public ResponseEntity<?> delete(@PathVariable Long id) {
        User me = currentUser();
        if (me == null) return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        return repository.findByIdAndUserId(id, me.getId())
                .<ResponseEntity<?>>map(n -> {
                    repository.delete(n);
                    return ResponseEntity.noContent().build();
                })
                .orElseGet(() -> ResponseEntity.status(HttpStatus.NOT_FOUND)
                        .body(Map.of("error", "Notification not found")));
    }

    @DeleteMapping("/read")
    @Transactional
    public ResponseEntity<?> clearRead() {
        User me = currentUser();
        if (me == null) return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        return ResponseEntity.ok(Map.of("deleted", repository.deleteRead(me.getId())));
    }

    /** Sends the signed-in user a sample notification, to check the bell works. */
    @PostMapping("/test")
    public ResponseEntity<?> sendTest() {
        User me = currentUser();
        if (me == null) return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        return ResponseEntity.ok(notificationService.createDirect(me.getId(), NotificationService.SYSTEM,
                "INFO", "Test notification",
                "Notifications are working. You will be told here about new alerts, incidents and assignments.",
                "Notification Service"));
    }

    private User currentUser() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || auth.getName() == null) return null;
        return userRepository.findByEmail(auth.getName()).orElse(null);
    }
}
