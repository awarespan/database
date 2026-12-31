package com.sip.backend.service;

import com.sip.backend.entity.NodeEnrollmentToken;
import com.sip.backend.repository.NodeEnrollmentTokenRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import java.time.OffsetDateTime;
import java.util.Optional;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class NodeEnrollmentTokenServiceTest {
    @Mock NodeEnrollmentTokenRepository tokens;
    @InjectMocks NodeEnrollmentTokenService service;

    @Test
    void issuesHighEntropyTokenAndPersistsOnlyItsHash() {
        when(tokens.save(any(NodeEnrollmentToken.class))).thenAnswer(call -> call.getArgument(0));
        var issued = service.issue("123e4567-e89b-12d3-a456-426614174000");
        assertEquals(64, issued.token().length());
        assertTrue(issued.expiresAt().isAfter(OffsetDateTime.now()));
        ArgumentCaptor<NodeEnrollmentToken> captor = ArgumentCaptor.forClass(NodeEnrollmentToken.class);
        verify(tokens).save(captor.capture());
        assertNotEquals(issued.token(), captor.getValue().tokenHash);
        assertEquals(64, captor.getValue().tokenHash.length());
        assertNull(captor.getValue().consumedAt);
    }

    @Test
    void tokenCanBeConsumedOnlyOnceAndIsBoundToInstallation() {
        when(tokens.save(any(NodeEnrollmentToken.class))).thenAnswer(call -> call.getArgument(0));
        var issued = service.issue("123e4567-e89b-12d3-a456-426614174000");
        ArgumentCaptor<NodeEnrollmentToken> captor = ArgumentCaptor.forClass(NodeEnrollmentToken.class);
        verify(tokens).save(captor.capture());
        NodeEnrollmentToken entity = captor.getValue();
        when(tokens.findByTokenHashForUpdate(anyString())).thenReturn(Optional.of(entity));
        assertTrue(service.consume(issued.token(), "123e4567-e89b-12d3-a456-426614174000"));
        assertEquals("123e4567-e89b-12d3-a456-426614174000", entity.installationId);
        assertNotNull(entity.consumedAt);
        assertFalse(service.consume(issued.token(), "123e4567-e89b-12d3-a456-426614174001"));
    }

    @Test
    void expiredTokenIsRejected() {
        NodeEnrollmentToken entity = new NodeEnrollmentToken();
        entity.expiresAt = OffsetDateTime.now().minusMinutes(1);
        when(tokens.findByTokenHashForUpdate(anyString())).thenReturn(Optional.of(entity));
        assertFalse(service.consume("expired-token", "installation-uuid"));
        verify(tokens, never()).save(any(NodeEnrollmentToken.class));
    }
    @Test
    void tokenBoundToAnotherInstallationIsRejectedBeforeConsumption() {
        NodeEnrollmentToken entity = new NodeEnrollmentToken();
        entity.installationId = "123e4567-e89b-12d3-a456-426614174000";
        entity.expiresAt = OffsetDateTime.now().plusMinutes(5);
        when(tokens.findByTokenHashForUpdate(anyString())).thenReturn(Optional.of(entity));
        assertFalse(service.consume("wrong-installation-token", "123e4567-e89b-12d3-a456-426614174001"));
        assertNull(entity.consumedAt);
        verify(tokens, never()).save(any(NodeEnrollmentToken.class));
    }

}
