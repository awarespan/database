package com.sip.backend.incident;

import org.junit.jupiter.api.Test;

import java.time.OffsetDateTime;

import static org.junit.jupiter.api.Assertions.*;

class IncidentSyncCursorCodecTest {
    @Test
    void roundTripsTimestampAndIncidentId() {
        OffsetDateTime timestamp = OffsetDateTime.parse("2026-12-28T15:20:30.123456Z");
        String encoded = IncidentSyncCursorCodec.encode(timestamp, "incident-abc");

        IncidentSyncCursorCodec.Cursor decoded = IncidentSyncCursorCodec.decode(encoded);

        assertEquals(timestamp, decoded.updatedAt());
        assertEquals("incident-abc", decoded.id());
    }

    @Test
    void nullCursorRepresentsInitialCatchUp() {
        assertNull(IncidentSyncCursorCodec.decode(null));
        assertNull(IncidentSyncCursorCodec.decode(""));
    }

    @Test
    void supportsEmptyIdBootstrapSentinel() {
        OffsetDateTime timestamp = OffsetDateTime.parse("2026-12-28T15:20:30Z");
        IncidentSyncCursorCodec.Cursor decoded = IncidentSyncCursorCodec.decode(
                IncidentSyncCursorCodec.encode(timestamp, ""));
        assertEquals(timestamp, decoded.updatedAt());
        assertEquals("", decoded.id());
    }

    @Test
    void rejectsMalformedAndOversizedCursors() {
        assertThrows(IllegalArgumentException.class, () -> IncidentSyncCursorCodec.decode("not-base64!"));
        assertThrows(IllegalArgumentException.class, () -> IncidentSyncCursorCodec.decode("x".repeat(2049)));
    }
}
