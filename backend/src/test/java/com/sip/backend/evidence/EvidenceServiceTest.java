package com.sip.backend.evidence;

import com.sip.backend.entity.Evidence;
import com.sip.backend.entity.Incident;
import com.sip.backend.entity.Node;
import com.sip.backend.repository.EvidenceRepository;
import com.sip.backend.repository.IncidentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EvidenceServiceTest {
    @Mock EvidenceRepository evidenceRepository;
    @Mock IncidentRepository incidentRepository;

    private EvidenceService service;

    @BeforeEach
    void setUp() {
        service = new EvidenceService(evidenceRepository, incidentRepository);
        Node node = new Node();
        node.id = "node-1";
        Incident incident = new Incident();
        incident.node = node;
        when(incidentRepository.findById("incident-1")).thenReturn(Optional.of(incident));
        lenient().when(evidenceRepository.findFirstByIncidentIdAndTypeOrderByCreatedAtDesc(anyString(), any()))
                .thenReturn(Optional.empty());
        lenient().when(evidenceRepository.save(any(Evidence.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
    }

    @Test
    void acceptsValidRiffWaveAudioWithGenericDeclaredMimeType() {
        byte[] wav = new byte[16];
        System.arraycopy("RIFF".getBytes(StandardCharsets.US_ASCII), 0, wav, 0, 4);
        System.arraycopy("WAVE".getBytes(StandardCharsets.US_ASCII), 0, wav, 8, 4);

        Evidence evidence = service.uploadAudio("incident-1", wav, "application/octet-stream", "node-1");

        assertEquals(Evidence.EvidenceType.AUDIO, evidence.type);
        assertEquals("audio/wav", evidence.mimeType);
        assertArrayEquals(wav, evidence.mediaData);
    }

    @Test
    void acceptsMp4FtypBoxEvenWhenFileSizeFieldIsNonzero() {
        byte[] mp4 = new byte[24];
        mp4[3] = 24;
        System.arraycopy("ftyp".getBytes(StandardCharsets.US_ASCII), 0, mp4, 4, 4);
        System.arraycopy("isom".getBytes(StandardCharsets.US_ASCII), 0, mp4, 8, 4);

        Evidence evidence = service.uploadVideo("incident-1", mp4, "application/octet-stream", "node-1");

        assertEquals(Evidence.EvidenceType.VIDEO, evidence.type);
        assertEquals("video/mp4", evidence.mimeType);
        assertArrayEquals(mp4, evidence.mediaData);
    }

    @Test
    void rejectsMediaWhoseDetectedTypeDoesNotMatchUploadType() {
        byte[] mp4 = new byte[24];
        System.arraycopy("ftyp".getBytes(StandardCharsets.US_ASCII), 0, mp4, 4, 4);

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> service.uploadAudio("incident-1", mp4, "audio/wav", "node-1"));

        assertEquals(HttpStatus.UNSUPPORTED_MEDIA_TYPE, error.getStatusCode());
    }


    @Test
    void rejectsTruncatedMp4FtypBox() {
        byte[] truncated = new byte[8];
        System.arraycopy("ftyp".getBytes(StandardCharsets.US_ASCII), 0, truncated, 4, 4);

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> service.uploadVideo("incident-1", truncated, "video/mp4", "node-1"));

        assertEquals(HttpStatus.UNSUPPORTED_MEDIA_TYPE, error.getStatusCode());
    }

    @Test
    void rejectsAudioBytesWhenUploadingAnImage() {
        byte[] wav = new byte[16];
        System.arraycopy("RIFF".getBytes(StandardCharsets.US_ASCII), 0, wav, 0, 4);
        System.arraycopy("WAVE".getBytes(StandardCharsets.US_ASCII), 0, wav, 8, 4);

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> service.uploadImage("incident-1", wav, "application/octet-stream", "node-1"));

        assertEquals(HttpStatus.UNSUPPORTED_MEDIA_TYPE, error.getStatusCode());
    }

    @Test
    void rejectsMalformedWaveHeader() {
        byte[] invalid = new byte[16];
        System.arraycopy("WAVE".getBytes(StandardCharsets.US_ASCII), 0, invalid, 0, 4);

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> service.uploadAudio("incident-1", invalid, "audio/wav", "node-1"));

        assertEquals(HttpStatus.UNSUPPORTED_MEDIA_TYPE, error.getStatusCode());
    }
}
