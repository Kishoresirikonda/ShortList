package com.shortlist.parsing;

import java.util.Map;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

@Component
public class EducationExtractor {

    private static final Pattern PHD_PATTERN = Pattern.compile(
            "\\b(?:Ph\\.?\\s*D\\.?|Doctor(?:ate)?\\s+of\\s+Philosophy|Doctorate)\\b",
            Pattern.CASE_INSENSITIVE);

    private static final Pattern MASTER_PATTERN = Pattern.compile(
            "\\b(?:M\\.?\\s*Tech\\.?|M\\.?\\s*E\\.|M\\.?\\s*Sc\\.?|M\\.?\\s*C\\.?\\s*A\\.?|M\\.?\\s*B\\.?\\s*A\\.?|M\\.?\\s*S\\.|Master(?:'?s|\\s+of\\s+[A-Za-z]+))\\b",
            Pattern.CASE_INSENSITIVE);

    private static final Pattern MASTER_UPPERCASE_SHORT = Pattern.compile(
            "\\b(?:MS|ME|MA)\\b(?!\\s+(?:Office|Word|Excel|SQL|Azure|Windows|Access|PowerPoint|Teams))");

    private static final Pattern BACHELOR_PATTERN = Pattern.compile(
            "\\b(?:B\\.?\\s*Tech\\.?|B\\.?\\s*E\\.|B\\.?\\s*Sc\\.?|B\\.?\\s*C\\.?\\s*A\\.?|B\\.?\\s*A\\.|B\\.?\\s*Com\\.?|B\\.?\\s*S\\.|Bachelor(?:'?s|\\s+of\\s+[A-Za-z]+))\\b",
            Pattern.CASE_INSENSITIVE);

    private static final Pattern BACHELOR_UPPERCASE_SHORT = Pattern.compile("\\b(?:BE|BA|BS)\\b");

    private static final Pattern DIPLOMA_PATTERN = Pattern.compile(
            "\\b(?:Diploma|Polytechnic)\\b",
            Pattern.CASE_INSENSITIVE);

    public EducationInfo extract(Map<Section, String> sections, String fullText) {
        String educationSection = sections.getOrDefault(Section.EDUCATION, "");
        String searchText = !educationSection.isBlank()
                ? educationSection
                : (fullText == null ? "" : fullText);

        // Also check full text for explicit unambiguous degree titles when Education section lacked them
        String fallbackText = fullText == null ? "" : fullText;

        if (PHD_PATTERN.matcher(searchText).find() || PHD_PATTERN.matcher(fallbackText).find()) {
            return new EducationInfo(4, "PhD");
        }
        if (MASTER_PATTERN.matcher(searchText).find()
                || MASTER_PATTERN.matcher(fallbackText).find()
                || (!educationSection.isBlank() && MASTER_UPPERCASE_SHORT.matcher(educationSection).find())) {
            return new EducationInfo(3, "Master");
        }
        if (BACHELOR_PATTERN.matcher(searchText).find()
                || BACHELOR_PATTERN.matcher(fallbackText).find()
                || (!educationSection.isBlank() && BACHELOR_UPPERCASE_SHORT.matcher(educationSection).find())) {
            return new EducationInfo(2, "Bachelor");
        }
        if (DIPLOMA_PATTERN.matcher(searchText).find() || DIPLOMA_PATTERN.matcher(fallbackText).find()) {
            return new EducationInfo(1, "Diploma");
        }
        return new EducationInfo(0, null);
    }

    public record EducationInfo(int level, String label) {
    }
}
