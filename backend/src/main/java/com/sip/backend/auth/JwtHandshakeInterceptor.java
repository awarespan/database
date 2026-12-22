package com.sip.backend.auth;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.server.HandshakeInterceptor;

import java.util.Arrays;
import java.util.Map;
import java.util.Set;

/** Authenticates WebSocket handshakes using the same bearer access token as REST. */
@Component
public class JwtHandshakeInterceptor implements HandshakeInterceptor {

    public static final String EVENTS_PROTOCOL = "awarespan.events.v1";
    private static final String BROWSER_TOKEN_PREFIX = "bearer.";
    public static final String EXPIRES_AT = "accessTokenExpiresAt";

    private final JwtService jwtService;

    public JwtHandshakeInterceptor(JwtService jwtService) {
        this.jwtService = jwtService;
    }

    @Override
    public boolean beforeHandshake(ServerHttpRequest request, ServerHttpResponse response,
                                   WebSocketHandler handler, Map<String, Object> attributes) {
        String authorization = request.getHeaders().getFirst(HttpHeaders.AUTHORIZATION);
        String token = authorization == null ? browserToken(request.getHeaders())
                : authorization.startsWith("Bearer ") ? authorization.substring(7).trim() : "";
        try {
            var claims = jwtService.parseClaims(token);
            String role = claims.get("role", String.class);
            if (role != null && Set.of("ADMIN", "OPERATOR").contains(role)
                    && claims.getSubject() != null && claims.getExpiration() != null) {
                attributes.put("userId", claims.getSubject());
                attributes.put("role", role);
                attributes.put(EXPIRES_AT, claims.getExpiration().toInstant());
                return true;
            }
        } catch (io.jsonwebtoken.JwtException | IllegalArgumentException ignored) {
            // Authentication errors must not include the offered credential.
        }
        response.setStatusCode(HttpStatus.UNAUTHORIZED);
        return false;
    }

    private String browserToken(HttpHeaders headers) {
        var protocols = headers.getOrEmpty(HttpHeaders.SEC_WEBSOCKET_PROTOCOL).stream()
                .flatMap(value -> Arrays.stream(value.split(",")))
                .map(String::trim).toList();
        if (!protocols.contains(EVENTS_PROTOCOL)) {
            return "";
        }
        var credentials = protocols.stream().filter(value -> value.startsWith(BROWSER_TOKEN_PREFIX)).toList();
        return credentials.size() == 1 ? credentials.get(0).substring(BROWSER_TOKEN_PREFIX.length()) : "";
    }

    @Override
    public void afterHandshake(ServerHttpRequest request, ServerHttpResponse response,
                               WebSocketHandler handler, Exception exception) {
        // No post-handshake state to release.
    }
}
