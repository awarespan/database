package com.sip.backend.realtime;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sip.backend.dto.IncidentDto;
import com.sip.backend.auth.JwtHandshakeInterceptor;
import org.springframework.web.socket.SubProtocolCapable;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class WebSocketBroadcaster extends TextWebSocketHandler implements SubProtocolCapable {

    private final Map<String, WebSocketSession> sessions = new ConcurrentHashMap<>();

    @Override
    public List<String> getSubProtocols() {
        return List.of(JwtHandshakeInterceptor.EVENTS_PROTOCOL);
    }
    private final ObjectMapper objectMapper = new ObjectMapper();

    @PostConstruct
    public void init() {
        objectMapper.findAndRegisterModules();
    }

    @PreDestroy
    public void destroy() {
        sessions.values().forEach(s -> {
            try { s.close(); } catch (Exception ignored) {}
        });
    }

    public void broadcast(WebSocketEvent event) {
        String json;
        try {
            json = objectMapper.writeValueAsString(event);
        } catch (Exception e) {
            return;
        }
        TextMessage message = new TextMessage(json);
        for (WebSocketSession session : sessions.values()) {
            try {
                Instant expiresAt = (Instant) session.getAttributes().get(JwtHandshakeInterceptor.EXPIRES_AT);
                if (expiresAt == null || !Instant.now().isBefore(expiresAt)) {
                    session.close(CloseStatus.POLICY_VIOLATION);
                    continue;
                }
                // Per-client authorisation: check user role for event access
                String userRole = (String) session.getAttributes().get("role");
                String userId = (String) session.getAttributes().get("userId");
                boolean authorised = false;
                if ("ADMIN".equals(userRole)) {
                    authorised = true;
                } else if ("OPERATOR".equals(userRole) && userId != null) {
                    // Operators receive all events; node scoping is handled at the API level
                    authorised = true;
                }
                if (authorised && session.isOpen()) {
                    session.sendMessage(message);
                }
            } catch (Exception ignored) {
                sessions.remove(session.getId(), session);
            }
        }
    }

    public void broadcastIncidentUpdated(IncidentDto incident) {
        broadcast(WebSocketEvent.of(WebSocketEvent.INCIDENT_UPDATED, incident));
    }

    public void broadcastIncidentNew(IncidentDto incident) {
        broadcast(WebSocketEvent.of(WebSocketEvent.INCIDENT_NEW, incident));
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        sessions.put(session.getId(), new ConcurrentWebSocketSessionDecorator(session, 5_000, 256 * 1024));
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        sessions.remove(session.getId());
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) {
    }
}