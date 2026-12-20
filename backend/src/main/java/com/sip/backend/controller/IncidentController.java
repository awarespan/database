package com.sip.backend.controller;

import com.sip.backend.dto.*;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import com.sip.backend.entity.Incident;
import com.sip.backend.entity.Incident.IncidentState;
import com.sip.backend.incident.IncidentMapper;
import com.sip.backend.incident.IncidentService;
import com.sip.backend.repository.IncidentRepository;
import com.sip.backend.service.PiIncidentIngestionService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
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

    private final IncidentRepository incidentRepository;
    private final IncidentService incidentService;
    private final PiIncidentIngestionService ingestionService;
    private final IncidentMapper mapper;

    public IncidentController(IncidentRepository incidentRepository,
                              IncidentService incidentService,
                              PiIncidentIngestionService ingestionService,
                              IncidentMapper mapper) {
        this.incidentRepository = incidentRepository;
        this.incidentService = incidentService;
        this.ingestionService = ingestionService;
        this.mapper = mapper;
    }

    // ── Pi-facing REST ingestion (when MQTT is unavailable) ──────────────────
    @PostMapping
    @SecurityRequirement(name = "nodeToken")
    public ResponseEntity<?> ingestIncident(@RequestBody PiIncidentPayload payload) {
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

    // ── Legacy state transitions (deprecated — use /verify) ──────────────────
    @PutMapping("/{id}/reject")
    @SecurityRequirement(name = "bearerAuth")
    public ResponseEntity<?> reject(@PathVariable String id) {
        return incidentRepository.findById(id).map(incident -> {
            incident.state = IncidentState.REJECTED;
            incidentRepository.save(incident);
            return ResponseEntity.ok(incident);
        }).orElse(ResponseEntity.notFound().build());
    }

    @PutMapping("/{id}/escalate")
    @SecurityRequirement(name = "bearerAuth")
    public ResponseEntity<?> escalate(@PathVariable String id) {
        return incidentRepository.findById(id).map(incident -> {
            incident.state = IncidentState.ESCALATED;
            incidentRepository.save(incident);
            return ResponseEntity.ok(incident);
        }).orElse(ResponseEntity.notFound().build());
    }

    @PutMapping("/{id}/resolve")
    @SecurityRequirement(name = "bearerAuth")
    public ResponseEntity<?> resolve(@PathVariable String id) {
        return incidentRepository.findById(id).map(incident -> {
            incident.state = IncidentState.RESOLVED;
            incidentRepository.save(incident);
            return ResponseEntity.ok(incident);
        }).orElse(ResponseEntity.notFound().build());
    }
}