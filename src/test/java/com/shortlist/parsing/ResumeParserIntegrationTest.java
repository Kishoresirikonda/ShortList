package com.shortlist.parsing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shortlist.AbstractIntegrationTest;
import com.shortlist.auth.UserRole;
import com.shortlist.resume.Resume;
import com.shortlist.resume.ResumeRepository;
import com.shortlist.resume.ResumeStatus;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.UUID;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

class ResumeParserIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private ResumeParser resumeParser;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private ResumeRepository resumeRepository;

    @Test
    void parses01FresherWithOnlyProjects() throws Exception {
        ParsedResume parsed = resumeParser.parse(loadFixture("01_fresher_projects.txt"), "01_fresher_projects.txt");

        assertThat(parsed.name()).isEqualTo("Rohan Kulkarni");
        assertThat(parsed.email()).isEqualTo("rohan.kulkarni@example.com");
        assertThat(parsed.phone()).isEqualTo("+91 98765 43210");
        assertThat(parsed.years()).isNull();
        assertThat(parsed.educationLevelCode()).isEqualTo(2);
        assertThat(parsed.educationLevel()).isEqualTo("Bachelor");
        assertThat(parsed.skills()).containsExactly("Docker", "Java", "PostgreSQL", "REST API", "Spring Boot");
        assertThat(parsed.confidence().foundFields()).isEqualTo(5);
        assertThat(parsed.confidence().ofFields()).isEqualTo(6);
    }

    @Test
    void parses02FiveYearEngineerWithHyphenBreakAndAliases() throws Exception {
        ParsedResume parsed = resumeParser.parse(loadFixture("02_five_year_engineer.txt"), "02_five_year_engineer.txt");

        assertThat(parsed.name()).isEqualTo("Priya Nair");
        assertThat(parsed.email()).isEqualTo("priya.nair@techmail.in");
        assertThat(parsed.phone()).isEqualTo("9820112233");
        assertThat(parsed.years()).isEqualByComparingTo(new BigDecimal("5.0"));
        assertThat(parsed.educationLevelCode()).isEqualTo(2);
        assertThat(parsed.educationLevel()).isEqualTo("Bachelor");
        assertThat(parsed.skills()).containsExactly(
                "AWS", "Java", "Kubernetes", "Microservices", "Redis", "Spring Boot", "System Design");
        assertThat(parsed.confidence().foundFields()).isEqualTo(6);
    }

    @Test
    void parses03OverlappingJobsWithoutDoubleCounting() throws Exception {
        ParsedResume parsed = resumeParser.parse(loadFixture("03_overlapping_jobs.txt"), "03_overlapping_jobs.txt");

        assertThat(parsed.name()).isEqualTo("Vikram Mehta");
        assertThat(parsed.email()).isEqualTo("vikram.mehta@dev.io");
        assertThat(parsed.phone()).isEqualTo("+91-9988776655");
        assertThat(parsed.years()).isEqualByComparingTo(new BigDecimal("2.7"));
        assertThat(parsed.educationLevelCode()).isEqualTo(2);
        assertThat(parsed.educationLevel()).isEqualTo("Bachelor");
        assertThat(parsed.skills()).containsExactly("Docker", "FastAPI", "PostgreSQL", "Python");
        assertThat(parsed.confidence().foundFields()).isEqualTo(6);
    }

    @Test
    void parses04NoExperienceHeadingAndFallbackNameFromFilename() throws Exception {
        ParsedResume parsed = resumeParser.parse(loadFixture("04_no_experience_heading.txt"), "ananya_iyer.pdf");

        assertThat(parsed.name()).isEqualTo("Ananya Iyer");
        assertThat(parsed.email()).isEqualTo("ananya.iyer@example.org");
        assertThat(parsed.phone()).isEqualTo("+91 91234 56789");
        assertThat(parsed.years()).isEqualByComparingTo(new BigDecimal("2.6"));
        assertThat(parsed.educationLevelCode()).isEqualTo(2);
        assertThat(parsed.educationLevel()).isEqualTo("Bachelor");
        assertThat(parsed.skills()).containsExactly("GraphQL", "Node.js", "React", "TypeScript");
        assertThat(parsed.confidence().foundFields()).isEqualTo(6);
    }

    @Test
    void parses05PolyglotCppCsharpJavaJsCaseSensitiveGoAndRust() throws Exception {
        ParsedResume parsed = resumeParser.parse(
                loadFixture("05_polyglot_c_cpp_csharp_java_js.txt"),
                "05_polyglot_c_cpp_csharp_java_js.txt");

        assertThat(parsed.name()).isEqualTo("Arjun Verma");
        assertThat(parsed.email()).isEqualTo("arjun.verma@systems.dev");
        assertThat(parsed.phone()).isEqualTo("9811223344");
        assertThat(parsed.years()).isEqualByComparingTo(new BigDecimal("2.0"));
        assertThat(parsed.educationLevelCode()).isEqualTo(1);
        assertThat(parsed.educationLevel()).isEqualTo("Diploma");
        // Must contain C++, C#, JavaScript, Java, Rust, Spring Boot; must NOT contain C, Go, or Spring Framework
        assertThat(parsed.skills()).containsExactly(
                "C#", "C++", "Java", "JavaScript", "Microservices", "Rust", "Spring Boot");
        assertThat(parsed.confidence().foundFields()).isEqualTo(6);
    }

    @Test
    void parses06MastersDegreeAndPresentRange() throws Exception {
        ParsedResume parsed = resumeParser.parse(
                loadFixture("06_masters_present_range.txt"),
                "06_masters_present_range.txt");

        long expectedMonths = ChronoUnit.MONTHS.between(YearMonth.of(2022, 6), YearMonth.now().plusMonths(1));
        BigDecimal expectedYears = BigDecimal.valueOf(expectedMonths)
                .divide(BigDecimal.valueOf(12), 1, RoundingMode.HALF_UP);

        assertThat(parsed.name()).isEqualTo("Meera Krishnan");
        assertThat(parsed.email()).isEqualTo("meera.krishnan@ai-labs.com");
        assertThat(parsed.phone()).isEqualTo("+91 98450 12345");
        assertThat(parsed.years()).isEqualByComparingTo(expectedYears);
        assertThat(parsed.educationLevelCode()).isEqualTo(3);
        assertThat(parsed.educationLevel()).isEqualTo("Master");
        assertThat(parsed.skills()).containsExactly("Go", "Machine Learning", "PostgreSQL", "PyTorch", "Python");
        assertThat(parsed.confidence().foundFields()).isEqualTo(6);
    }

    @Test
    void fullPdfUploadFlowExtractsStructuredFieldsAndPersistsSkills() throws Exception {
        String token = registerAndLogin("phase3_" + UUID.randomUUID() + "@example.com", UserRole.CANDIDATE);
        byte[] pdfBytes = createPdf(
                "Kavya Menon",
                "kavya.menon@shortlist.dev | +91 98765 11223",
                "Experience",
                "Senior Backend Engineer, Acme (Jan 2020 - Dec 2024)",
                "Technical Skills",
                "Java, Spring Boot, PostgreSQL, Docker, C++, C#, JavaScript",
                "Education",
                "M.Tech Computer Science, IIIT Hyderabad (2018 - 2020)"
        );

        MockMultipartFile pdfFile = new MockMultipartFile(
                "file",
                "kavya_menon.pdf",
                MediaType.APPLICATION_PDF_VALUE,
                pdfBytes);

        MvcResult uploadResult = mockMvc.perform(multipart("/api/resumes")
                        .file(pdfFile)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andReturn();

        long resumeId = objectMapper.readTree(uploadResult.getResponse().getContentAsString()).get("id").asLong();

        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
            mockMvc.perform(get("/api/resumes")
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$[?(@.id == " + resumeId + ")].status").value("PARSED"))
                    .andExpect(jsonPath("$[?(@.id == " + resumeId + ")].candidateName").value("Kavya Menon"))
                    .andExpect(jsonPath("$[?(@.id == " + resumeId + ")].years").value(5.0));
        });

        Resume saved = resumeRepository.findByIdWithSkills(resumeId).orElseThrow();
        assertThat(saved.getStatus()).isEqualTo(ResumeStatus.PARSED);
        assertThat(saved.getResumeSkills())
                .extracting(rs -> rs.getSkill().getName())
                .containsExactlyInAnyOrder("C#", "C++", "Docker", "Java", "JavaScript", "PostgreSQL", "Spring Boot");
        assertThat(saved.getParsedJson()).containsEntry("name", "Kavya Menon");
        assertThat(saved.getParsedJson()).containsEntry("email", "kavya.menon@shortlist.dev");
        assertThat(saved.getParsedJson()).containsEntry("educationLevel", "Master");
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

    private static String loadFixture(String filename) throws IOException {
        ClassPathResource resource = new ClassPathResource("resumes/" + filename);
        return new String(resource.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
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
