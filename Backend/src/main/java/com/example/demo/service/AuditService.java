package com.example.demo.service;

import com.example.demo.entity.AuditLog;
import com.example.demo.repository.AuditLogRepository;
import com.example.demo.repository.UserRepository;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Writes audit records. Never throws: a logging problem must not break the
 * action being audited. Runs in its own transaction.
 */
@Service
public class AuditService {

    private static final Logger log = LoggerFactory.getLogger(AuditService.class);

    private final AuditLogRepository auditLogRepository;
    private final UserRepository userRepository;

    public AuditService(AuditLogRepository auditLogRepository, UserRepository userRepository) {
        this.auditLogRepository = auditLogRepository;
        this.userRepository = userRepository;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(AuditLog entry) {
        try {
            if (entry.getUserEmail() != null && !entry.getUserEmail().isBlank()) {
                userRepository.findByEmail(entry.getUserEmail()).ifPresent(u -> {
                    entry.setUserName(u.getName());
                    if (entry.getUserRole() == null) {
                        entry.setUserRole(u.getRole());
                    }
                });
            }
            auditLogRepository.save(entry);
        } catch (RuntimeException e) {
            log.warn("Could not write audit log entry {} {}: {}",
                    entry.getAction(), entry.getPath(), e.getMessage());
        }
    }
}
