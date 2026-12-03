
package com.example.demo.repository;

import com.example.demo.entity.Playbook;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface PlaybookRepository extends JpaRepository<Playbook, Long> {

    List<Playbook> findByPriorityIgnoreCaseAndStatusIgnoreCase(
            String priority,
            String status
    );

}
