package com.sip.backend.service;

import com.sip.backend.dto.NodeEnrollmentRequest;
import com.sip.backend.dto.NodeEnrollmentResponse;
import com.sip.backend.entity.Node;
import com.sip.backend.repository.NodeHeartbeatRepository;
import com.sip.backend.repository.NodeRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import java.util.Optional;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class NodeEnrollmentTest {
    private static final String INSTALLATION = "123e4567-e89b-12d3-a456-426614174000";
    @Mock NodeRepository nodes;
    @Mock NodeHeartbeatRepository heartbeats;
    @Mock NodeEnrollmentTokenService enrollmentTokens;
    @InjectMocks NodeService service;

    @Test
    void backendAssignsIdentityAndReturnsCredentialOnceWhilePersistingOnlyHash() {
        when(enrollmentTokens.consume("one-time-token", INSTALLATION)).thenReturn(true);
        when(nodes.findByInstallationId(INSTALLATION)).thenReturn(Optional.empty());
        when(nodes.save(any(Node.class))).thenAnswer(invocation -> invocation.getArgument(0));
        NodeEnrollmentRequest request = new NodeEnrollmentRequest();
        request.setInstallationId(INSTALLATION);
        NodeEnrollmentResponse response = service.enroll(request, "one-time-token");
        assertTrue(response.nodeId.startsWith("node-"));
        assertTrue(response.name.startsWith("AWARESPAN Edge Node "));
        assertEquals(64, response.deviceSecret.length());
        assertEquals("UNKNOWN", response.status);
        verify(nodes).save(argThat(node -> node.deviceSecret == null && node.deviceSecretHash != null
                && node.deviceSecretHash.length() == 64));
    }

    @Test
    void invalidOrReusedProvisioningTokenCannotEnrollNode() {
        when(enrollmentTokens.consume("bad-token", INSTALLATION)).thenReturn(false);
        NodeEnrollmentRequest request = new NodeEnrollmentRequest();
        request.setInstallationId(INSTALLATION);
        assertThrows(org.springframework.security.authentication.BadCredentialsException.class,
                () -> service.enroll(request, "bad-token"));
        verifyNoInteractions(nodes);
    }

    @Test
    void reEnrollmentWithNewTokenRotatesCredentialForSameInstallation() {
        Node existing = new Node();
        existing.id = "node-server-issued";
        existing.name = "AWARESPAN Edge Node server";
        existing.installationId = INSTALLATION;
        existing.deviceSecret = "legacy-secret";
        existing.status = Node.NodeStatus.ONLINE;
        when(enrollmentTokens.consume("replacement-token", INSTALLATION)).thenReturn(true);
        when(nodes.findByInstallationId(INSTALLATION)).thenReturn(Optional.of(existing));
        when(nodes.save(any(Node.class))).thenAnswer(invocation -> invocation.getArgument(0));
        NodeEnrollmentRequest request = new NodeEnrollmentRequest();
        request.setInstallationId(INSTALLATION);
        NodeEnrollmentResponse response = service.enroll(request, "replacement-token");
        assertEquals(existing.id, response.nodeId);
        assertEquals(existing.name, response.name);
        assertNotEquals("legacy-secret", response.deviceSecret);
        assertNull(existing.deviceSecret);
        assertNotNull(existing.deviceSecretHash);
    }

    @Test
    void heartbeatCannotAutoRegisterAnUnknownNode() {
        when(nodes.findById("invented-by-node")).thenReturn(Optional.empty());
        assertThrows(IllegalArgumentException.class,
                () -> service.recordHeartbeat("invented-by-node", new com.sip.backend.dto.NodeHeartbeatPayload()));
        verify(nodes, never()).save(any(Node.class));
    }
}
