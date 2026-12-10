package com.example.demo.repository;

import com.example.demo.entity.IncidentActivity;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface IncidentActivityRepository
        extends JpaRepository<IncidentActivity, Long> {

    List<IncidentActivity> findByIncidentIdOrderByOccurredAtDesc(Long incidentId);

    void deleteByIncidentId(Long incidentId);
}