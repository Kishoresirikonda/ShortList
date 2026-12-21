package com.shortlist.parsing;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

@Component
public class ContactExtractor {

    private static final Pattern EMAIL_PATTERN =
            Pattern.compile("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}");

    private static final Pattern PHONE_PATTERN = Pattern.compile(
            "(?<!\\d)(?:(?:\\+91[\\s.-]?|0)?[6-9]\\d{4}[\\s.-]?\\d{5}|\\+\\d{1,3}[\\s.-]?(?:\\(\\d{2,4}\\)|\\d{2,4})[\\s.-]?\\d{3,5}[\\s.-]?\\d{4})(?!\\d)");

    private static final Pattern ALPHABETIC_WORD = Pattern.compile("\\p{L}+([.'-]\\p{L}+)*\\.?");

    private final SectionSplitter sectionSplitter;

    public ContactExtractor(SectionSplitter sectionSplitter) {
        this.sectionSplitter = sectionSplitter;
    }

    public ContactInfo extract(String normalizedText, String originalFilename) {
        String text = normalizedText == null ? "" : normalizedText;
        String email = extractEmail(text);
        String phone = extractPhone(text);
        String name = extractName(text);
        if (name == null) {
            name = prettifyFilename(originalFilename);
        }
        return new ContactInfo(name, email, phone);
    }

    private String extractEmail(String text) {
        Matcher matcher = EMAIL_PATTERN.matcher(text);
        return matcher.find() ? matcher.group() : null;
    }

    private String extractPhone(String text) {
        Matcher matcher = PHONE_PATTERN.matcher(text);
        while (matcher.find()) {
            String candidate = matcher.group().trim();
            String digitsOnly = candidate.replaceAll("\\D", "");
            if (digitsOnly.length() >= 10 && digitsOnly.length() <= 13) {
                return candidate;
            }
        }
        return null;
    }

    private String extractName(String text) {
        if (text.isBlank()) {
            return null;
        }
        String[] lines = text.split("\n");
        int checked = 0;
        for (String rawLine : lines) {
            String line = rawLine.trim();
            if (line.isEmpty()) {
                continue;
            }
            if (sectionSplitter.isHeading(line)) {
                // Stop once a real resume section begins so job titles aren't misread as names
                break;
            }
            checked++;
            if (checked > 5) {
                break;
            }
            if (isCandidateNameLine(line)) {
                return line;
            }
        }
        return null;
    }

    private boolean isCandidateNameLine(String line) {
        if (EMAIL_PATTERN.matcher(line).find() || PHONE_PATTERN.matcher(line).find()) {
            return false;
        }
        String lower = line.toLowerCase(Locale.ROOT);
        if (lower.contains("resume") || lower.contains("curriculum vitae")) {
            return false;
        }
        String[] tokens = line.split("\\s+");
        if (tokens.length < 2 || tokens.length > 4) {
            return false;
        }
        for (String token : tokens) {
            if (!ALPHABETIC_WORD.matcher(token).matches()) {
                return false;
            }
        }
        return true;
    }

    static String prettifyFilename(String originalFilename) {
        if (originalFilename == null || originalFilename.isBlank()) {
            return null;
        }
        int slash = Math.max(originalFilename.lastIndexOf('/'), originalFilename.lastIndexOf('\\'));
        String name = slash >= 0 ? originalFilename.substring(slash + 1) : originalFilename;
        int dot = name.lastIndexOf('.');
        if (dot > 0) {
            name = name.substring(0, dot);
        }
        String cleaned = name.replaceAll("[_.-]+", " ").replaceAll("\\s+", " ").trim();
        if (cleaned.isEmpty()) {
            return null;
        }
        String[] parts = cleaned.split(" ");
        StringBuilder sb = new StringBuilder();
        for (String part : parts) {
            if (!sb.isEmpty()) {
                sb.append(' ');
            }
            sb.append(Character.toUpperCase(part.charAt(0)));
            if (part.length() > 1) {
                sb.append(part.substring(1).toLowerCase(Locale.ROOT));
            }
        }
        return sb.toString();
    }

    public record ContactInfo(String name, String email, String phone) {
    }
}
