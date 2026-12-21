package com.shortlist.parsing;

import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Component;

@Component
public class SectionSplitter {

    private static final Map<String, Section> HEADING_ALIASES = Map.ofEntries(
            Map.entry("summary", Section.SUMMARY),
            Map.entry("professional summary", Section.SUMMARY),
            Map.entry("career summary", Section.SUMMARY),
            Map.entry("profile", Section.SUMMARY),
            Map.entry("objective", Section.SUMMARY),
            Map.entry("career objective", Section.SUMMARY),
            Map.entry("about", Section.SUMMARY),
            Map.entry("about me", Section.SUMMARY),

            Map.entry("experience", Section.EXPERIENCE),
            Map.entry("work experience", Section.EXPERIENCE),
            Map.entry("professional experience", Section.EXPERIENCE),
            Map.entry("employment", Section.EXPERIENCE),
            Map.entry("employment history", Section.EXPERIENCE),
            Map.entry("work history", Section.EXPERIENCE),
            Map.entry("career history", Section.EXPERIENCE),

            Map.entry("education", Section.EDUCATION),
            Map.entry("educational background", Section.EDUCATION),
            Map.entry("academic background", Section.EDUCATION),
            Map.entry("academic qualifications", Section.EDUCATION),
            Map.entry("qualifications", Section.EDUCATION),

            Map.entry("skills", Section.SKILLS),
            Map.entry("technical skills", Section.SKILLS),
            Map.entry("core skills", Section.SKILLS),
            Map.entry("key skills", Section.SKILLS),
            Map.entry("skills & technologies", Section.SKILLS),
            Map.entry("skills and technologies", Section.SKILLS),
            Map.entry("technologies", Section.SKILLS),
            Map.entry("tech stack", Section.SKILLS),

            Map.entry("projects", Section.PROJECTS),
            Map.entry("key projects", Section.PROJECTS),
            Map.entry("academic projects", Section.PROJECTS),
            Map.entry("personal projects", Section.PROJECTS),

            Map.entry("certifications", Section.CERTIFICATIONS),
            Map.entry("certificates", Section.CERTIFICATIONS),
            Map.entry("licenses & certifications", Section.CERTIFICATIONS),
            Map.entry("licenses and certifications", Section.CERTIFICATIONS),
            Map.entry("certifications & awards", Section.CERTIFICATIONS)
    );

    public Map<Section, String> split(String normalizedText) {
        Map<Section, StringBuilder> builders = new EnumMap<>(Section.class);
        if (normalizedText == null || normalizedText.isBlank()) {
            return Map.of();
        }

        Section current = Section.HEADER;
        for (String line : normalizedText.split("\n", -1)) {
            Optional<Section> heading = detectHeading(line);
            if (heading.isPresent()) {
                current = heading.get();
                continue;
            }
            builders.computeIfAbsent(current, k -> new StringBuilder())
                    .append(line)
                    .append('\n');
        }

        Map<Section, String> result = new EnumMap<>(Section.class);
        builders.forEach((section, sb) -> {
            String trimmed = sb.toString().trim();
            if (!trimmed.isEmpty()) {
                result.put(section, trimmed);
            }
        });
        return result;
    }

    public boolean isHeading(String line) {
        return detectHeading(line).isPresent();
    }

    public Optional<Section> detectHeading(String line) {
        if (line == null) {
            return Optional.empty();
        }
        String cleaned = line.trim()
                .replaceAll("^[#*\\-=\\s]+", "")
                .replaceAll("[:*\\-=\\s]+$", "")
                .replaceAll("\\s+", " ")
                .toLowerCase(Locale.ROOT);
        if (cleaned.isEmpty() || cleaned.length() > 40) {
            return Optional.empty();
        }
        return Optional.ofNullable(HEADING_ALIASES.get(cleaned));
    }
}
