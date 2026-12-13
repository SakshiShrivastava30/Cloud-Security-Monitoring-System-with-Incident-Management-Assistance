package com.example.demo.service;

import com.example.demo.entity.Notification;
import com.example.demo.entity.User;
import com.example.demo.entity.UserSettings;
import com.example.demo.repository.NotificationRepository;
import com.example.demo.repository.UserRepository;
import com.example.demo.repository.UserSettingsRepository;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Creates in-app notifications for alerts, incidents, assignments and system
 * events, filtered by each user's Settings. Notifications are written after
 * the triggering change commits, in their own transaction, so a problem here
 * can never undo an alert or an incident.
 */
@Service
public class NotificationService {

    private static final Logger log = LoggerFactory.getLogger(NotificationService.class);

    public static final String ALERT = "ALERT";
    public static final String INCIDENT = "INCIDENT";
    public static final String ASSIGNMENT = "ASSIGNMENT";
    public static final String SYSTEM = "SYSTEM";

    private final NotificationRepository notificationRepository;
    private final UserRepository userRepository;
    private final UserSettingsRepository userSettingsRepository;
    private final SettingsService settingsService;
    private final TransactionTemplate newTransaction;

    public NotificationService(NotificationRepository notificationRepository,
                               UserRepository userRepository,
                               UserSettingsRepository userSettingsRepository,
                               SettingsService settingsService,
                               PlatformTransactionManager transactionManager) {
        this.notificationRepository = notificationRepository;
        this.userRepository = userRepository;
        this.userSettingsRepository = userSettingsRepository;
        this.settingsService = settingsService;
        this.newTransaction = new TransactionTemplate(transactionManager);
        this.newTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /** Notify every active user whose preferences accept this category and severity. */
    public void notifyAll(String category, String severity, String title, String message,
                          String module, Long referenceId) {
        afterCommit(() -> deliver(userRepository.findByActiveTrue(),
                category, severity, title, message, module, referenceId));
    }

    /** Notify active users with one of the given roles (e.g. ADMIN). */
    public void notifyRole(String role, String category, String severity, String title,
                           String message, String module, Long referenceId) {
        afterCommit(() -> deliver(userRepository.findByActiveTrue().stream()
                        .filter(u -> role.equalsIgnoreCase(clean(u.getRole())))
                        .toList(),
                category, severity, title, message, module, referenceId));
    }

    /** Notify one user (e.g. the analyst an incident was assigned to). */
    public void notifyUser(Long userId, String category, String severity, String title,
                           String message, String module, Long referenceId) {
        if (userId == null) return;
        afterCommit(() -> deliver(userRepository.findById(userId)
                        .filter(u -> Boolean.TRUE.equals(u.getActive()))
                        .map(List::of).orElse(List.of()),
                category, severity, title, message, module, referenceId));
    }

    /** A notification that skips preference filtering: used for "Send test notification". */
    public Notification createDirect(Long userId, String category, String severity,
                                     String title, String message, String module) {
        Notification n = build(userId, category, severity, title, message, module, null);
        return notificationRepository.save(n);
    }

    private void deliver(List<User> users, String category, String severity, String title,
                         String message, String module, Long referenceId) {
        if (users.isEmpty()) return;
        try {
            newTransaction.executeWithoutResult(status -> {
                Map<Long, UserSettings> prefs = userSettingsRepository
                        .findByUserIdIn(users.stream().map(User::getId).toList())
                        .stream()
                        .collect(Collectors.toMap(UserSettings::getUserId, Function.identity()));

                List<Notification> batch = new ArrayList<>();
                for (User u : users) {
                    UserSettings s = prefs.getOrDefault(u.getId(), settingsService.forUser(u.getId()));
                    if (wants(s, category, severity)) {
                        batch.add(build(u.getId(), category, severity, title, message, module, referenceId));
                    }
                }
                notificationRepository.saveAll(batch);
            });
        } catch (RuntimeException e) {
            log.warn("Could not create notifications for '{}': {}", title, e.getMessage());
        }
    }

    static boolean wants(UserSettings s, String category, String severity) {
        boolean categoryOn = switch (category) {
            case ALERT -> s.isNotifyAlerts();
            case INCIDENT -> s.isNotifyIncidents();
            case ASSIGNMENT -> s.isNotifyAssignments();
            default -> s.isNotifySystem();
        };
        if (!categoryOn) return false;
        // Severity filter applies to alerts and incidents only. Assignments and
        // system messages are always relevant to the person who gets them.
        if (!ALERT.equals(category) && !INCIDENT.equals(category)) return true;
        return rank(severity) >= rank(s.getMinSeverity());
    }

    private static int rank(String severity) {
        int i = SettingsService.SEVERITIES.indexOf(clean(severity));
        return i < 0 ? 0 : i;
    }

    private static Notification build(Long userId, String category, String severity, String title,
                                      String message, String module, Long referenceId) {
        Notification n = new Notification();
        n.setUserId(userId);
        n.setCategory(category);
        n.setSeverity(severity == null ? "INFO" : clean(severity));
        n.setTitle(title.length() > 250 ? title.substring(0, 250) : title);
        n.setMessage(message);
        n.setModule(module);
        n.setReferenceId(referenceId);
        n.setCreatedAt(OffsetDateTime.now());
        return n;
    }

    private static void afterCommit(Runnable task) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    task.run();
                }
            });
        } else {
            task.run();
        }
    }

    private static String clean(String s) {
        return s == null ? "" : s.trim().toUpperCase(Locale.ROOT).replace("ROLE_", "");
    }

    /** Hourly: delete read notifications older than the retention set in Settings. */
    @Scheduled(initialDelay = 60_000, fixedDelay = 3_600_000)
    public void purgeOldReadNotifications() {
        int days = settingsService.notificationRetentionDays();
        try {
            Integer removed = newTransaction.execute(status ->
                    notificationRepository.deleteReadOlderThan(OffsetDateTime.now().minusDays(days)));
            if (removed != null && removed > 0) {
                log.info("Removed {} read notifications older than {} days", removed, days);
            }
        } catch (RuntimeException e) {
            log.warn("Notification clean-up failed: {}", e.getMessage());
        }
    }
}
