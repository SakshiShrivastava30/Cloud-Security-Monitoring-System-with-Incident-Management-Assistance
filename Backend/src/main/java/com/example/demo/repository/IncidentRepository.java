package com.example.demo.repository;

import com.example.demo.entity.Incident;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface IncidentRepository extends JpaRepository<Incident, Long> {

    Page<Incident> findByStatusOrderByCreatedAtDesc(
            String status, Pageable pageable);

    Page<Incident> findAllByOrderByCreatedAtDesc(Pageable pageable);

    List<Incident> findByAssignedToUserId(Long userId);

    List<Incident> findByAssignedTeamId(Long teamId);

    Optional<Incident> findByAlertId(Long alertId);

    boolean existsByAlertId(Long alertId);
}