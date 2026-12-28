package com.sip.backend.controller;

import com.sip.backend.dto.*;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import com.sip.backend.entity.Incident;
import com.sip.backend.entity.Incident.IncidentState;
import com.sip.backend.incident.IncidentMapper;
import com.sip.backend.incident.IncidentService;
import org.springframework.security.access.AccessDeniedException;
import com.sip.backend.service.PiIncidentIngestionService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.multipart.MultipartFile;
import java.io.IOException;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController
@Tag(name = "Incidents")
@RequestMapping("/api/v1/incidents")
public class IncidentController {

    private final IncidentService incidentService;
    private final PiIncidentIngestionService ingestionService;
    private final IncidentMapper mapper;

    public IncidentController(IncidentService incidentService,
                              PiIncidentIngestionService ingestionService,
                              IncidentMapper mapper) {
        this.incidentService = incidentService;
        this.ingestionService = ingestionService;
        this.mapper = mapper;
    }

    // ── Pi-facing REST ingestion (when MQTT is unavailable) ──────────────────
    @PostMapping
    @SecurityRequirement(name = "nodeToken")
    @PreAuthorize("hasAnyRole('DEVICE', 'NODE')")
    public ResponseEntity<?> ingestIncident(@RequestBody PiIncidentPayload payload, Authentication auth) {
        if (!auth.getName().equals(payload.getNodeId())) {
            throw new AccessDeniedException("Incident does not belong to the authenticated node");
        }
        try {
            Incident incident = ingestionService.ingestIncident(payload);
            return ResponseEntity.status(201).body(mapper.toDto(incident));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }

    // Atomically persist a Telegram/operator test incident and its annotated image.
    @PostMapping(value = "/with-evidence", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @SecurityRequirement(name = "nodeToken")
    @PreAuthorize("hasAnyRole('DEVICE', 'NODE')")
    public ResponseEntity<?> ingestIncidentWithEvidence(
            @RequestPart("payload") PiIncidentPayload payload,
            @RequestPart("file") MultipartFile file,
            Authentication authentication) throws IOException {
        try {
            Incident incident = ingestionService.ingestIncidentWithEvidence(
                    payload, file.getBytes(), file.getContentType(), authentication.getName());
            return ResponseEntity.status(201).body(mapper.toDto(incident));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }

    // ── Android/operator listing & detail ───────────────────────────────────
    @GetMapping
    @SecurityRequirement(name = "bearerAuth")
    public ResponseEntity<PageDto<IncidentDto>> getIncidents(
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size,
            @RequestParam(required = false) String state,
            @RequestParam(required = false) String threatType,
            @RequestParam(required = false) String nodeId,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to) {
        return ResponseEntity.ok(incidentService.getIncidents(page, size, state, threatType, nodeId, from, to));
    }

    @GetMapping("/sync")
    @SecurityRequirement(name = "bearerAuth")
    public ResponseEntity<IncidentSyncPageDto> syncIncidents(
            @RequestParam(required = false) String cursor,
            @RequestParam(required = false) Integer limit) {
        return ResponseEntity.ok(incidentService.getIncidentSyncPage(cursor, limit));
    }

    @GetMapping("/{id}")
    @SecurityRequirement(name = "bearerAuth")
    public ResponseEntity<IncidentDto> getIncident(@PathVariable String id) {
        return ResponseEntity.ok(incidentService.getIncident(id));
    }

    // ── Human verification ───────────────────────────────────────────────────
    @PostMapping("/{id}/verify")
    @SecurityRequirement(name = "bearerAuth")
    @PreAuthorize("hasAnyRole('ADMIN', 'OPERATOR')")
    public ResponseEntity<IncidentDto> verify(
            @PathVariable String id,
            @Valid @RequestBody VerificationRequest request,
            Authentication auth) {
        return ResponseEntity.ok(incidentService.verify(id, request, auth.getName()));
    }

    @GetMapping("/{id}/events")
    @SecurityRequirement(name = "bearerAuth")
    public ResponseEntity<List<AuditEventDto>> getIncidentEvents(@PathVariable String id) {
        return ResponseEntity.ok(incidentService.getIncidentEvents(id));
    }

    @PutMapping("/{id}/reject")
    @SecurityRequirement(name = "bearerAuth")
    @PreAuthorize("hasAnyRole('ADMIN', 'OPERATOR')")
    public ResponseEntity<IncidentDto> reject(@PathVariable String id, Authentication auth) {
        var request = new VerificationRequest();
        request.label = "FALSE_POSITIVE";
        return ResponseEntity.ok(incidentService.verify(id, request, auth.getName()));
    }

    @PutMapping("/{id}/escalate")
    @SecurityRequirement(name = "bearerAuth")
    @PreAuthorize("hasAnyRole('ADMIN', 'OPERATOR')")
    public ResponseEntity<IncidentDto> escalate(@PathVariable String id, Authentication auth) {
        return ResponseEntity.ok(incidentService.transition(id, IncidentState.ESCALATED, auth.getName()));
    }

    @PutMapping("/{id}/resolve")
    @SecurityRequirement(name = "bearerAuth")
    @PreAuthorize("hasAnyRole('ADMIN', 'OPERATOR')")
    public ResponseEntity<IncidentDto> resolve(@PathVariable String id, Authentication auth) {
        return ResponseEntity.ok(incidentService.transition(id, IncidentState.RESOLVED, auth.getName()));
    }
}
