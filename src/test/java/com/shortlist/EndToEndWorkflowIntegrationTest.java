package com.shortlist;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shortlist.auth.UserRole;
import com.shortlist.common.web.RequestLoggingFilter;
import com.shortlist.job.JobRepository;
import com.shortlist.matching.MatchResultRepository;
import com.shortlist.outbox.OutboxEventRepository;
import com.shortlist.resume.Resume;
import com.shortlist.resume.ResumeRepository;
import com.shortlist.resume.ResumeStatus;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@ExtendWith(OutputCaptureExtension.class)
class EndToEndWorkflowIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private ResumeRepository resumeRepository;

    @Autowired
    private JobRepository jobRepository;

    @Autowired
    private OutboxEventRepository outboxEventRepository;

    @Autowired
    private MatchResultRepository matchResultRepository;

    @BeforeEach
    void cleanDatabase() {
        matchResultRepository.deleteAll();
        jobRepository.deleteAll();
        outboxEventRepository.deleteAll();
        resumeRepository.deleteAll();
    }

    @Test
    void endToEndFlowStaticAssetsActuatorErrorShapeAndPrivacyLogs(CapturedOutput output) throws Exception {
        // 1. Static frontend & health endpoint are publicly served without token
        mockMvc.perform(get("/"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("<title>ShortList</title>")))
                .andExpect(header().exists(RequestLoggingFilter.REQUEST_ID_HEADER));

        mockMvc.perform(get("/assets/app.css"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));

        // Protected actuator and swagger endpoints require auth outside dev profile
        mockMvc.perform(get("/actuator/info"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.message").isNotEmpty())
                .andExpect(jsonPath("$.timestamp").isNotEmpty());

        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isUnauthorized());

        // 2. Register and login recruiter
        String email = "e2e_recruiter_" + UUID.randomUUID() + "@shortlist.dev";
        String password = "StrongPassword123!";
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", email,
                                "password", password,
                                "role", UserRole.RECRUITER.name()))))
                .andExpect(status().isOk());

        MvcResult loginResult = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", email,
                                "password", password))))
                .andExpect(status().isOk())
                .andReturn();
        String token = objectMapper.readTree(loginResult.getResponse().getContentAsString()).get("token").asText();

        // Validation error returns consistent {message, status, timestamp}
        mockMvc.perform(post("/api/jobs")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").isNotEmpty())
                .andExpect(jsonPath("$.timestamp").isNotEmpty());

        // 3. Create job
        MvcResult jobResult = mockMvc.perform(post("/api/jobs")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "title", "Platform Backend Engineer",
                                "description", "Build Spring Boot microservices with PostgreSQL and Docker.",
                                "minExperienceYears", new BigDecimal("2.0"),
                                "requiredSkills", List.of("Java", "Spring Boot", "PostgreSQL"),
                                "preferredSkills", List.of("Docker")))))
                .andExpect(status().isCreated())
                .andReturn();
        long jobId = objectMapper.readTree(jobResult.getResponse().getContentAsString()).get("id").asLong();

        // 4. Upload 3 resumes (including distinctive PII/text for log privacy scan)
        long r1 = uploadPdf(token, "secret_zaphod_cv.pdf",
                "Zaphod Beeblebrox",
                "zaphod.private@example.com | +91 98765 00112",
                "Experience",
                "Staff Engineer, Magrathea (Jan 2020 - Dec 2024)",
                "Technical Skills",
                "Java, Spring Boot, PostgreSQL, Docker CONFIDENTIAL_RESUME_TOKEN_9911",
                "Education",
                "M.Tech CS (2017 - 2019)");

        long r2 = uploadPdf(token, "mid_dev.pdf",
                "Kiran Rao",
                "kiran.rao@example.com | 9811122233",
                "Experience",
                "Java Developer, CloudNine (Jan 2023 - Dec 2023)",
                "Technical Skills",
                "Java, PostgreSQL",
                "Education",
                "B.Tech IT (2018 - 2022)");

        long r3 = uploadPdf(token, "junior_ui.pdf",
                "Maya Sen",
                "maya.sen@example.com | 9822233344",
                "Experience",
                "UI Intern, PixelLab (Jan 2024 - Jun 2024)",
                "Technical Skills",
                "React, HTML5",
                "Education",
                "B.Sc CS (2020 - 2023)");

        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
            assertThat(resumeRepository.findById(r1).orElseThrow().getStatus()).isEqualTo(ResumeStatus.PARSED);
            assertThat(resumeRepository.findById(r2).orElseThrow().getStatus()).isEqualTo(ResumeStatus.PARSED);
            assertThat(resumeRepository.findById(r3).orElseThrow().getStatus()).isEqualTo(ResumeStatus.PARSED);
        });

        // 5. Privacy check: captured logs must contain zero resume text, PII, or uploaded filenames
        String logs = output.getAll();
        assertThat(logs)
                .doesNotContain("Zaphod Beeblebrox")
                .doesNotContain("zaphod.private@example.com")
                .doesNotContain("98765 00112")
                .doesNotContain("CONFIDENTIAL_RESUME_TOKEN_9911")
                .doesNotContain("secret_zaphod_cv.pdf");
        assertThat(logs).contains("http_request method=GET path=/ status=200");

        // 6. Match and assert ranking order & breakdown shape
        mockMvc.perform(post("/api/jobs/" + jobId + "/match")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.processed").value(3));

        MvcResult rankingsResult = mockMvc.perform(get("/api/jobs/" + jobId + "/rankings")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].resumeId").value(r1))
                .andExpect(jsonPath("$[0].candidateName").value("Zaphod Beeblebrox"))
                .andExpect(jsonPath("$[0].breakdown.requiredSkills.score").value(45.0))
                .andExpect(jsonPath("$[0].breakdown.preferredSkills.score").value(15.0))
                .andExpect(jsonPath("$[0].breakdown.experience.score").value(20.0))
                .andExpect(jsonPath("$[0].breakdown.education.score").value(10.0))
                .andExpect(jsonPath("$[1].resumeId").value(r2))
                .andExpect(jsonPath("$[2].resumeId").value(r3))
                .andReturn();

        JsonNode rankings = objectMapper.readTree(rankingsResult.getResponse().getContentAsString());
        assertThat(rankings.get(0).get("totalScore").decimalValue())
                .isGreaterThan(rankings.get(1).get("totalScore").decimalValue());

        // 7. Delete top resume and verify file, DB row, and match results are removed
        Resume deletedTarget = resumeRepository.findById(r1).orElseThrow();
        Path diskFile = tempStorageDir.resolve(deletedTarget.getFilePath());
        assertThat(Files.exists(diskFile)).isTrue();

        mockMvc.perform(delete("/api/resumes/" + r1)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isNoContent());

        assertThat(Files.exists(diskFile)).isFalse();
        assertThat(resumeRepository.findById(r1)).isEmpty();
        assertThat(matchResultRepository.findByJobIdAndResumeId(jobId, r1)).isEmpty();

        mockMvc.perform(get("/api/jobs/" + jobId + "/rankings")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].resumeId").value(r2));
    }

    private long uploadPdf(String token, String filename, String... lines) throws Exception {
        MockMultipartFile file = new MockMultipartFile(
                "file", filename, MediaType.APPLICATION_PDF_VALUE, createPdf(lines));
        MvcResult result = mockMvc.perform(multipart("/api/resumes")
                        .file(file)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isAccepted())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asLong();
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
