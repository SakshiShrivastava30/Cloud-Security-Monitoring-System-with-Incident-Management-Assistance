package com.example.demo.repository;

import com.example.demo.entity.MonitorEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.Optional;

@Repository
public interface MonitorEventRepository extends JpaRepository<MonitorEvent, Long> {

    Optional<MonitorEvent> findBySourceEventId(Long sourceEventId);

    long countByEventCategoryAndSourceIpAndTimestampAfter(
            String eventCategory,
            String sourceIp,
            OffsetDateTime timestamp
    );

    @Query(value = """
        SELECT (
            COUNT(*) >= 4
            AND MIN(m.event_time) <= :cutoff
        )
        FROM monitor_events m
        WHERE m.event_type = 'process_resource_snapshot'
          AND m.agent_id = :agentId
          AND m.event_time >= :cutoff
          AND m.event_time <= :eventTime
          AND LOWER(COALESCE(CAST(m.details_json AS jsonb)->>'name', ''))
              = LOWER(:processName)
          AND CASE
                WHEN COALESCE(
                    CAST(m.details_json AS jsonb)->>:metricKey, ''
                ) ~ '^-?[0-9]+([.][0-9]+)?$'
                THEN (
                    CAST(m.details_json AS jsonb)->>:metricKey
                )::numeric
                ELSE 0
              END > :threshold
        """, nativeQuery = true)
    boolean hasSustainedHighMetric(
            @Param("agentId") String agentId,
            @Param("processName") String processName,
            @Param("metricKey") String metricKey,
            @Param("threshold") double threshold,
            @Param("cutoff") OffsetDateTime cutoff,
            @Param("eventTime") OffsetDateTime eventTime
    );
}