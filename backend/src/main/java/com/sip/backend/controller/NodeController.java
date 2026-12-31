package com.sip.backend.controller;

import com.sip.backend.dto.NodeDto;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import com.sip.backend.dto.NodeEnrollmentRequest;
import com.sip.backend.dto.NodeEnrollmentResponse;
import com.sip.backend.dto.NodeHeartbeatPayload;
import com.sip.backend.entity.Node;
import com.sip.backend.entity.NodeHeartbeat;
import com.sip.backend.service.PiNodeService;
import com.sip.backend.repository.NodeRepository;
import com.sip.backend.service.NodeService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@Tag(name = "Nodes")
@RequestMapping("/api/v1/nodes")
public class NodeController {

    private final NodeService nodeService;
    private final NodeRepository nodeRepository;
    private final PiNodeService piNodeService;

    public NodeController(NodeService nodeService, NodeRepository nodeRepository, PiNodeService piNodeService) {
        this.nodeService = nodeService;
        this.nodeRepository = nodeRepository;
        this.piNodeService = piNodeService;
    }

    @GetMapping
    @SecurityRequirement(name = "bearerAuth")
    public ResponseEntity<List<NodeDto>> listNodes() {
        // Never serialize Node entities here: they contain installation IDs and device secrets.
        return ResponseEntity.ok(piNodeService.getAllNodes());
    }

    @GetMapping("/{id}")
    @SecurityRequirement(name = "bearerAuth")
    public ResponseEntity<NodeDto> getNode(@PathVariable String id) {
        return ResponseEntity.ok(piNodeService.getNode(id));
    }

    @PostMapping("/enroll")
    @SecurityRequirement(name = "nodeProvisioningToken")
    public ResponseEntity<NodeEnrollmentResponse> enrollNode(
            @RequestBody NodeEnrollmentRequest request,
            @RequestHeader("X-Node-Provisioning-Token") String provisioningToken) {
        return ResponseEntity.ok(nodeService.enroll(request, provisioningToken));
    }

    @PostMapping("/{id}/heartbeat")
    @SecurityRequirement(name = "nodeToken")
    @PreAuthorize("hasAnyRole('DEVICE', 'NODE')")
    public ResponseEntity<NodeHeartbeat> heartbeat(@PathVariable String id, @RequestBody NodeHeartbeatPayload payload,
                                                     Authentication authentication) {
        if (!id.equals(authentication.getName())) {
            throw new AccessDeniedException("Heartbeat does not belong to the authenticated node");
        }
        try {
            payload.setNodeId(id);
            NodeHeartbeat hb = nodeService.recordHeartbeat(id, payload);
            return ResponseEntity.ok(hb);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.notFound().build();
        }
    }

    @PutMapping("/{id}/status")
    @SecurityRequirement(name = "bearerAuth")
    @PreAuthorize("hasAnyRole('ADMIN', 'OPERATOR')")
    public ResponseEntity<?> updateStatus(@PathVariable String id, @RequestParam String status) {
        return nodeService.findById(id).map(node -> {
            try {
                node.status = Node.NodeStatus.valueOf(status.toUpperCase());
                nodeRepository.save(node);
                return ResponseEntity.ok(piNodeService.toDto(node));
            } catch (IllegalArgumentException e) {
                return ResponseEntity.badRequest().build();
            }
        }).orElse(ResponseEntity.notFound().build());
    }
}