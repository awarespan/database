package com.sip.backend.config;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DatabaseEnvironmentTest {
    @Test
    void handlesProviderUriWithEscapedCredentialsAndTls() {
        assertThat(DatabaseEnvironment.parse(
                "postgresql://operator:p%40ss+word@db.example.test/app?sslmode=verify-full&connectTimeout=5",
                true, "", ""))
                .containsEntry("spring.datasource.url", "jdbc:postgresql://db.example.test/app")
                .containsEntry("spring.datasource.username", "operator")
                .containsEntry("spring.datasource.password", "p@ss+word")
                .containsEntry("spring.datasource.hikari.data-source-properties[sslmode]", "verify-full")
                .containsEntry("spring.datasource.hikari.data-source-properties[connectTimeout]", "5");
    }

    @Test
    void extractsJdbcCredentialsAndDefaultsToTlsInProduction() {
        assertThat(DatabaseEnvironment.parse(
                "jdbc:postgresql://db.example.test:5433/app?user=operator&password=p%26ss", true, "", ""))
                .containsEntry("spring.datasource.url", "jdbc:postgresql://db.example.test:5433/app")
                .containsEntry("spring.datasource.username", "operator")
                .containsEntry("spring.datasource.password", "p&ss")
                .containsEntry("spring.datasource.hikari.data-source-properties[sslmode]", "require");
    }

    @Test
    void acceptsQuotedRenderValuesAndJdbcUriUserInfo() {
        for (String url : new String[]{
                " 'postgresql://operator:p%40ss@db.example.test/app?sslmode=require' ",
                "\"jdbc:postgresql://operator:p%40ss@db.example.test/app?sslmode=require\""
        }) {
            assertThat(DatabaseEnvironment.parse(url, true, "", ""))
                    .containsEntry("spring.datasource.url", "jdbc:postgresql://db.example.test/app")
                    .containsEntry("spring.datasource.username", "operator")
                    .containsEntry("spring.datasource.password", "p@ss");
        }
    }

    @Test
    void rejectsMissingConfigurationOnRender() {
        var environment = new MockEnvironment().withProperty("RENDER", "true");
        assertThatThrownBy(() -> new DatabaseEnvironment().postProcessEnvironment(environment, null))
                .hasMessageContaining("Set DATABASE_URL");
    }

    @Test
    void rejectsMissingCredentialsInsecureTlsAndLocalFallback() {
        assertThatThrownBy(() -> DatabaseEnvironment.parse("postgres://db.example.test/app", true, "operator", ""))
                .hasMessageContaining("configured application credentials");
        assertThatThrownBy(() -> DatabaseEnvironment.parse(
                "postgres://operator:test-only@db.example.test/app?sslmode=disable", true, "", ""))
                .hasMessageContaining("requires sslmode");
        assertThatThrownBy(() -> DatabaseEnvironment.parse(
                "jdbc:postgresql://localhost/app", true, "operator", "test-only"))
                .hasMessageContaining("non-local host");
    }

    @Test
    void malformedUriDoesNotRetainOrLogUrlOrCredentials() {
        assertThatThrownBy(() -> DatabaseEnvironment.parse(
                "postgresql://user:private%bad%secret@/app", true, "", ""))
                .hasMessage("DATABASE_URL must specify a PostgreSQL host and database")
                .hasNoCause();
    }

    @Test
    void supportsCurrentSplitRenderSettingsWhileMigratingToDatabaseUrl() {
        var environment = new MockEnvironment().withProperty("RENDER", "true")
                .withProperty("DB_HOST", "db.example.test")
                .withProperty("DB_NAME", "app")
                .withProperty("DB_QUERY", "user=operator&sslmode=require")
                .withProperty("DB_PASSWORD", "fixture-password")
                .withProperty("app.jwt.secret", "fixture-long-signing-key-for-tests")
                .withProperty("app.node.credential-salt", "fixture-node-salt")
                .withProperty("app.device-api-key", "fixture-enrollment-key");
        new DatabaseEnvironment().postProcessEnvironment(environment, null);
        assertThat(environment.getProperty("spring.datasource.username")).isEqualTo("operator");
        assertThat(environment.getProperty("spring.datasource.password")).isEqualTo("fixture-password");
    }
}
