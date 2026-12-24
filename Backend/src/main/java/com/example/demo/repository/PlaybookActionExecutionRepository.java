
package com.example.demo.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.example.demo.entity.PlaybookActionExecution;

public interface PlaybookActionExecutionRepository
        extends JpaRepository<PlaybookActionExecution, Long> {

    List<PlaybookActionExecution> findByExecutionId(Long executionId);

    boolean existsByActionId(Long actionId);
}
