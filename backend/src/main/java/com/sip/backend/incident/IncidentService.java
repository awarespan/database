package com.sip.backend.incident;

import com.sip.backend.common.ResourceNotFoundException;
import com.sip.backend.dto.*;
import com.sip.backend.entity.*;
import com.sip.backend.repository.*;
import com.sip.backend.audit.AuditService;
import com.sip.backend.realtime.WebSocketBroadcaster;
import org.springframework.data.domain.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.ArrayList;
import java.util.UUID;

@Service
public class IncidentService {

    private final IncidentRepository incidentRepository;
    private final NodeRepository nodeRepository;
    private final UserRepository userRepository;
    private final DetectionResultRepository detectionResultRepository;
    private final HumanAnnotationRepository annotationRepository;
    private final EvidenceRepository evidenceRepository;
    private final ResponseEventRepository responseEventRepository;
    private final AuditService auditService;
    private final WebSocketBroadcaster broadcaster;
    private final IncidentMapper mapper;

    public IncidentService(IncidentRepository incidentRepository, NodeRepository nodeRepository,
                           UserRepository userRepository, DetectionResultRepository detectionResultRepository,
                           HumanAnnotationRepository annotationRepository,
                           EvidenceRepository evidenceRepository,
                           ResponseEventRepository responseEventRepository,
                           AuditService auditService, WebSocketBroadcaster broadcaster,
                           IncidentMapper mapper) {
        this.incidentRepository = incidentRepository;
        this.nodeRepository = nodeRepository;
        this.userRepository = userRepository;
        this.detectionResultRepository = detectionResultRepository;
        this.annotationRepository = annotationRepository;
        this.evidenceRepository = evidenceRepository;
        this.responseEventRepository = responseEventRepository;
        this.auditService = auditService;
        this.broadcaster = broadcaster;
        this.mapper = mapper;
    }

    @Transactional(readOnly = true)
    public PageDto<IncidentDto> getIncidents(
            Integer page, Integer size, String state, String threatType,
            String nodeId, String from, String to) {
        int pageIndex = page != null ? page : 0;
        int pageSize = size != null ? size : 50;
        if (pageIndex < 0) throw new IllegalArgumentException("page must be zero or greater");
        if (pageSize < 1 || pageSize > 100) {
            throw new IllegalArgumentException("size must be between 1 and 100");
        }
        PageRequest pr = PageRequest.of(pageIndex, pageSize,
                Sort.by(Sort.Direction.DESC, "createdAt"));

        Incident.IncidentState stateFilter = parseEnum(state, Incident.IncidentState.class, null);
        Incident.ThreatType typeFilter = parseEnum(threatType, Incident.ThreatType.class, null);
        OffsetDateTime fromDt = parseOffsetDateTime(from);
        OffsetDateTime toDt = parseOffsetDateTime(to);
        if (fromDt != null && toDt != null && fromDt.isAfter(toDt)) {
            throw new IllegalArgumentException("from must be earlier than or equal to to");
        }

        Page<Incident> result;
        if (stateFilter == null && nodeId == null && typeFilter == null && fromDt == null && toDt == null) {
            result = incidentRepository.findAllByOrderByCreatedAtDesc(pr);
        } else {
            result = incidentRepository.search(stateFilter, nodeId, typeFilter, fromDt, toDt, pr);
        }
        List<Incident> pageIncidents = result.getContent();
        List<String> incidentIds = pageIncidents.stream().map(incident -> incident.id).toList();
        Map<String, List<ResponseEventDto>> responseEventsByIncident = new HashMap<>();
        if (!incidentIds.isEmpty()) {
            responseEventRepository.findByIncidentIdsOrderByTimestampDesc(incidentIds).forEach(responseEvent -> {
                String incidentId = responseEvent.incident.id;
                responseEventsByIncident.computeIfAbsent(incidentId, ignored -> new ArrayList<>())
                        .add(mapper.toResponseEventDto(responseEvent));
            });
        }
        List<IncidentDto> dtos = pageIncidents.stream().map(incident -> {
            IncidentDto dto = mapper.toDto(incident);
            dto.responseEvents = responseEventsByIncident.getOrDefault(dto.id, List.of());
            return dto;
        }).toList();

        return new PageDto<>(dtos, result.getNumber(), result.getSize(), result.getTotalElements());
    }

    @Transactional(readOnly = true)
    public IncidentSyncPageDto getIncidentSyncPage(String cursor, Integer limit) {
        int pageSize = limit != null ? limit : 100;
        if (pageSize < 1 || pageSize > 200) {
            throw new IllegalArgumentException("limit must be between 1 and 200");
        }

        IncidentSyncCursorCodec.Cursor decoded = IncidentSyncCursorCodec.decode(cursor);
        List<Incident> page;
        boolean hasMore;
        String nextCursor;
        if (decoded == null) {
            // First install gets a bounded recent snapshot; older history is not replayed as alerts.
            page = incidentRepository.findLatestForSync(PageRequest.of(0, pageSize));
            hasMore = false;
            // The bootstrap list is ordered newest-first; its first row is the snapshot high-water mark.
            // The next delta starts strictly after this (updatedAt, id) pair, avoiding replay of the snapshot.
            nextCursor = page.isEmpty()
                    ? IncidentSyncCursorCodec.encode(OffsetDateTime.now().minusSeconds(2), "")
                    : IncidentSyncCursorCodec.encode(page.get(0).updatedAt, page.get(0).id);
        } else {
            List<Incident> fetched = incidentRepository.findAfterSyncCursor(
                    decoded.updatedAt(), decoded.id(), PageRequest.of(0, pageSize + 1));
            hasMore = fetched.size() > pageSize;
            page = hasMore ? fetched.subList(0, pageSize) : fetched;
            nextCursor = page.isEmpty() ? cursor :
                    IncidentSyncCursorCodec.encode(page.get(page.size() - 1).updatedAt,
                            page.get(page.size() - 1).id);
        }

        List<String> incidentIds = page.stream().map(incident -> incident.id).toList();
        Map<String, List<ResponseEventDto>> responseEventsByIncident = new HashMap<>();
        if (!incidentIds.isEmpty()) {
            responseEventRepository.findByIncidentIdsOrderByTimestampDesc(incidentIds).forEach(responseEvent -> {
                String incidentId = responseEvent.incident.id;
                responseEventsByIncident.computeIfAbsent(incidentId, ignored -> new ArrayList<>())
                        .add(mapper.toResponseEventDto(responseEvent));
            });
        }
        List<IncidentDto> dtos = page.stream().map(incident -> {
            IncidentDto dto = mapper.toDto(incident);
            dto.responseEvents = responseEventsByIncident.getOrDefault(dto.id, List.of());
            return dto;
        }).toList();

        return new IncidentSyncPageDto(dtos, nextCursor, hasMore);
    }

    @Transactional(readOnly = true)
    public IncidentDto getIncident(String id) {
        Incident incident = findIncidentOrThrow(id);
        return enrichIncident(incident);
    }

    @Transactional
    public IncidentDto verify(String incidentId, VerificationRequest request, String annotatorId) {
        Incident incident = findForUpdate(incidentId);

        if (incident.state != Incident.IncidentState.PENDING_VERIFICATION
                && incident.state != Incident.IncidentState.DETECTED) {
            throw new IllegalStateException(
                "Incident must be in PENDING_VERIFICATION state to verify; current: " + incident.state);
        }

        User annotator = userRepository.findById(annotatorId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        HumanAnnotation.HumanLabel label;
        try {
            label = HumanAnnotation.HumanLabel.valueOf(request.label.toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Invalid label: " + request.label +
                ". Must be one of: FALSE_POSITIVE, TRUE_POSITIVE, UNCERTAIN");
        }

        HumanAnnotation annotation = new HumanAnnotation();
        annotation.id = UUID.randomUUID().toString();
        annotation.incident = incident;
        annotation.annotator = annotator;
        annotation.label = label;
        annotation.timestamp = OffsetDateTime.now();
        annotation.notes = request.notes;
        annotation.confidence = request.confidence;
        annotationRepository.save(annotation);

        if (incident.state == Incident.IncidentState.DETECTED) {
            incident.state = Incident.IncidentState.PENDING_VERIFICATION;
        }
        Incident.IncidentState newState = IncidentStateMachine.nextStateForVerification(label);
        IncidentStateMachine.validateTransition(incident.state, newState);
        incident.state = newState;
        incidentRepository.save(incident);

        ResponseEvent re = new ResponseEvent();
        re.id = UUID.randomUUID().toString();
        re.incident = incident;
        re.actionType = ResponseEvent.ActionType.VERIFICATION;
        re.timestamp = OffsetDateTime.now();
        re.result = label.name();
        re.autonomous = false;
        responseEventRepository.save(re);

        auditService.log("INCIDENT_VERIFIED", incident.id, annotatorId,
            "Label: " + label + ". Notes: " + request.notes);

        return notifyAfterCommit(incident);
    }

    @Transactional
    public IncidentDto transition(String id, Incident.IncidentState next, String operatorId) {
        Incident incident = findForUpdate(id);
        IncidentStateMachine.validateTransition(incident.state, next);
        Incident.IncidentState previous = incident.state;
        incident.state = next;
        incidentRepository.save(incident);
        auditService.log("INCIDENT_STATE_CHANGED", id, operatorId, previous.name() + " → " + next.name());
        return notifyAfterCommit(incident);
    }

    private Incident findForUpdate(String id) {
        return incidentRepository.findForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("INCIDENT_NOT_FOUND", "Incident not found: " + id));
    }

    private IncidentDto notifyAfterCommit(Incident incident) {
        // Prepare the response inside the transaction, but notify clients only after commit.
        // Otherwise a client could observe an update that later rolls back.
        IncidentDto response = enrichIncident(incident);
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                broadcaster.broadcastIncidentUpdated(response);
            }
        });
        return response;
    }

    @Transactional(readOnly = true)
    public List<AuditEventDto> getIncidentEvents(String incidentId) {
        findIncidentOrThrow(incidentId);
        return auditService.getByIncident(incidentId);
    }

    private IncidentDto enrichIncident(Incident incident) {
        IncidentDto dto = mapper.toDto(incident);
        dto.detection = detectionResultRepository.findByIncidentId(incident.id)
                .map(mapper::toDetectionDto).orElse(null);

        IncidentDetailDto detail = new IncidentDetailDto();
        detail.annotations = annotationRepository.findByIncidentIdOrderByTimestampDesc(incident.id)
                .stream().map(mapper::toAnnotationDto).toList();
        detail.responseEvents = responseEventRepository.findByIncidentIdOrderByTimestampDesc(incident.id)
                .stream().map(mapper::toResponseEventDto).toList();
        dto.responseEvents = detail.responseEvents;
        detail.evidence = evidenceRepository.findByIncidentId(incident.id)
                .stream().map(mapper::toEvidenceDto).toList();
        dto.detail = detail;

        return dto;
    }

    private Incident findIncidentOrThrow(String id) {
        return incidentRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("INCIDENT_NOT_FOUND",
                    "Incident not found: " + id));
    }

    private <T extends Enum<T>> T parseEnum(String value, Class<T> clazz, T defaultValue) {
        if (value == null || value.isBlank()) return defaultValue;
        try {
            return Enum.valueOf(clazz, value.toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Invalid " + clazz.getSimpleName() + " filter: " + value);
        }
    }

    private OffsetDateTime parseOffsetDateTime(String value) {
        if (value == null || value.isBlank()) return null;
        try {
            return OffsetDateTime.parse(value);
        } catch (Exception e) {
            throw new IllegalArgumentException("Invalid ISO-8601 datetime: " + value);
        }
    }
}