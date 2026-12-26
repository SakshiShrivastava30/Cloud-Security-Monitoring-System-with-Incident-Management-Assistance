
package com.example.demo.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "assets")
public class Asset {

    @Id
    @Column(length = 50)
    private String id;

    private String name;
    private String type;
    private String provider;
    private String region;
    private String operatingSystem;

    @Column(name = "asset_owner")
    private String owner;

    private String department;
    private String criticality;

    @Column(name = "patch_status")
    private String patchStatus;

    private Integer riskScore;
    private String ipAddress;
    private String environment;
    private Integer vulnerabilities;

    private LocalDateTime lastSeen;
    private LocalDateTime createdAt;

    // ===== Filled by Automatic Asset Discovery (monitoring agent) =====
    @Column(name = "agent_id", length = 100, unique = true)
    private String agentId;

    @Column(length = 20)
    private String discoverySource;

    private String hostname;

    private String osVersion;

    @Column(length = 50)
    private String architecture;

    private String manufacturer;

    private String model;

    @Column(length = 50)
    private String macAddress;

    private String cpuModel;

    private Integer cpuCores;

    private Integer cpuThreads;

    private Double ramTotalGb;

    private Double storageTotalGb;

    private Double storageFreeGb;

    private String loggedInUser;

    @Column(length = 20)
    private String agentVersion;

    private LocalDateTime lastDiscoveredAt;

    @Column(columnDefinition = "TEXT")
    private String vulnerabilityDetails;

    @Column(columnDefinition = "TEXT")
    private String discoveryDetails;

    // Set when someone presses "Start scan"; the agent sees it, sends a fresh
    // report, and the report clears it.
    @com.fasterxml.jackson.annotation.JsonProperty(access = com.fasterxml.jackson.annotation.JsonProperty.Access.READ_ONLY)
    private LocalDateTime scanRequestedAt;


    public Asset() {
    }

    @PrePersist
    public void onCreate() {
        if (createdAt == null) {
            createdAt = LocalDateTime.now();
        }
        if (lastSeen == null) {
            lastSeen = LocalDateTime.now();
        }
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public String getType() { return type; }
    public void setType(String type) { this.type = type; }

    public String getProvider() { return provider; }
    public void setProvider(String provider) { this.provider = provider; }

    public String getRegion() { return region; }
    public void setRegion(String region) { this.region = region; }

    public String getOperatingSystem() { return operatingSystem; }
    public void setOperatingSystem(String operatingSystem) {
        this.operatingSystem = operatingSystem;
    }

    public String getOwner() { return owner; }
    public void setOwner(String owner) { this.owner = owner; }

    public String getDepartment() { return department; }
    public void setDepartment(String department) {
        this.department = department;
    }

    public String getCriticality() { return criticality; }
    public void setCriticality(String criticality) {
        this.criticality = criticality;
    }

    public String getPatchStatus() { return patchStatus; }
    public void setPatchStatus(String patchStatus) {
        this.patchStatus = patchStatus;
    }

    public Integer getRiskScore() { return riskScore; }
    public void setRiskScore(Integer riskScore) {
        this.riskScore = riskScore;
    }

    public String getIpAddress() { return ipAddress; }
    public void setIpAddress(String ipAddress) {
        this.ipAddress = ipAddress;
    }

    public String getEnvironment() { return environment; }
    public void setEnvironment(String environment) {
        this.environment = environment;
    }

    public Integer getVulnerabilities() { return vulnerabilities; }
    public void setVulnerabilities(Integer vulnerabilities) {
        this.vulnerabilities = vulnerabilities;
    }

    public LocalDateTime getLastSeen() { return lastSeen; }
    public void setLastSeen(LocalDateTime lastSeen) {
        this.lastSeen = lastSeen;
    }

    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

    // ===== Asset Discovery getters/setters =====
    public String getAgentId() { return agentId; }
    public void setAgentId(String agentId) { this.agentId = agentId; }

    public String getDiscoverySource() { return discoverySource; }
    public void setDiscoverySource(String discoverySource) { this.discoverySource = discoverySource; }

    public String getHostname() { return hostname; }
    public void setHostname(String hostname) { this.hostname = hostname; }

    public String getOsVersion() { return osVersion; }
    public void setOsVersion(String osVersion) { this.osVersion = osVersion; }

    public String getArchitecture() { return architecture; }
    public void setArchitecture(String architecture) { this.architecture = architecture; }

    public String getManufacturer() { return manufacturer; }
    public void setManufacturer(String manufacturer) { this.manufacturer = manufacturer; }

    public String getModel() { return model; }
    public void setModel(String model) { this.model = model; }

    public String getMacAddress() { return macAddress; }
    public void setMacAddress(String macAddress) { this.macAddress = macAddress; }

    public String getCpuModel() { return cpuModel; }
    public void setCpuModel(String cpuModel) { this.cpuModel = cpuModel; }

    public Integer getCpuCores() { return cpuCores; }
    public void setCpuCores(Integer cpuCores) { this.cpuCores = cpuCores; }

    public Integer getCpuThreads() { return cpuThreads; }
    public void setCpuThreads(Integer cpuThreads) { this.cpuThreads = cpuThreads; }

    public Double getRamTotalGb() { return ramTotalGb; }
    public void setRamTotalGb(Double ramTotalGb) { this.ramTotalGb = ramTotalGb; }

    public Double getStorageTotalGb() { return storageTotalGb; }
    public void setStorageTotalGb(Double storageTotalGb) { this.storageTotalGb = storageTotalGb; }

    public Double getStorageFreeGb() { return storageFreeGb; }
    public void setStorageFreeGb(Double storageFreeGb) { this.storageFreeGb = storageFreeGb; }

    public String getLoggedInUser() { return loggedInUser; }
    public void setLoggedInUser(String loggedInUser) { this.loggedInUser = loggedInUser; }

    public String getAgentVersion() { return agentVersion; }
    public void setAgentVersion(String agentVersion) { this.agentVersion = agentVersion; }

    public LocalDateTime getLastDiscoveredAt() { return lastDiscoveredAt; }
    public void setLastDiscoveredAt(LocalDateTime lastDiscoveredAt) { this.lastDiscoveredAt = lastDiscoveredAt; }

    public String getVulnerabilityDetails() { return vulnerabilityDetails; }
    public void setVulnerabilityDetails(String vulnerabilityDetails) { this.vulnerabilityDetails = vulnerabilityDetails; }

    public String getDiscoveryDetails() { return discoveryDetails; }
    public void setDiscoveryDetails(String discoveryDetails) { this.discoveryDetails = discoveryDetails; }

    public LocalDateTime getScanRequestedAt() { return scanRequestedAt; }
    public void setScanRequestedAt(LocalDateTime scanRequestedAt) { this.scanRequestedAt = scanRequestedAt; }

}
