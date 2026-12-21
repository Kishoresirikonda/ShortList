package com.shortlist.resume;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shortlist.AbstractIntegrationTest;
import com.shortlist.auth.UserRole;
import com.shortlist.outbox.OutboxEventRepository;
import com.shortlist.parsing.ResumeParser;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.apache.kafka.clients.admin.AdminClient;
import org.apache.kafka.clients.admin.AdminClientConfig;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecords;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.kafka.config.KafkaListenerEndpointRegistry;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.MessageListenerContainer;
import org.springframework.kafka.test.utils.KafkaTestUtils;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

class KafkaResumePipelineIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private ResumeRepository resumeRepository;

    @Autowired
    private OutboxEventRepository outboxEventRepository;

    @Autowired
    private KafkaListenerEndpointRegistry listenerRegistry;

    @Autowired
    private KafkaTemplate<String, String> kafkaTemplate;

    @MockitoSpyBean
    private ResumeParser resumeParserSpy;

    @Test
    void resumeUploadedTopicHasThreePartitions() throws Exception {
        try (AdminClient admin = AdminClient.create(Map.of(
                AdminClientConfig.BOOTSTRAP_SERVERS_CONFIG, KAFKA.getBootstrapServers()))) {
            var description = admin.describeTopics(List.of("resume.uploaded")).allTopicNames().get();
            assertThat(description.get("resume.uploaded").partitions()).hasSize(3);
        }
    }

    @Test
    void poisonPdfRetriesThreeTimesLandsInDltAndMarksResumeFailed() throws Exception {
        String token = registerAndLogin("poison_" + UUID.randomUUID() + "@example.com", UserRole.CANDIDATE);

        // Starts with valid PDF magic header so upload MIME check passes, but payload is corrupted for Tika parser
        byte[] poisonBytes = "%PDF-1.4\n%%CORRUPT_POISON_PAYLOAD_NO_XREF\n".getBytes(StandardCharsets.US_ASCII);
        MockMultipartFile poisonFile = new MockMultipartFile(
                "file", "poison.pdf", MediaType.APPLICATION_PDF_VALUE, poisonBytes);

        long resumeId = uploadAndGetId(token, poisonFile);

        await().atMost(Duration.ofSeconds(15)).untilAsserted(() -> {
            Resume resume = resumeRepository.findById(resumeId).orElseThrow();
            assertThat(resume.getStatus()).isEqualTo(ResumeStatus.FAILED);
            assertThat(resume.getFailureReason()).isNotBlank();
        });

        // Verify the failed record was published to resume.uploaded.DLT with key = resumeId
        try (Consumer<String, String> dltConsumer = createDltConsumer()) {
            dltConsumer.subscribe(List.of("resume.uploaded.DLT"));
            ConsumerRecords<String, String> records = KafkaTestUtils.getRecords(dltConsumer, Duration.ofSeconds(10));
            assertThat(records).anySatisfy(rec -> {
                assertThat(rec.key()).isEqualTo(String.valueOf(resumeId));
                assertThat(rec.value()).contains("\"resumeId\":" + resumeId);
            });
        }
    }

    @Test
    void stoppingConsumerMidWayAndRestartingStillParsesResumeAndRemainsIdempotent() throws Exception {
        String token = registerAndLogin("restart_" + UUID.randomUUID() + "@example.com", UserRole.CANDIDATE);
        MessageListenerContainer container = listenerRegistry.getListenerContainer(ResumeUploadedConsumer.LISTENER_ID);
        assertThat(container).isNotNull();

        // 1. Stop consumer before upload: outbox still publishes to Kafka while consumer is offline
        container.stop();
        await().atMost(Duration.ofSeconds(5)).until(() -> !container.isRunning());

        MockMultipartFile pdfFile = new MockMultipartFile(
                "file",
                "durable_candidate.pdf",
                MediaType.APPLICATION_PDF_VALUE,
                createPdf("Sonia Kapoor", "sonia@example.com", "Experience", "Java Engineer (2021 - 2023)", "Skills", "Java, Docker"));

        long resumeId = uploadAndGetId(token, pdfFile);

        await().atMost(Duration.ofSeconds(5)).untilAsserted(() ->
                assertThat(outboxEventRepository.countBySentAtIsNull()).isZero());
        assertThat(resumeRepository.findById(resumeId).orElseThrow().getStatus()).isEqualTo(ResumeStatus.PENDING);

        // 2. Simulate a mid-way crash on first delivery attempt after restart, then succeed on retry
        AtomicInteger parseAttempts = new AtomicInteger(0);
        doAnswer(invocation -> {
            if (parseAttempts.incrementAndGet() == 1) {
                throw new IllegalStateException("Simulated worker crash mid-way");
            }
            return invocation.callRealMethod();
        }).when(resumeParserSpy).parse(anyString(), anyString());

        container.start();

        await().atMost(Duration.ofSeconds(15)).untilAsserted(() -> {
            Resume parsed = resumeRepository.findById(resumeId).orElseThrow();
            assertThat(parsed.getStatus()).isEqualTo(ResumeStatus.PARSED);
            assertThat(parsed.getRawText()).contains("Sonia Kapoor");
        });
        assertThat(parseAttempts.get()).isEqualTo(2);

        // 3. Re-delivering the same event to Kafka is a safe no-op (idempotent)
        kafkaTemplate.send("resume.uploaded", String.valueOf(resumeId), "{\"resumeId\":" + resumeId + "}").get();
        await().during(Duration.ofSeconds(1)).atMost(Duration.ofSeconds(3)).untilAsserted(() -> {
            assertThat(parseAttempts.get()).isEqualTo(2);
            assertThat(resumeRepository.findById(resumeId).orElseThrow().getStatus()).isEqualTo(ResumeStatus.PARSED);
        });
    }

    private long uploadAndGetId(String token, MockMultipartFile file) throws Exception {
        MvcResult result = mockMvc.perform(multipart("/api/resumes")
                        .file(file)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asLong();
    }

    private Consumer<String, String> createDltConsumer() {
        Map<String, Object> props = Map.of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, KAFKA.getBootstrapServers(),
                ConsumerConfig.GROUP_ID_CONFIG, "dlt-verifier-" + UUID.randomUUID(),
                ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest",
                ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class,
                ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class
        );
        return new DefaultKafkaConsumerFactory<String, String>(props).createConsumer();
    }

    private String registerAndLogin(String email, UserRole role) throws Exception {
        String password = "Password123!";
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", email,
                                "password", password,
                                "role", role.name()))))
                .andExpect(status().isOk());

        MvcResult loginResult = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", email,
                                "password", password))))
                .andExpect(status().isOk())
                .andReturn();

        return objectMapper.readTree(loginResult.getResponse().getContentAsString()).get("token").asText();
    }

    private static byte[] createPdf(String... lines) throws IOException {
        try (PDDocument doc = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            PDPage page = new PDPage();
            doc.addPage(page);
            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                cs.beginText();
                cs.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 11);
                cs.newLineAtOffset(50, 720);
                for (int i = 0; i < lines.length; i++) {
                    if (i > 0) {
                        cs.newLineAtOffset(0, -18);
                    }
                    cs.showText(lines[i]);
                }
                cs.endText();
            }
            doc.save(out);
            return out.toByteArray();
        }
    }
}
