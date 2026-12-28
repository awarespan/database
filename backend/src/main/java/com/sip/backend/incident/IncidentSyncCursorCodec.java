package com.sip.backend.incident;

import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.Base64;

/** Encodes the (updatedAt, id) keyset position as an opaque URL-safe cursor. */
public final class IncidentSyncCursorCodec {
    private static final int MAX_CURSOR_LENGTH = 2048;

    private IncidentSyncCursorCodec() {}

    public record Cursor(OffsetDateTime updatedAt, String id) {}

    public static String encode(OffsetDateTime updatedAt, String id) {
        if (updatedAt == null || id == null) {
            throw new IllegalArgumentException("A sync cursor requires updatedAt and incident id");
        }
        String raw = updatedAt.toString() + "\n" + id;
        return Base64.getUrlEncoder().withoutPadding()
                .encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }

    public static Cursor decode(String token) {
        if (token == null || token.isBlank()) return null;
        if (token.length() > MAX_CURSOR_LENGTH) {
            throw new IllegalArgumentException("Invalid incident sync cursor");
        }
        try {
            String raw = new String(Base64.getUrlDecoder().decode(token), StandardCharsets.UTF_8);
            int separator = raw.indexOf('\n');
            if (separator <= 0) {
                throw new IllegalArgumentException("Invalid incident sync cursor");
            }
            OffsetDateTime updatedAt = OffsetDateTime.parse(raw.substring(0, separator));
            String id = raw.substring(separator + 1);
            return new Cursor(updatedAt, id);
        } catch (RuntimeException error) {
            throw new IllegalArgumentException("Invalid incident sync cursor", error);
        }
    }
}
