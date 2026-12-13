package com.example.demo.repository;

import com.example.demo.entity.Notification;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.OffsetDateTime;
import java.util.Optional;

public interface NotificationRepository extends JpaRepository<Notification, Long> {

    Page<Notification> findByUserIdOrderByCreatedAtDescIdDesc(Long userId, Pageable pageable);

    Page<Notification> findByUserIdAndReadFlagFalseOrderByCreatedAtDescIdDesc(Long userId, Pageable pageable);

    Page<Notification> findByUserIdAndCategoryOrderByCreatedAtDescIdDesc(Long userId, String category, Pageable pageable);

    Page<Notification> findByUserIdAndCategoryAndReadFlagFalseOrderByCreatedAtDescIdDesc(
            Long userId, String category, Pageable pageable);

    long countByUserIdAndReadFlagFalse(Long userId);

    long countByUserIdAndCategoryAndReadFlagFalse(Long userId, String category);

    Optional<Notification> findByIdAndUserId(Long id, Long userId);

    @Modifying
    @Query("update Notification n set n.readFlag = true where n.userId = :userId and n.readFlag = false")
    int markAllRead(@Param("userId") Long userId);

    @Modifying
    @Query("delete from Notification n where n.userId = :userId and n.readFlag = true")
    int deleteRead(@Param("userId") Long userId);

    @Modifying
    @Query("delete from Notification n where n.readFlag = true and n.createdAt < :before")
    int deleteReadOlderThan(@Param("before") OffsetDateTime before);
}
