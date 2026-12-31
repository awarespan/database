package com.sip.backend.service;

import com.sip.backend.entity.Node;
import com.sip.backend.repository.NodeRepository;
import org.junit.jupiter.api.Test;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Optional;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PiAuthenticationServiceTest {
    @Test
    void validatesHashedNewDeviceSecretWithoutPersistingRawSecret() throws Exception {
        NodeRepository nodes = mock(NodeRepository.class);
        String raw = "a".repeat(64);
        Node node = new Node();
        node.id = "node-hash-test";
        node.deviceSecret = null;
        node.deviceSecretHash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(raw.getBytes(StandardCharsets.UTF_8)));
        when(nodes.findById(node.id)).thenReturn(Optional.of(node));
        PiAuthenticationService service = new PiAuthenticationService(nodes, "test-salt");
        assertTrue(service.validateDeviceSecret(node.id, raw));
        assertFalse(service.validateDeviceSecret(node.id, "wrong-secret"));
    }

    @Test
    void continuesToValidateLegacyNodeSecretsUntilReProvisioned() {
        NodeRepository nodes = mock(NodeRepository.class);
        Node node = new Node();
        node.id = "node-legacy-test";
        node.deviceSecret = "legacy-device-secret";
        when(nodes.findById(node.id)).thenReturn(Optional.of(node));
        PiAuthenticationService service = new PiAuthenticationService(nodes, "test-salt");
        assertTrue(service.validateDeviceSecret(node.id, "legacy-device-secret"));
        assertFalse(service.validateDeviceSecret(node.id, "wrong-secret"));
    }
}
