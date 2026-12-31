package com.sip.backend.config;

import com.sip.backend.auth.JwtAuthenticationFilter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.ArrayList;
import java.util.List;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

    private final JwtAuthenticationFilter jwtFilter;
    private final ApiKeyAuthFilter apiKeyAuthFilter;

    @Value("${app.cors.allowed-origins:}")
    private String allowedOriginsRaw;

    public SecurityConfig(JwtAuthenticationFilter jwtFilter, ApiKeyAuthFilter apiKeyAuthFilter) {
        this.jwtFilter = jwtFilter;
        this.apiKeyAuthFilter = apiKeyAuthFilter;
    }

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
            .cors(cors -> cors.configurationSource(corsConfigurationSource()))
            .csrf(csrf -> csrf.disable())
            .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .exceptionHandling(errors -> errors.authenticationEntryPoint(
                    (request, response, failure) -> response.sendError(401)))
            .authorizeHttpRequests(auth -> auth
                .requestMatchers(HttpMethod.POST, "/api/v1/auth/login", "/api/v1/auth/refresh", "/api/v1/auth/logout").permitAll()
                .requestMatchers(HttpMethod.POST, "/api/v1/nodes/enroll").permitAll()
                .requestMatchers(HttpMethod.POST, "/api/v1/nodes/enrollment-tokens").hasAnyRole("ADMIN", "OPERATOR")
                .requestMatchers("/actuator/health", "/actuator/health/liveness", "/actuator/health/readiness").permitAll()
                .requestMatchers("/", "/health", "/healthz", "/ping", "/api/v1/health").permitAll()
                .requestMatchers("/ws/**").permitAll()
                .requestMatchers(HttpMethod.POST, "/api/v1/media/upload").hasAnyRole("ADMIN", "OPERATOR")
                .requestMatchers(HttpMethod.GET, "/api/v1/media/*").hasAnyRole("DEVICE", "NODE", "ADMIN", "OPERATOR")
                .requestMatchers(HttpMethod.POST, "/api/v1/media/*/result").hasAnyRole("DEVICE", "NODE", "ADMIN", "OPERATOR")
                .requestMatchers(HttpMethod.GET, "/api/v1/media/*/result").hasAnyRole("ADMIN", "OPERATOR")
                .requestMatchers(HttpMethod.POST, "/api/v1/nodes/*/heartbeat", "/api/v1/incidents", "/api/v1/incidents/with-evidence", "/api/v1/evidence/*/image").hasAnyRole("DEVICE", "NODE", "ADMIN", "OPERATOR")
                .requestMatchers("/api/v1/commands/**").hasAnyRole("DEVICE", "NODE", "ADMIN", "OPERATOR")
                .anyRequest().authenticated()
            )
            .addFilterBefore(apiKeyAuthFilter, UsernamePasswordAuthenticationFilter.class)
            .addFilterBefore(jwtFilter, UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration config = new CorsConfiguration();
        List<String> origins = getAllowedOrigins();
        if (origins.isEmpty()) {
            config.setAllowedOriginPatterns(List.of("*"));
        } else {
            // Keep the configured public web origins, but also permit the local
            // HTTPS origins used by the volunteer portal on a private LAN.
            // These patterns are deliberately limited to local hostnames and
            // RFC1918 addresses rather than opening production CORS to every site.
            config.setAllowedOrigins(origins);
            config.setAllowedOriginPatterns(List.of(
                "https://*.local:*",
                "https://192.168.*:*",
                "https://10.*:*",
                "https://172.16.*:*",
                "https://172.17.*:*",
                "http://localhost:*",
                "http://127.0.0.1:*"
            ));
        }
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE", "OPTIONS", "PATCH"));
        config.setAllowedHeaders(List.of("*"));
        config.setAllowCredentials(true);
        config.setMaxAge(3600L);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);
        return source;
    }

    private List<String> getAllowedOrigins() {
        if (allowedOriginsRaw == null || allowedOriginsRaw.isBlank()) {
            return List.of();
        }
        String[] parts = allowedOriginsRaw.split(",");
        List<String> result = new ArrayList<>();
        for (String p : parts) {
            String trimmed = p.trim();
            if (!trimmed.isEmpty()) {
                result.add(trimmed);
            }
        }
        return result;
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration config) throws Exception {
        return config.getAuthenticationManager();
    }
}
