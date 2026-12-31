package com.sip.backend.repository;

import com.sip.backend.entity.NodeEnrollmentToken;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.Optional;

public interface NodeEnrollmentTokenRepository extends JpaRepository<NodeEnrollmentToken, String> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT t FROM NodeEnrollmentToken t WHERE t.tokenHash = :tokenHash")
    Optional<NodeEnrollmentToken> findByTokenHashForUpdate(@Param("tokenHash") String tokenHash);
}
