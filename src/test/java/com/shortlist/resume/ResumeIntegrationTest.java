package com.shortlist.resume;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shortlist.AbstractIntegrationTest;
import com.shortlist.auth.UserRole;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

class ResumeIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private ResumeRepository resumeRepository;

    @Test
    void validPdfUploadReturnsPendingThenParsedWithNormalizedText() throws Exception {
        String token = registerAndLogin("alice_" + UUID.randomUUID() + "@example.com", UserRole.CANDIDATE);
        byte[] pdfBytes = createPdfWithText("Jane   Doe\nSenior   Java   Developer");

        MockMultipartFile file = new MockMultipartFile(
                "file",
                "../../Jane_Doe_CV.pdf",
                MediaType.APPLICATION_PDF_VALUE,
                pdfBytes);

        MvcResult uploadResult = mockMvc.perform(multipart("/api/resumes")
                        .file(file)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andReturn();

        long resumeId = objectMapper.readTree(uploadResult.getResponse().getContentAsString())
                .get("id").asLong();

        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
            mockMvc.perform(get("/api/resumes/" + resumeId)
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.id").value(resumeId))
                    .andExpect(jsonPath("$.originalFilename").value("Jane_Doe_CV.pdf"))
                    .andExpect(jsonPath("$.status").value("PARSED"))
                    .andExpect(jsonPath("$.candidateName").value("Jane Doe"))
                    .andExpect(jsonPath("$.years").isEmpty())
                    .andExpect(jsonPath("$.skills[0]").value("Java"))
                    .andExpect(jsonPath("$.failureReason").isEmpty());
        });

        Resume stored = resumeRepository.findById(resumeId).orElseThrow();
        assertThat(stored.getRawText()).isEqualTo("Jane Doe\nSenior Java Developer");
        assertThat(stored.getParsedJson()).containsEntry("name", "Jane Doe");
        assertThat(stored.getParsedJson()).containsKey("confidence");
        // Stored filename must be a UUID filename inside tempStorageDir, never the client filename
        assertThat(stored.getFilePath()).doesNotContain("Jane_Doe_CV");
        assertThat(Files.exists(tempStorageDir.resolve(stored.getFilePath()))).isTrue();
    }

    @Test
    void validDocxUploadIsAcceptedAndParsed() throws Exception {
        String token = registerAndLogin("docx_" + UUID.randomUUID() + "@example.com", UserRole.CANDIDATE);
        byte[] docxBytes = createMinimalDocx("Alice Smith Spring Boot Engineer");

        MockMultipartFile file = new MockMultipartFile(
                "file",
                "Alice_Smith.docx",
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                docxBytes);

        MvcResult result = mockMvc.perform(multipart("/api/resumes")
                        .file(file)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andReturn();

        long resumeId = objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asLong();

        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
            Resume stored = resumeRepository.findById(resumeId).orElseThrow();
            assertThat(stored.getStatus()).isEqualTo(ResumeStatus.PARSED);
            assertThat(stored.getRawText()).contains("Alice Smith Spring Boot Engineer");
        });
    }

    @Test
    void blankPdfTransitionsToFailedWithReason() throws Exception {
        String token = registerAndLogin("scanned_" + UUID.randomUUID() + "@example.com", UserRole.CANDIDATE);
        byte[] emptyPdf = createEmptyPdf();

        MockMultipartFile file = new MockMultipartFile(
                "file",
                "scanned.pdf",
                MediaType.APPLICATION_PDF_VALUE,
                emptyPdf);

        MvcResult result = mockMvc.perform(multipart("/api/resumes")
                        .file(file)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isAccepted())
                .andReturn();

        long resumeId = objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asLong();

        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
            mockMvc.perform(get("/api/resumes/" + resumeId)
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("FAILED"))
                    .andExpect(jsonPath("$.failureReason").isNotEmpty());
        });
    }

    @Test
    void fakePdfExeRenamedToPdfIsRejectedWith415() throws Exception {
        String token = registerAndLogin("attacker_" + UUID.randomUUID() + "@example.com", UserRole.CANDIDATE);
        // PE/MZ executable header disguised as a PDF
        byte[] exeBytes = new byte[128];
        exeBytes[0] = 'M';
        exeBytes[1] = 'Z';
        exeBytes[2] = (byte) 0x90;
        exeBytes[3] = 0x00;

        MockMultipartFile fakePdf = new MockMultipartFile(
                "file",
                "malware.pdf",
                MediaType.APPLICATION_PDF_VALUE,
                exeBytes);

        mockMvc.perform(multipart("/api/resumes")
                        .file(fakePdf)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.message").isNotEmpty());
    }

    @Test
    void fileOver5MbIsRejectedWithCleanJsonError() throws Exception {
        String token = registerAndLogin("bigfile_" + UUID.randomUUID() + "@example.com", UserRole.CANDIDATE);
        byte[] oversized = new byte[(5 * 1024 * 1024) + 1];
        oversized[0] = '%';
        oversized[1] = 'P';
        oversized[2] = 'D';
        oversized[3] = 'F';

        MockMultipartFile largeFile = new MockMultipartFile(
                "file",
                "large.pdf",
                MediaType.APPLICATION_PDF_VALUE,
                oversized);

        mockMvc.perform(multipart("/api/resumes")
                        .file(largeFile)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isPayloadTooLarge())
                .andExpect(jsonPath("$.message").value("Uploaded file exceeds the 5 MB limit"));
    }

    @Test
    void unauthenticatedRequestsGet401() throws Exception {
        MockMultipartFile file = new MockMultipartFile(
                "file", "cv.pdf", MediaType.APPLICATION_PDF_VALUE, createPdfWithText("Hello"));

        mockMvc.perform(multipart("/api/resumes").file(file))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/resumes"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/resumes/1"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(delete("/api/resumes/1"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void candidateCannotSeeAnotherCandidatesResumeButRecruiterCanAndDeleteRemovesDiskAndDb() throws Exception {
        String candidateAToken = registerAndLogin("candA_" + UUID.randomUUID() + "@example.com", UserRole.CANDIDATE);
        String candidateBToken = registerAndLogin("candB_" + UUID.randomUUID() + "@example.com", UserRole.CANDIDATE);
        String recruiterToken = registerAndLogin("recruiter_" + UUID.randomUUID() + "@example.com", UserRole.RECRUITER);

        MockMultipartFile fileA = new MockMultipartFile(
                "file", "candidateA.pdf", MediaType.APPLICATION_PDF_VALUE, createPdfWithText("Candidate A Resume"));

        MvcResult uploadA = mockMvc.perform(multipart("/api/resumes")
                        .file(fileA)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + candidateAToken))
                .andExpect(status().isAccepted())
                .andReturn();
        long resumeAId = objectMapper.readTree(uploadA.getResponse().getContentAsString()).get("id").asLong();

        await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                assertThat(resumeRepository.findById(resumeAId).orElseThrow().getStatus())
                        .isEqualTo(ResumeStatus.PARSED));

        // Candidate B cannot see Candidate A's resume in GET /api/resumes or GET /api/resumes/{id}
        MvcResult listB = mockMvc.perform(get("/api/resumes")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + candidateBToken))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode listBJson = objectMapper.readTree(listB.getResponse().getContentAsString());
        assertThat(listBJson).noneMatch(node -> node.get("id").asLong() == resumeAId);

        mockMvc.perform(get("/api/resumes/" + resumeAId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + candidateBToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(delete("/api/resumes/" + resumeAId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + candidateBToken))
                .andExpect(status().isForbidden());

        // Recruiter sees all resumes and can view Candidate A's resume
        MvcResult listRecruiter = mockMvc.perform(get("/api/resumes")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + recruiterToken))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode recruiterJson = objectMapper.readTree(listRecruiter.getResponse().getContentAsString());
        assertThat(recruiterJson).anyMatch(node -> node.get("id").asLong() == resumeAId);

        mockMvc.perform(get("/api/resumes/" + resumeAId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + recruiterToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(resumeAId));

        // Delete removes both DB row and file from disk
        Path storedFile = tempStorageDir.resolve(resumeRepository.findById(resumeAId).orElseThrow().getFilePath());
        assertThat(Files.exists(storedFile)).isTrue();

        mockMvc.perform(delete("/api/resumes/" + resumeAId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + candidateAToken))
                .andExpect(status().isNoContent());

        assertThat(resumeRepository.findById(resumeAId)).isEmpty();
        assertThat(Files.exists(storedFile)).isFalse();
    }

    private String registerAndLogin(String email, UserRole role) throws Exception {
        String password = "Password123!";
        String registerBody = objectMapper.writeValueAsString(Map.of(
                "email", email,
                "password", password,
                "role", role.name()));

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerBody))
                .andExpect(status().isOk());

        String loginBody = objectMapper.writeValueAsString(Map.of(
                "email", email,
                "password", password));

        MvcResult loginResult = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginBody))
                .andExpect(status().isOk())
                .andReturn();

        return objectMapper.readTree(loginResult.getResponse().getContentAsString()).get("token").asText();
    }

    private static byte[] createPdfWithText(String text) throws IOException {
        try (PDDocument doc = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            PDPage page = new PDPage();
            doc.addPage(page);
            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                cs.beginText();
                cs.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                cs.newLineAtOffset(50, 700);
                String[] lines = text.split("\\n");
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

    private static byte[] createEmptyPdf() throws IOException {
        try (PDDocument doc = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            doc.addPage(new PDPage());
            doc.save(out);
            return out.toByteArray();
        }
    }

    private static byte[] createMinimalDocx(String text) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(out)) {
            zip.putNextEntry(new ZipEntry("[Content_Types].xml"));
            zip.write("""
                    <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                    <Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
                      <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
                      <Default Extension="xml" ContentType="application/xml"/>
                      <Override PartName="/word/document.xml"
                        ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
                    </Types>
                    """.getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();

            zip.putNextEntry(new ZipEntry("_rels/.rels"));
            zip.write("""
                    <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                    <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                      <Relationship Id="rId1"
                        Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument"
                        Target="word/document.xml"/>
                    </Relationships>
                    """.getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();

            zip.putNextEntry(new ZipEntry("word/document.xml"));
            String docXml = """
                    <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                    <w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
                      <w:body>
                        <w:p><w:r><w:t>%s</w:t></w:r></w:p>
                      </w:body>
                    </w:document>
                    """.formatted(text);
            zip.write(docXml.getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        }
        return out.toByteArray();
    }
}
