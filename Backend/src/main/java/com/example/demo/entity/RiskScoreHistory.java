package com.example.demo.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.OffsetDateTime;

/** One recorded risk score of an asset, for the trend chart. */
@Entity
@Table(name = "risk_score_history", indexes = {
        @Index(name = "idx_risk_history_asset_time", columnList = "assetId, recordedAt")
})
@Getter
@Setter
public class RiskScoreHistory {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String assetId;

    @Column(nullable = false)
    private Integer score;

    @Column(nullable = false)
    private OffsetDateTime recordedAt = OffsetDateTime.now();
}
