package com.example.demo.repository;

import java.util.List;
import java.util.Optional;

import com.example.demo.entity.Alert;
import com.example.demo.entity.AlertSeverity;
import com.example.demo.entity.AlertStatus;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface AlertRepository extends JpaRepository<Alert, Long>,
        JpaSpecificationExecutor<Alert> {

    long countByStatus(AlertStatus status);

    long countBySeverity(AlertSeverity severity);

    boolean existsByDeduplicationKey(String deduplicationKey);

    // The newest alert for this rule + subject that is still open (not RESOLVED)
    Optional<Alert> findFirstByRuleCodeAndGroupKeyAndStatusNotOrderByCreatedAtDesc(
            String ruleCode,
            String groupKey,
            AlertStatus status
    );

    Page<Alert> findAllByOrderByCreatedAtDesc(Pageable pageable);

    Page<Alert> findByStatusOrderByCreatedAtDesc(
            AlertStatus status,
            Pageable pageable
    );

    // Risk Scoring Engine: every alert raised on one asset
    List<Alert> findByAssetId(String assetId);

    // Knowledge Base: how many alerts of a rule are still open
    long countByRuleCodeAndStatusNot(String ruleCode, AlertStatus status);
}
