package com.shortlist.parsing;

import com.shortlist.parsing.ContactExtractor.ContactInfo;
import com.shortlist.parsing.EducationExtractor.EducationInfo;
import com.shortlist.parsing.ParsedResume.Confidence;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

@Component
public class ResumeParser {

    private static final int TOTAL_FIELDS = 6;

    private final TextNormalizer textNormalizer;
    private final SectionSplitter sectionSplitter;
    private final ContactExtractor contactExtractor;
    private final SkillExtractor skillExtractor;
    private final ExperienceExtractor experienceExtractor;
    private final EducationExtractor educationExtractor;

    public ResumeParser(
            TextNormalizer textNormalizer,
            SectionSplitter sectionSplitter,
            ContactExtractor contactExtractor,
            SkillExtractor skillExtractor,
            ExperienceExtractor experienceExtractor,
            EducationExtractor educationExtractor) {
        this.textNormalizer = textNormalizer;
        this.sectionSplitter = sectionSplitter;
        this.contactExtractor = contactExtractor;
        this.skillExtractor = skillExtractor;
        this.experienceExtractor = experienceExtractor;
        this.educationExtractor = educationExtractor;
    }

    public ParsedResume parse(String rawText, String originalFilename) {
        String normalized = textNormalizer.normalize(rawText);
        Map<Section, String> sections = sectionSplitter.split(normalized);

        ContactInfo contact = contactExtractor.extract(normalized, originalFilename);
        List<String> skills = skillExtractor.extract(normalized);
        BigDecimal years = experienceExtractor.extractYears(sections, normalized);
        EducationInfo education = educationExtractor.extract(sections, normalized);

        int foundFields = countFoundFields(contact, years, education, skills);
        return new ParsedResume(
                contact.name(),
                contact.email(),
                contact.phone(),
                years,
                education.level(),
                education.label(),
                skills,
                new Confidence(foundFields, TOTAL_FIELDS));
    }

    private static int countFoundFields(
            ContactInfo contact,
            BigDecimal years,
            EducationInfo education,
            List<String> skills) {
        int count = 0;
        if (contact.name() != null && !contact.name().isBlank()) {
            count++;
        }
        if (contact.email() != null && !contact.email().isBlank()) {
            count++;
        }
        if (contact.phone() != null && !contact.phone().isBlank()) {
            count++;
        }
        if (years != null) {
            count++;
        }
        if (education.level() > 0 && education.label() != null) {
            count++;
        }
        if (skills != null && !skills.isEmpty()) {
            count++;
        }
        return count;
    }
}
