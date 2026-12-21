package com.shortlist.parsing;

import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

@Component
public class TextNormalizer {

    private static final Pattern HYPHENATED_LINE_BREAK = Pattern.compile("([A-Za-z])-\\s*\\n\\s*([a-z])");
    private static final Pattern UNICODE_BULLETS = Pattern.compile("[\\u2022\\u2023\\u25E6\\u2043\\u2219\\u25AA\\u25AB\\u25CF\\u25CB]");
    private static final Pattern DASH_VARIANTS = Pattern.compile("[\\u2012\\u2013\\u2014\\u2015\\u2212]");
    private static final Pattern HORIZONTAL_WHITESPACE = Pattern.compile("[\\t\\x0B\\f\\p{Zs}]+");
    private static final Pattern SPACES_AROUND_NEWLINE = Pattern.compile(" *\\n *");
    private static final Pattern EXCESS_NEWLINES = Pattern.compile("\\n{3,}");

    public String normalize(String raw) {
        if (raw == null) {
            return "";
        }
        String text = raw
                .replace("\r\n", "\n")
                .replace('\r', '\n');

        text = UNICODE_BULLETS.matcher(text).replaceAll("- ");
        text = DASH_VARIANTS.matcher(text).replaceAll("-");
        text = HYPHENATED_LINE_BREAK.matcher(text).replaceAll("$1$2");
        text = HORIZONTAL_WHITESPACE.matcher(text).replaceAll(" ");
        text = SPACES_AROUND_NEWLINE.matcher(text).replaceAll("\n");
        text = EXCESS_NEWLINES.matcher(text).replaceAll("\n\n");
        return text.trim();
    }
}
