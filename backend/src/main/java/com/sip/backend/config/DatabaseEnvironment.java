package com.sip.backend.config;

import org.postgresql.Driver;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.boot.context.config.ConfigDataEnvironmentPostProcessor;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.Profiles;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Properties;
import java.util.Set;

public class DatabaseEnvironment implements EnvironmentPostProcessor, Ordered {
    private static final String JDBC_PREFIX = "jdbc:postgresql://";
    private static final String INVALID_URL = "DATABASE_URL must specify a PostgreSQL host and database";
    private static final Set<String> TLS_MODES = Set.of("require", "verify-ca", "verify-full");

    @Override
    public int getOrder() {
        return ConfigDataEnvironmentPostProcessor.ORDER + 1;
    }

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment env, SpringApplication app) {
        boolean production = env.acceptsProfiles(Profiles.of("production"))
                || "true".equalsIgnoreCase(env.getProperty("RENDER"));
        String url = env.getProperty("DATABASE_URL", "");
        boolean primary = !url.isBlank();
        if (!primary && !production) {
            return;
        }
        if (!primary) {
            String host = env.getProperty("DB_HOST", "");
            String database = env.getProperty("DB_NAME", "");
            if (host.isBlank() || database.isBlank()) {
                throw invalid("Set DATABASE_URL or both DB_HOST and DB_NAME in production");
            }
            url = JDBC_PREFIX + host + "/" + database + "?" + env.getProperty("DB_QUERY", "");
        }

        Map<String, Object> properties = parse(url, production,
                env.getProperty("DB_USER", env.getProperty("DATABASE_USERNAME", "")),
                env.getProperty("DB_PASSWORD", env.getProperty("DATABASE_PASSWORD", "")));
        if (production) {
            requireSecret(env.getProperty("app.jwt.secret"), "JWT_SECRET");
            requireSecret(env.getProperty("app.node.credential-salt"), "NODE_CREDENTIAL_SALT");
            requireSecret(env.getProperty("app.device-api-key"), "DEVICE_API_KEY");
        }
        env.getPropertySources().addFirst(new MapPropertySource("awarespan-database", properties));
    }

    static Map<String, Object> parse(String value, boolean production, String username, String password) {
        String url = value.strip();
        if (url.length() >= 2 && ((url.startsWith("'") && url.endsWith("'"))
                || (url.startsWith("\"") && url.endsWith("\"")))) {
            url = url.substring(1, url.length() - 1).strip();
        }
        try {
            String candidate = url.startsWith(JDBC_PREFIX) ? url.substring("jdbc:".length()) : url;
            int authorityEnd = candidate.indexOf('/', candidate.indexOf("://") + 3);
            boolean hasUriUserInfo = authorityEnd >= 0 && candidate.substring(0, authorityEnd).contains("@");
            if (!url.startsWith(JDBC_PREFIX) && (url.startsWith("postgres://") || url.startsWith("postgresql://"))
                    || url.startsWith(JDBC_PREFIX) && hasUriUserInfo) {
                URI uri = URI.create(candidate);
                if (uri.getHost() == null || uri.getRawFragment() != null || uri.getRawPath().length() < 2) {
                    throw invalid(INVALID_URL);
                }
                String authority = uri.getRawAuthority();
                String userInfo = uri.getRawUserInfo();
                if (userInfo != null) {
                    String[] parts = userInfo.split(":", 2);
                    username = decode(parts[0]);
                    if (parts.length == 2) {
                        password = decode(parts[1]);
                    }
                    authority = authority.substring(userInfo.length() + 1);
                }
                url = JDBC_PREFIX + authority + uri.getRawPath()
                        + (uri.getRawQuery() == null ? "" : "?" + uri.getRawQuery());
            }

            int query = url.indexOf('?');
            String endpoint = query < 0 ? url : url.substring(0, query);
            int databaseStart = endpoint.indexOf('/', JDBC_PREFIX.length());
            if (!endpoint.startsWith(JDBC_PREFIX) || databaseStart <= JDBC_PREFIX.length()
                    || databaseStart == endpoint.length() - 1 || endpoint.contains("@") || endpoint.contains("#")
                    || endpoint.chars().anyMatch(Character::isWhitespace)) {
                throw invalid(INVALID_URL);
            }
            Properties options = Driver.parseURL(url, null);
            if (options == null) {
                throw invalid(INVALID_URL);
            }
            username = options.getProperty("user", username);
            password = options.getProperty("password", password);
            if (production && (username.isBlank() || password.isBlank()
                    || Set.of("sipuser", "postgres", "localhost", "127.0.0.1", "[::1]").contains(username)
                    || Set.of("password", "postgres", "sipuser", "sippass", "sipuser_password").contains(password)
                    || Set.of("localhost", "127.0.0.1", "[::1]").contains(options.getProperty("PGHOST")))) {
                throw invalid("Production database requires a non-local host and configured application credentials");
            }
            String sslMode = options.getProperty("sslmode", production ? "require" : null);
            if (production && !TLS_MODES.contains(sslMode)) {
                throw invalid("Production DATABASE_URL requires sslmode=require, verify-ca or verify-full");
            }

            Map<String, Object> settings = new LinkedHashMap<>();
            settings.put("spring.datasource.url", endpoint);
            settings.put("spring.datasource.username", username);
            settings.put("spring.datasource.password", password);
            options.remove("user");
            options.remove("password");
            options.remove("PGHOST");
            options.remove("PGPORT");
            options.remove("PGDBNAME");
            if (sslMode != null) {
                options.setProperty("sslmode", sslMode);
            }
            for (String key : options.stringPropertyNames()) {
                settings.put("spring.datasource.hikari.data-source-properties[" + key + "]", options.getProperty(key));
            }
            return settings;
        } catch (IllegalArgumentException e) {
            if (e instanceof ConfigurationError) {
                throw e;
            }
            throw invalid(INVALID_URL);
        }
    }

    private static String decode(String text) {
        return URLDecoder.decode(text.replace("+", "%2B"), StandardCharsets.UTF_8);
    }

    private static void requireSecret(String secret, String name) {
        if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < 16
                || secret.contains("change-me") || secret.contains("your-") || secret.contains("replace-me")) {
            throw invalid(name + " must be set to a production secret");
        }
    }

    private static ConfigurationError invalid(String message) {
        return new ConfigurationError(message);
    }

    private static final class ConfigurationError extends IllegalArgumentException {
        private ConfigurationError(String message) {
            super(message);
        }
    }
}
