
package com.example.demo.repository;

import com.example.demo.entity.Asset;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface AssetRepository extends JpaRepository<Asset, String> {

    @Query(value = """
            SELECT *
            FROM assets
            WHERE LOWER(TRIM(agent_id)) = LOWER(TRIM(:agentId))
            LIMIT 1
            """, nativeQuery = true)
    Optional<Asset> findByAgentId(@Param("agentId") String agentId);

    @Query(value = """
            SELECT EXISTS (
                SELECT 1
                FROM assets
                WHERE LOWER(TRIM(agent_id)) = LOWER(TRIM(:agentId))
            )
            """, nativeQuery = true)
    boolean existsByAgentId(@Param("agentId") String agentId);
}
