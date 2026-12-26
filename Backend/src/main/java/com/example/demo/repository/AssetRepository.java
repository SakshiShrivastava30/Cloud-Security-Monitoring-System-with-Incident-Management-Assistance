
package com.example.demo.repository;

import java.util.Optional;

import com.example.demo.entity.Asset;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface AssetRepository extends JpaRepository<Asset, String> {

    // Automatic Asset Discovery: one asset per monitoring agent
    Optional<Asset> findByAgentId(String agentId);

    // A manually added asset with the same hostname and no agent yet
    Optional<Asset> findFirstByAgentIdIsNullAndNameIgnoreCase(String name);

    // Assets that have a monitoring agent (for "Start scan")
    java.util.List<Asset> findByAgentIdIsNotNull();
}

