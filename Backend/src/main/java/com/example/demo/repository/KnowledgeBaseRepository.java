package com.example.demo.repository;

import com.example.demo.entity.KnowledgeBaseEntry;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface KnowledgeBaseRepository extends JpaRepository<KnowledgeBaseEntry, Long> {

    Optional<KnowledgeBaseEntry> findByRuleCode(String ruleCode);

    boolean existsByRuleCode(String ruleCode);

    List<KnowledgeBaseEntry> findAllByOrderByRiskWeightDescThreatNameAsc();
}
