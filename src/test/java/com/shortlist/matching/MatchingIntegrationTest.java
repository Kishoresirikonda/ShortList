package com.shortlist.matching;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shortlist.AbstractIntegrationTest;
import com.shortlist.auth.UserRole;
import com.shortlist.job.JobRepository;
import com.shortlist.outbox.OutboxEventRepository;
import com.shortlist.resume.ResumeRepository;
import com.shortlist.resume.ResumeStatus;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

class MatchingIntegrationTest extends AbstractIntegrationTest {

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
    void matchAndRankingsEndToEndWithOrderingIdempotencyAndAccessControl() throws Exception {
        String recruiterAToken = registerAndLogin("recA_" + UUID.randomUUID() + "@example.com", UserRole.RECRUITER);
        String recruiterBToken = registerAndLogin("recB_" + UUID.randomUUID() + "@example.com", UserRole.RECRUITER);
        String candidateToken = registerAndLogin("cand_" + UUID.randomUUID() + "@example.com", UserRole.CANDIDATE);

        // Create job without minEducationLevel (defaults to 0)
        String jobPayload = objectMapper.writeValueAsString(Map.of(
                "title", "Senior Java Backend Engineer",
                "description", "Build distributed Spring Boot services backed by PostgreSQL and Docker.",
                "minExperienceYears", new BigDecimal("2.0"),
                "requiredSkills", List.of("Java", "Spring Boot", "PostgreSQL"),
                "preferredSkills", List.of("Docker", "Redis")
        ));

        MvcResult jobResult = mockMvc.perform(post("/api/jobs")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + recruiterAToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jobPayload))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.minEducationLevel").value(0))
                .andReturn();
        long jobId = objectMapper.readTree(jobResult.getResponse().getContentAsString()).get("id").asLong();

        // Empty rankings before matching
        mockMvc.perform(get("/api/jobs/" + jobId + "/rankings")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + recruiterAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray())
                .andExpect(jsonPath("$").isEmpty());

        // Upload 3 resumes (strong, medium, weak)
        long strongId = uploadPdf(candidateToken, "strong.pdf",
                "Aarav Sharma",
                "aarav@example.com | +91 98765 43210",
                "Experience",
                "Senior Java Engineer, Acme (Jan 2021 - Dec 2024)",
                "Technical Skills",
                "Java, Spring Boot, PostgreSQL, Docker, Redis",
                "Education",
                "M.Tech Computer Science (2018 - 2020)");

        long mediumId = uploadPdf(candidateToken, "medium.pdf",
                "Neha Verma",
                "neha@example.com | +91 98765 11111",
                "Experience",
                "Java Developer, Beta (Jan 2023 - Dec 2023)",
                "Technical Skills",
                "Java, PostgreSQL",
                "Education",
                "B.Tech CS (2019 - 2023)");

        long weakId = uploadPdf(candidateToken, "weak.pdf",
                "Ritu Das",
                "ritu@example.com | +91 98765 22222",
                "Experience",
                "Frontend Intern, Gamma (Jan 2024 - Jun 2024)",
                "Technical Skills",
                "React, CSS3",
                "Education",
                "B.Sc IT (2020 - 2023)");

        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
            assertThat(resumeRepository.findById(strongId).orElseThrow().getStatus()).isEqualTo(ResumeStatus.PARSED);
            assertThat(resumeRepository.findById(mediumId).orElseThrow().getStatus()).isEqualTo(ResumeStatus.PARSED);
            assertThat(resumeRepository.findById(weakId).orElseThrow().getStatus()).isEqualTo(ResumeStatus.PARSED);
        });

        // Run matching
        mockMvc.perform(post("/api/jobs/" + jobId + "/match")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + recruiterAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.processed").value(3));

        // Verify rankings shape and order: strong > medium > weak
        MvcResult rankingsResult = mockMvc.perform(get("/api/jobs/" + jobId + "/rankings")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + recruiterAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].resumeId").value(strongId))
                .andExpect(jsonPath("$[0].candidateName").value("Aarav Sharma"))
                .andExpect(jsonPath("$[0].breakdown.requiredSkills.score").value(45.0))
                .andExpect(jsonPath("$[0].breakdown.requiredSkills.matched.length()").value(3))
                .andExpect(jsonPath("$[0].breakdown.requiredSkills.missing").isEmpty())
                .andExpect(jsonPath("$[0].breakdown.preferredSkills.score").value(15.0))
                .andExpect(jsonPath("$[0].breakdown.experience.score").value(20.0))
                .andExpect(jsonPath("$[0].breakdown.experience.candidateYears").value(4.0))
                .andExpect(jsonPath("$[0].breakdown.experience.required").value(2.0))
                .andExpect(jsonPath("$[0].breakdown.education.score").value(10.0))
                .andExpect(jsonPath("$[0].breakdown.textSimilarity.score").isNumber())
                .andExpect(jsonPath("$[1].resumeId").value(mediumId))
                .andExpect(jsonPath("$[2].resumeId").value(weakId))
                .andReturn();

        JsonNode rankings = objectMapper.readTree(rankingsResult.getResponse().getContentAsString());
        assertThat(rankings.get(0).get("totalScore").decimalValue())
                .isGreaterThan(rankings.get(1).get("totalScore").decimalValue());
        assertThat(rankings.get(1).get("totalScore").decimalValue())
                .isGreaterThan(rankings.get(2).get("totalScore").decimalValue());

        // Re-running match is idempotent (no duplicate match_results rows)
        mockMvc.perform(post("/api/jobs/" + jobId + "/match")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + recruiterAToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.processed").value(3));
        assertThat(matchResultRepository.findAllByJobId(jobId)).hasSize(3);

        // Another recruiter cannot run match or read rankings for this job (403)
        mockMvc.perform(post("/api/jobs/" + jobId + "/match")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + recruiterBToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/jobs/" + jobId + "/rankings")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + recruiterBToken))
                .andExpect(status().isForbidden());

        // Candidate cannot access match/rankings endpoints (403)
        mockMvc.perform(post("/api/jobs/" + jobId + "/match")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + candidateToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/jobs/" + jobId + "/rankings")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + candidateToken))
                .andExpect(status().isForbidden());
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
