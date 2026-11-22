package com.collabboard.integration;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

@SpringBootTest(useMainMethod = SpringBootTest.UseMainMethod.ALWAYS)
@ActiveProfiles("test")
@Import(DatabaseIntegrationTest.Containers.class)
public abstract class DatabaseIntegrationTest {
    @org.springframework.test.context.DynamicPropertySource
    static void authKey(org.springframework.test.context.DynamicPropertyRegistry properties) {
        byte[] bytes = new byte[32];
        new java.security.SecureRandom().nextBytes(bytes);
        String key = java.util.Base64.getEncoder().encodeToString(bytes);
        properties.add("auth.jwt-secret", () -> key);
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class Containers {
        @Bean
        @ServiceConnection
        PostgreSQLContainer<?> postgres() {
            return new PostgreSQLContainer<>("postgres:16");
        }

        @Bean
        @ServiceConnection(name = "redis")
        GenericContainer<?> redis() {
            // Keep the container and its mapped port alive while outage tests stop and restart Redis itself.
            return new GenericContainer<>(DockerImageName.parse("redis:7")).withExposedPorts(6379)
                    .withCommand("sh", "-c", "redis-server --daemonize yes && exec sleep infinity");
        }
    }
}
