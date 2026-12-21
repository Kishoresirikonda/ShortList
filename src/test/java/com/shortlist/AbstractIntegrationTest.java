package com.shortlist;

import java.nio.file.Path;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.kafka.KafkaContainer;

@SpringBootTest
@AutoConfigureMockMvc
public abstract class AbstractIntegrationTest {

    @ServiceConnection
    protected static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>("postgres:16-alpine");

    @ServiceConnection
    protected static final KafkaContainer KAFKA =
            new KafkaContainer("apache/kafka-native:3.8.0");

    static {
        POSTGRES.start();
        KAFKA.start();
    }

    @TempDir
    protected static Path tempStorageDir;

    @DynamicPropertySource
    static void overrideBaseProperties(DynamicPropertyRegistry registry) {
        registry.add("shortlist.storage.dir", () -> tempStorageDir.toAbsolutePath().toString());
        registry.add("app.jwt.secret", () -> "test-only-256-bit-secret-key-for-shortlist-integration-tests-2026");
        registry.add("shortlist.outbox.poll-interval-ms", () -> "100");
    }
}
