package com.example.demo.repository;

import java.util.Optional;
import java.util.List;

import com.example.demo.entity.Alert;
import com.example.demo.entity.AlertStatus;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AlertRepository extends JpaRepository<Alert, Long> {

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
    List<Alert> findByAssetId(String assetId);
}