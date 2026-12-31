package com.sip.backend.entity;

import jakarta.persistence.*;
import org.springframework.data.domain.Persistable;
import java.time.OffsetDateTime;

@Entity
@Table(name = "node_enrollment_tokens")
public class NodeEnrollmentToken implements Persistable<String> {
    @Id public String id;
    @Column(name = "token_hash", nullable = false, unique = true) public String tokenHash;
    @Column(name = "expires_at", nullable = false) public OffsetDateTime expiresAt;
    @Column(name = "consumed_at") public OffsetDateTime consumedAt;
    @Column(name = "installation_id") public String installationId;
    @Column(name = "created_at", nullable = false, updatable = false) public OffsetDateTime createdAt;
    @Transient private boolean isNew = true;
    @Override public String getId() { return id; }
    @Override public boolean isNew() { return isNew; }
    @PrePersist public void prePersist() { createdAt = OffsetDateTime.now(); }
    @PostPersist @PostLoad void markNotNew() { isNew = false; }
    public NodeEnrollmentToken() {}
}
