package com.sip.backend.entity;

import jakarta.persistence.*;
import java.time.OffsetDateTime;

@Entity
@Table(name = "nodes")
public class Node {
    @Id
    public String id;

    @Column(nullable = false)
    public String name;

    @Column(nullable = false)
    @Enumerated(EnumType.STRING)
    public NodeStatus status = NodeStatus.UNKNOWN;

    public Double latitude;
    public Double longitude;

    @Column(name = "last_heartbeat")
    public OffsetDateTime lastHeartbeat;

    @Column(name = "battery_level")
    public Integer batteryLevel;

    @Column(name = "firmware_version")
    public String firmwareVersion;

    /** Legacy plaintext credential retained only for existing installations until re-provisioned. */
    @Column(name = "device_secret")
    public String deviceSecret;

    /** SHA-256 of backend-issued high-entropy device credentials for newly provisioned nodes. */
    @Column(name = "device_secret_hash")
    public String deviceSecretHash;

    @Column(name = "installation_id", unique = true)
    public String installationId;

    @Column(name = "created_at", nullable = false, updatable = false)
    public OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    public OffsetDateTime updatedAt;

    public enum NodeStatus { ONLINE, DEGRADED, OFFLINE, UNKNOWN }

    @PrePersist
    public void prePersist() {
        createdAt = OffsetDateTime.now();
        updatedAt = OffsetDateTime.now();
    }

    @PreUpdate
    public void preUpdate() {
        updatedAt = OffsetDateTime.now();
    }

    public Node() {}
}