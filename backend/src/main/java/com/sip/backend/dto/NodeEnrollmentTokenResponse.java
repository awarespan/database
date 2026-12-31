package com.sip.backend.dto;

import java.time.OffsetDateTime;

/** The raw provisioning token is returned only once to the authenticated operator. */
public class NodeEnrollmentTokenResponse {
    public final String token;
    public final OffsetDateTime expiresAt;
    public NodeEnrollmentTokenResponse(String token, OffsetDateTime expiresAt) {
        this.token = token;
        this.expiresAt = expiresAt;
    }
}
