package com.example.demo.repository;

import com.example.demo.entity.RiskScoreHistory;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

public interface RiskScoreHistoryRepository extends JpaRepository<RiskScoreHistory, Long> {

    Optional<RiskScoreHistory> findFirstByAssetIdOrderByRecordedAtDesc(String assetId);

    List<RiskScoreHistory> findByAssetIdAndRecordedAtAfterOrderByRecordedAtAsc(String assetId, OffsetDateTime after);

    /** Latest score recorded at or before a moment (for "change since yesterday"). */
    Optional<RiskScoreHistory> findFirstByAssetIdAndRecordedAtBeforeOrderByRecordedAtDesc(String assetId, OffsetDateTime before);

    @Modifying
    @Query("delete from RiskScoreHistory h where h.recordedAt < :before")
    int deleteOlderThan(@Param("before") OffsetDateTime before);
}
