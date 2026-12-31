package com.sip.backend.config;

import com.sip.backend.service.PiAuthenticationService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.annotation.Order;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import java.io.IOException;
import java.util.List;

/** Authenticates routine node traffic with backend-issued per-node credentials. */
@Component
@Order(1)
public class ApiKeyAuthFilter extends OncePerRequestFilter {
    public static final String NODE_ID_HEADER = "X-Node-Id";
    public static final String DEVICE_SECRET_HEADER = "X-Device-Secret";
    public static final String NODE_TOKEN_HEADER = "X-Node-Token";
    private final PiAuthenticationService piAuthService;

    public ApiKeyAuthFilter(PiAuthenticationService piAuthService) { this.piAuthService = piAuthService; }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String path = request.getRequestURI();
        String method = request.getMethod();
        boolean isDeviceEndpoint =
                (path.startsWith("/api/v1/nodes/") && path.endsWith("/heartbeat")) ||
                ("POST".equalsIgnoreCase(method) && path.startsWith("/api/v1/incidents")) ||
                ("POST".equalsIgnoreCase(method) && path.startsWith("/api/v1/evidence/")) ||
                path.startsWith("/api/v1/commands/") || path.startsWith("/api/v1/media/");
        if (!isDeviceEndpoint) { chain.doFilter(request, response); return; }

        String nodeId = request.getHeader(NODE_ID_HEADER);
        String deviceSecret = request.getHeader(DEVICE_SECRET_HEADER);
        String nodeToken = request.getHeader(NODE_TOKEN_HEADER);
        if (nodeId != null && !nodeId.isBlank()) {
            boolean valid = deviceSecret != null && !deviceSecret.isBlank()
                    ? piAuthService.validateDeviceSecret(nodeId, deviceSecret)
                    : nodeToken != null && !nodeToken.isBlank() && piAuthService.validateNodeToken(nodeId, nodeToken);
            if (valid) {
                var auth = new UsernamePasswordAuthenticationToken(nodeId, null,
                        List.of(new SimpleGrantedAuthority("ROLE_DEVICE"), new SimpleGrantedAuthority("ROLE_NODE")));
                SecurityContextHolder.getContext().setAuthentication(auth);
                chain.doFilter(request, response);
                return;
            }
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            response.setContentType("application/json");
            response.getWriter().write("{\"error\":\"Invalid node credential\"}");
            return;
        }
        if (request.getHeader("X-API-Key") != null) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            response.setContentType("application/json");
            response.getWriter().write("{\"error\":\"Shared enrollment keys are no longer accepted\"}");
            return;
        }
        chain.doFilter(request, response);
    }
}
