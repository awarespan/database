package com.sip.backend.realtime;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sip.backend.entity.User;
import com.sip.backend.repository.UserRepository;
import com.sip.backend.service.NodeEnrollmentTokenService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.net.http.WebSocketHandshakeException;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.datasource.url=jdbc:h2:mem:operator-pipeline;DB_CLOSE_DELAY=-1;MODE=PostgreSQL",
        "app.cors.allowed-origins=https://console.example.test"
})
@ActiveProfiles("test")
class OperatorPipelineTest {
    @LocalServerPort int port;
    @Autowired ObjectMapper json;
    @Autowired UserRepository users;
    @Autowired PasswordEncoder passwords;
    @Autowired NodeEnrollmentTokenService enrollmentTokens;

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    @Test
    void commitsNodeEventsAndOperatorDecisionsAndDeliversBothToAuthenticatedClients() throws Exception {
        String operator = "fixture-user-" + UUID.randomUUID();
        String password = UUID.randomUUID().toString();
        String installationId = UUID.randomUUID().toString();
        var provisioning = enrollmentTokens.issue(installationId);
        var enrollment = send("POST", "/api/v1/nodes/enroll", Map.of("installationId", installationId),
                Map.of("X-Node-Provisioning-Token", provisioning.token()));
        assertThat(enrollment.statusCode()).isEqualTo(200);
        JsonNode node = json.readTree(enrollment.body());
        String nodeId = node.path("nodeId").asText();
        String deviceSecret = node.path("deviceSecret").asText();
        assertThat(nodeId).isNotBlank();
        assertThat(deviceSecret).isNotBlank();

        users.save(new User(operator, operator, passwords.encode(password), User.Role.OPERATOR));
        var login = send("POST", "/api/v1/auth/login", Map.of("username", operator, "password", password), Map.of());
        assertThat(login.statusCode()).isEqualTo(200);
        JsonNode session = json.readTree(login.body());
        String access = session.path("token").asText();
        String refresh = session.path("refreshToken").asText();
        Map<String, String> bearer = Map.of("Authorization", "Bearer " + access);

        URI events = URI.create("ws://localhost:" + port + "/ws/events");
        var rejected = assertThrows(ExecutionException.class, () -> http.newWebSocketBuilder()
                .subprotocols("awarespan.events.v1").buildAsync(events, new EventListener()).get(5, TimeUnit.SECONDS));
        assertThat(rejected.getCause()).isInstanceOf(WebSocketHandshakeException.class);
        assertThat(((WebSocketHandshakeException) rejected.getCause()).getResponse().statusCode()).isEqualTo(401);

        EventListener browserStream = new EventListener();
        EventListener nativeStream = new EventListener();
        var browser = http.newWebSocketBuilder().header("Origin", "https://console.example.test")
                .subprotocols("awarespan.events.v1", "bearer." + access)
                .buildAsync(events, browserStream).get(5, TimeUnit.SECONDS);
        var nativeClient = http.newWebSocketBuilder().header("Authorization", "Bearer " + access)
                .buildAsync(events, nativeStream).get(5, TimeUnit.SECONDS);
        try {
            assertThat(browser.getSubprotocol()).isEqualTo("awarespan.events.v1");
            var identity = Map.of("X-Node-Id", nodeId, "X-Device-Secret", deviceSecret);
            var heartbeat = send("POST", "/api/v1/nodes/" + nodeId + "/heartbeat",
                    Map.of("batteryLevel", 72, "queueDepth", 0), identity);
            assertThat(heartbeat.statusCode()).isEqualTo(200);
            JsonNode telemetry = json.readTree(heartbeat.body());
            assertThat(telemetry.path("nodeId").asText()).isEqualTo(nodeId);
            assertThat(telemetry.has("node")).isFalse();
            assertThat(telemetry.has("deviceSecret")).isFalse();
            String incidentId = "fixture-incident-" + UUID.randomUUID();
            var payload = Map.of("incidentId", incidentId, "idempotencyKey", incidentId, "nodeId", nodeId,
                    "threatDescription", "Isolated acceptance fixture", "threatType", "WEAPON", "threatSeverity", "LOW");
            var spoof = send("POST", "/api/v1/incidents", Map.of("nodeId", "other-node"), identity);
            assertThat(spoof.statusCode()).isEqualTo(403);
            var ingest = send("POST", "/api/v1/incidents", payload, identity);
            assertThat(ingest.statusCode()).isEqualTo(201);
            for (var stream : List.of(browserStream, nativeStream)) {
                assertEvent(stream, "INCIDENT_NEW", incidentId, "PENDING_VERIFICATION");
            }

            String path = "/api/v1/incidents/" + incidentId;
            var pending = send("GET", path, null, bearer);
            assertThat(pending.statusCode()).isEqualTo(200);
            assertThat(json.readTree(pending.body()).path("state").asText()).isEqualTo("PENDING_VERIFICATION");

            var verified = send("POST", path + "/verify", Map.of("label", "UNCERTAIN", "notes", "Fixture only"), bearer);
            assertThat(verified.statusCode()).isEqualTo(200);
            for (var stream : List.of(browserStream, nativeStream)) {
                assertEvent(stream, "INCIDENT_UPDATED", incidentId, "ESCALATED");
            }
            var audit = send("GET", path + "/events", null, bearer);
            assertThat(audit.statusCode()).isEqualTo(200);
            assertThat(json.readTree(audit.body()).get(0).path("eventType").asText()).isEqualTo("INCIDENT_VERIFIED");

            var resolved = send("PUT", path + "/resolve", null, bearer);
            assertThat(resolved.statusCode()).isEqualTo(200);
            for (var stream : List.of(browserStream, nativeStream)) {
                assertEvent(stream, "INCIDENT_UPDATED", incidentId, "RESOLVED");
            }

            var rotated = send("POST", "/api/v1/auth/refresh", Map.of("refreshToken", refresh), Map.of());
            assertThat(rotated.statusCode()).isEqualTo(200);
            assertThat(json.readTree(rotated.body()).path("refreshToken").asText()).isNotEqualTo(refresh);
            assertThat(send("POST", "/api/v1/auth/refresh", Map.of("refreshToken", refresh), Map.of()).statusCode())
                    .isEqualTo(401);
        } finally {
            browser.abort();
            nativeClient.abort();
        }
    }

    private HttpResponse<String> send(String method, String path, Object body, Map<String, String> headers)
            throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).timeout(Duration.ofSeconds(8));
        headers.forEach(request::header);
        if (body != null) request.header("Content-Type", "application/json");
        request.method(method, body == null ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)));
        return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private void assertEvent(EventListener listener, String type, String id, String state) throws Exception {
        JsonNode event = null;
        for (int i = 0; i < 5; i++) {
            String message = listener.messages.poll(2, TimeUnit.SECONDS);
            if (message == null) break;
            JsonNode candidate = json.readTree(message);
            if (id.equals(candidate.path("payload").path("id").asText())) {
                event = candidate;
                break;
            }
        }
        assertNotNull(event, "Expected WebSocket event " + type);
        assertThat(event.path("type").asText()).isEqualTo(type);
        assertThat(event.path("payload").path("id").asText()).isEqualTo(id);
        assertThat(event.path("payload").path("state").asText()).isEqualTo(state);
    }

    private static class EventListener implements WebSocket.Listener {
        private final LinkedBlockingQueue<String> messages = new LinkedBlockingQueue<>();
        private final StringBuilder fragments = new StringBuilder();

        @Override
        public java.util.concurrent.CompletionStage<?> onText(WebSocket ws, CharSequence data, boolean last) {
            fragments.append(data);
            if (last) {
                messages.add(fragments.toString());
                fragments.setLength(0);
            }
            ws.request(1);
            return null;
        }
    }
}
