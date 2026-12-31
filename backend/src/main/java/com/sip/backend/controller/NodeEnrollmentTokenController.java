package com.sip.backend.controller;

import com.sip.backend.dto.NodeEnrollmentTokenResponse;
import com.sip.backend.dto.NodeEnrollmentTokenRequest;
import com.sip.backend.service.NodeEnrollmentTokenService;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@Tag(name = "Nodes")
@RequestMapping("/api/v1/nodes/enrollment-tokens")
public class NodeEnrollmentTokenController {
    private final NodeEnrollmentTokenService service;
    public NodeEnrollmentTokenController(NodeEnrollmentTokenService service) { this.service = service; }
    @PostMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'OPERATOR')")
    @SecurityRequirement(name = "bearerAuth")
    public ResponseEntity<NodeEnrollmentTokenResponse> issue(@RequestBody NodeEnrollmentTokenRequest request) {
        var issued = service.issue(request != null ? request.getInstallationId() : null);
        return ResponseEntity.ok(new NodeEnrollmentTokenResponse(issued.token(), issued.expiresAt()));
    }
}
