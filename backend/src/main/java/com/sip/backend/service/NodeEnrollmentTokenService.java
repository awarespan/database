package com.sip.backend.service;

import com.sip.backend.entity.NodeEnrollmentToken;
import com.sip.backend.repository.NodeEnrollmentTokenRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;

@Service
public class NodeEnrollmentTokenService {
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int TOKEN_BYTES = 32;
    private static final int EXPIRY_MINUTES = 15;
    private final NodeEnrollmentTokenRepository tokens;
    public NodeEnrollmentTokenService(NodeEnrollmentTokenRepository tokens) { this.tokens = tokens; }

    @Transactional
    public IssuedToken issue(String installationId) {
        final String boundInstallationId;
        try { boundInstallationId = UUID.fromString(installationId == null ? "" : installationId).toString(); }
        catch (IllegalArgumentException invalidUuid) {
            throw new IllegalArgumentException("A valid installationId UUID is required");
        }
        byte[] bytes = new byte[TOKEN_BYTES];
        RANDOM.nextBytes(bytes);
        String raw = HexFormat.of().formatHex(bytes);
        OffsetDateTime expiresAt = OffsetDateTime.now(ZoneOffset.UTC).plusMinutes(EXPIRY_MINUTES);
        NodeEnrollmentToken entity = new NodeEnrollmentToken();
        entity.id = UUID.randomUUID().toString();
        entity.tokenHash = hash(raw);
        entity.installationId = boundInstallationId;
        entity.expiresAt = expiresAt;
        tokens.save(entity);
        return new IssuedToken(raw, expiresAt);
    }

    @Transactional
    public boolean consume(String rawToken, String installationId) {
        if (rawToken == null || rawToken.isBlank() || installationId == null || installationId.isBlank()) return false;
        Optional<NodeEnrollmentToken> found = tokens.findByTokenHashForUpdate(hash(rawToken.trim()));
        if (found.isEmpty()) return false;
        NodeEnrollmentToken token = found.get();
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        if (token.consumedAt != null || token.expiresAt == null || !now.isBefore(token.expiresAt)) return false;
        if (!installationId.equals(token.installationId)) return false;
        token.consumedAt = now;
        tokens.save(token);
        return true;
    }

    private static String hash(String raw) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8))); }
        catch (Exception impossible) { throw new IllegalStateException("SHA-256 is unavailable", impossible); }
    }
    public record IssuedToken(String token, OffsetDateTime expiresAt) {}
}
