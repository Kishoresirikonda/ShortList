package com.shortlist.parsing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.shortlist.common.exceptions.UnsupportedMediaTypeException;
import com.shortlist.parsing.ContactExtractor.ContactInfo;
import com.shortlist.parsing.EducationExtractor.EducationInfo;
import com.shortlist.resume.ResumeTextExtractor;
import com.shortlist.skill.Skill;
import com.shortlist.skill.SkillRepository;
import com.shortlist.skill.SkillsChangedEvent;
import com.shortlist.storage.LocalFileStorage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ResumeParserUnitTest {

    private final TextNormalizer normalizer = new TextNormalizer();
    private final SectionSplitter splitter = new SectionSplitter();
    private final ContactExtractor contactExtractor = new ContactExtractor(splitter);
    private final EducationExtractor educationExtractor = new EducationExtractor();

    @Test
    void textNormalizerCollapsesWhitespaceFixesHyphensAndNormalizesBulletsAndDashes() {
        String raw = "  •  Built micro-\n   services  –  Jan 2022 — Dec 2024\r\n\r\n\r\n  ◦  Java\t\tSpring   ";
        String normalized = normalizer.normalize(raw);

        assertThat(normalized).isEqualTo("- Built microservices - Jan 2022 - Dec 2024\n\n- Java Spring");
    }

    @Test
    void contactExtractorSupportsIndianPhonesAndFilenameFallback() {
        String text = """
                Curriculum Vitae
                dev.user@example.in
                +91 98765 43210

                Summary
                Java developer
                """;
        ContactInfo info = contactExtractor.extract(text, "rahul_sharma-cv.pdf");
        assertThat(info.name()).isEqualTo("Rahul Sharma Cv");
        assertThat(info.email()).isEqualTo("dev.user@example.in");
        assertThat(info.phone()).isEqualTo("+91 98765 43210");

        String tenDigitText = "Priya Patel\npriya@example.com\n9812345678\nSkills\nJava";
        ContactInfo tenDigit = contactExtractor.extract(tenDigitText, "ignored.pdf");
        assertThat(tenDigit.name()).isEqualTo("Priya Patel");
        assertThat(tenDigit.phone()).isEqualTo("9812345678");
    }

    @Test
    void experienceExtractorMergesOverlapsHandlesPresentAndIgnoresEducation() {
        Clock fixedClock = Clock.fixed(Instant.parse("2025-06-15T00:00:00Z"), ZoneOffset.UTC);
        ExperienceExtractor extractor = new ExperienceExtractor(fixedClock);

        // June 2022 to Present (June 2025) = 37 months = 3.1 years
        Map<Section, String> presentSections = Map.of(
                Section.EXPERIENCE, "ML Engineer, DeepScale\nJune 2022 to Present",
                Section.EDUCATION, "B.Tech (2016 - 2020)"
        );
        assertThat(extractor.extractYears(presentSections, "")).isEqualByComparingTo(new BigDecimal("3.1"));

        // Overlapping ranges: Jan 2022 - Aug 2022 + Jun 2022 - Aug 2024 + Jan 2023 - Dec 2023 => 32 months = 2.7 years
        Map<Section, String> overlapSections = Map.of(
                Section.EXPERIENCE, """
                        Backend Engineer, Alpha (Jun 2022 - Aug 2024)
                        Consultant, Beta (Jan 2023 - Dec 2023)
                        Intern, Gamma (Jan 2022 - Aug 2022)
                        """,
                Section.EDUCATION, "B.Tech (2018 - 2021)"
        );
        assertThat(extractor.extractYears(overlapSections, "")).isEqualByComparingTo(new BigDecimal("2.7"));

        // No Experience section: fallback ignores Education
        Map<Section, String> fresherSections = Map.of(
                Section.PROJECTS, "Built Todo App in Spring Boot",
                Section.EDUCATION, "B.Tech (2020 - 2024)"
        );
        assertThat(extractor.extractYears(fresherSections, "")).isNull();
    }

    @Test
    void educationExtractorReturnsHighestDegreeAndIgnoresMsSoftware() {
        EducationInfo msSqlOnly = educationExtractor.extract(
                Map.of(Section.SKILLS, "MS SQL Server, MS Office, MS Azure"),
                "MS SQL Server, MS Office, MS Azure");
        assertThat(msSqlOnly.level()).isZero();
        assertThat(msSqlOnly.label()).isNull();

        EducationInfo masters = educationExtractor.extract(
                Map.of(Section.EDUCATION, "M.Tech AI (2022)\nB.Tech CS (2020)"),
                "M.Tech AI (2022)\nB.Tech CS (2020)");
        assertThat(masters.level()).isEqualTo(3);
        assertThat(masters.label()).isEqualTo("Master");

        EducationInfo phd = educationExtractor.extract(
                Map.of(Section.EDUCATION, "Ph.D. in Distributed Systems\nM.Sc. CS"),
                "Ph.D. in Distributed Systems");
        assertThat(phd.level()).isEqualTo(4);
        assertThat(phd.label()).isEqualTo("PhD");
    }

    @Test
    void skillExtractorHandlesBoundariesCaseSensitivityContainmentAndCacheInvalidation() {
        SkillRepository repo = mock(SkillRepository.class);
        Skill c = skill("C", true);
        Skill cpp = skill("C++", false);
        Skill csharp = skill("C#", false);
        Skill java = skill("Java", false);
        Skill js = skill("JavaScript", false);
        Skill go = skill("Go", true);
        Skill rust = skill("Rust", true);
        Skill spring = skill("Spring Framework", false);
        Skill springBoot = skill("Spring Boot", false);

        when(repo.findAllWithAliases()).thenReturn(List.of(c, cpp, csharp, java, js, go, rust, spring, springBoot));

        SkillExtractor extractor = new SkillExtractor(repo);
        List<String> extracted = extractor.extract(
                "Used C++, C#, JavaScript, Spring Boot; ready to go with rust and c.");

        // "C" must NOT match inside C++ or C# or lowercase "c";
        // "Java" must NOT match inside JavaScript;
        // "go" and "rust" are lowercase so case-sensitive Go/Rust must NOT match.
        assertThat(extracted).containsExactly("C#", "C++", "JavaScript", "Spring Boot");

        // Second call uses cache (no extra DB query)
        extractor.extract("Java and C and Go and Rust");
        verify(repo, times(1)).findAllWithAliases();

        // SkillsChangedEvent invalidates cache so next call reloads from repository
        extractor.onSkillsChanged(new SkillsChangedEvent());
        extractor.extract("Java");
        verify(repo, times(2)).findAllWithAliases();
    }

    @Test
    void localFileStorageUsesUuidAndBlocksPathTraversal(@TempDir Path tempDir) throws IOException {
        LocalFileStorage storage = new LocalFileStorage(tempDir.toString());
        String key = storage.store("hello".getBytes(), ".pdf");

        assertThat(key).endsWith(".pdf");
        assertThat(Files.exists(tempDir.resolve(key))).isTrue();
        assertThatThrownBy(() -> storage.open("../outside.txt"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> storage.delete("../outside.txt"))
                .isInstanceOf(IllegalArgumentException.class);

        storage.delete(key);
        assertThat(Files.exists(tempDir.resolve(key))).isFalse();
    }

    @Test
    void resumeTextExtractorRejectsFakePdfAndExtractsRealPdf() throws Exception {
        ResumeTextExtractor extractor = new ResumeTextExtractor(normalizer, 1_000_000);

        byte[] exeBytes = new byte[]{'M', 'Z', (byte) 0x90, 0x00, 0x03, 0x00};
        assertThatThrownBy(() -> extractor.detectAllowedExtension(exeBytes))
                .isInstanceOf(UnsupportedMediaTypeException.class);

        byte[] pdfBytes;
        try (PDDocument doc = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            PDPage page = new PDPage();
            doc.addPage(page);
            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                cs.beginText();
                cs.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                cs.newLineAtOffset(50, 700);
                cs.showText("Hello   ShortList");
                cs.endText();
            }
            doc.save(out);
            pdfBytes = out.toByteArray();
        }

        assertThat(extractor.detectAllowedExtension(pdfBytes)).isEqualTo(".pdf");
        String extracted = extractor.extractNormalizedText(new ByteArrayInputStream(pdfBytes));
        assertThat(extracted).isEqualTo("Hello ShortList");
    }

    @Test
    void sectionSplitterSplitsHeaderAndStandardHeadingsCaseInsensitively() {
        String text = """
                Jane Doe
                jane@example.com

                WORK EXPERIENCE:
                Engineer at Acme

                Technical Skills
                Java, PostgreSQL

                EDUCATION
                B.Tech CS
                """;
        Map<Section, String> sections = splitter.split(text);
        assertThat(sections.get(Section.HEADER)).isEqualTo("Jane Doe\njane@example.com");
        assertThat(sections.get(Section.EXPERIENCE)).isEqualTo("Engineer at Acme");
        assertThat(sections.get(Section.SKILLS)).isEqualTo("Java, PostgreSQL");
        assertThat(sections.get(Section.EDUCATION)).isEqualTo("B.Tech CS");
    }

    private static Skill skill(String name, boolean caseSensitive) {
        Skill s = new Skill(name, "Test");
        ReflectionTestUtils.setField(s, "caseSensitive", caseSensitive);
        return s;
    }
}
