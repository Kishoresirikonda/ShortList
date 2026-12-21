package com.shortlist.parsing;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

@Component
public class ExperienceExtractor {

    private static final String MONTH_REGEX =
            "(?:Jan(?:uary)?|Feb(?:ruary)?|Mar(?:ch)?|Apr(?:il)?|May|Jun(?:e)?|Jul(?:y)?|Aug(?:ust)?|Sep(?:t|tember)?|Oct(?:ober)?|Nov(?:ember)?|Dec(?:ember)?)\\.?";
    private static final String PRESENT_REGEX = "(?:Present|Current|Now)";
    private static final String YEAR_REGEX = "(?:19\\d{2}|20\\d{2})";

    private static final Pattern MONTH_YEAR_RANGE = Pattern.compile(
            "\\b(" + MONTH_REGEX + ")\\s*,?\\s*(" + YEAR_REGEX + ")\\s*(?:-|to)\\s*(?:("
                    + MONTH_REGEX + ")\\s*,?\\s*(" + YEAR_REGEX + ")|(" + PRESENT_REGEX + "))\\b",
            Pattern.CASE_INSENSITIVE);

    private static final Pattern SLASH_MONTH_YEAR_RANGE = Pattern.compile(
            "\\b(0?[1-9]|1[0-2])/(" + YEAR_REGEX + ")\\s*(?:-|to)\\s*(?:(0?[1-9]|1[0-2])/("
                    + YEAR_REGEX + ")|(" + PRESENT_REGEX + "))\\b",
            Pattern.CASE_INSENSITIVE);

    private static final Pattern ISO_MONTH_YEAR_RANGE = Pattern.compile(
            "\\b(" + YEAR_REGEX + ")-(0?[1-9]|1[0-2])\\s*(?:-|to)\\s*(?:(" + YEAR_REGEX
                    + ")-(0?[1-9]|1[0-2])|(" + PRESENT_REGEX + "))\\b",
            Pattern.CASE_INSENSITIVE);

    private static final Pattern YEAR_ONLY_RANGE = Pattern.compile(
            "\\b(" + YEAR_REGEX + ")\\s*(?:-|to)\\s*(?:(" + YEAR_REGEX + ")|(" + PRESENT_REGEX + "))\\b",
            Pattern.CASE_INSENSITIVE);

    private static final Map<String, Integer> MONTHS = Map.ofEntries(
            Map.entry("jan", 1), Map.entry("january", 1),
            Map.entry("feb", 2), Map.entry("february", 2),
            Map.entry("mar", 3), Map.entry("march", 3),
            Map.entry("apr", 4), Map.entry("april", 4),
            Map.entry("may", 5),
            Map.entry("jun", 6), Map.entry("june", 6),
            Map.entry("jul", 7), Map.entry("july", 7),
            Map.entry("aug", 8), Map.entry("august", 8),
            Map.entry("sep", 9), Map.entry("sept", 9), Map.entry("september", 9),
            Map.entry("oct", 10), Map.entry("october", 10),
            Map.entry("nov", 11), Map.entry("november", 11),
            Map.entry("dec", 12), Map.entry("december", 12)
    );

    private final Clock clock;

    @Autowired
    public ExperienceExtractor() {
        this(Clock.systemDefaultZone());
    }

    ExperienceExtractor(Clock clock) {
        this.clock = clock;
    }

    public BigDecimal extractYears(Map<Section, String> sections, String fullText) {
        String targetText = selectTargetText(sections, fullText);
        if (targetText.isBlank()) {
            return null;
        }

        YearMonth currentMonth = YearMonth.now(clock);
        List<int[]> occupiedSpans = new ArrayList<>();
        List<MonthRange> ranges = new ArrayList<>();

        extractMonthYearRanges(targetText, currentMonth, occupiedSpans, ranges);
        extractSlashRanges(targetText, currentMonth, occupiedSpans, ranges);
        extractIsoRanges(targetText, currentMonth, occupiedSpans, ranges);
        extractYearOnlyRanges(targetText, currentMonth, occupiedSpans, ranges);

        if (ranges.isEmpty()) {
            return null;
        }

        List<MonthRange> merged = mergeRanges(ranges);
        long totalMonths = 0;
        for (MonthRange range : merged) {
            totalMonths += ChronoUnit.MONTHS.between(range.start(), range.endExclusive());
        }
        if (totalMonths <= 0) {
            return null;
        }

        return BigDecimal.valueOf(totalMonths)
                .divide(BigDecimal.valueOf(12), 1, RoundingMode.HALF_UP);
    }

    private String selectTargetText(Map<Section, String> sections, String fullText) {
        if (sections != null && !sections.isEmpty()) {
            String experience = sections.get(Section.EXPERIENCE);
            if (experience != null && !experience.isBlank()) {
                return experience;
            }
            // Fallback: use all sections except Education so academic years aren't counted
            StringBuilder sb = new StringBuilder();
            for (Map.Entry<Section, String> entry : sections.entrySet()) {
                if (entry.getKey() != Section.EDUCATION && entry.getValue() != null) {
                    sb.append(entry.getValue()).append('\n');
                }
            }
            return sb.toString();
        }
        return fullText == null ? "" : fullText;
    }

    private void extractMonthYearRanges(
            String text, YearMonth currentMonth, List<int[]> occupied, List<MonthRange> out) {
        Matcher m = MONTH_YEAR_RANGE.matcher(text);
        while (m.find()) {
            if (overlapsSpan(m.start(), m.end(), occupied)) {
                continue;
            }
            YearMonth start = parseMonthYear(m.group(1), m.group(2));
            YearMonth endExclusive = m.group(5) != null
                    ? currentMonth.plusMonths(1)
                    : parseMonthYear(m.group(3), m.group(4)).plusMonths(1);
            addIfValid(start, endExclusive, currentMonth, m.start(), m.end(), occupied, out);
        }
    }

    private void extractSlashRanges(
            String text, YearMonth currentMonth, List<int[]> occupied, List<MonthRange> out) {
        Matcher m = SLASH_MONTH_YEAR_RANGE.matcher(text);
        while (m.find()) {
            if (overlapsSpan(m.start(), m.end(), occupied)) {
                continue;
            }
            YearMonth start = YearMonth.of(Integer.parseInt(m.group(2)), Integer.parseInt(m.group(1)));
            YearMonth endExclusive = m.group(5) != null
                    ? currentMonth.plusMonths(1)
                    : YearMonth.of(Integer.parseInt(m.group(4)), Integer.parseInt(m.group(3))).plusMonths(1);
            addIfValid(start, endExclusive, currentMonth, m.start(), m.end(), occupied, out);
        }
    }

    private void extractIsoRanges(
            String text, YearMonth currentMonth, List<int[]> occupied, List<MonthRange> out) {
        Matcher m = ISO_MONTH_YEAR_RANGE.matcher(text);
        while (m.find()) {
            if (overlapsSpan(m.start(), m.end(), occupied)) {
                continue;
            }
            YearMonth start = YearMonth.of(Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)));
            YearMonth endExclusive = m.group(5) != null
                    ? currentMonth.plusMonths(1)
                    : YearMonth.of(Integer.parseInt(m.group(3)), Integer.parseInt(m.group(4))).plusMonths(1);
            addIfValid(start, endExclusive, currentMonth, m.start(), m.end(), occupied, out);
        }
    }

    private void extractYearOnlyRanges(
            String text, YearMonth currentMonth, List<int[]> occupied, List<MonthRange> out) {
        Matcher m = YEAR_ONLY_RANGE.matcher(text);
        while (m.find()) {
            if (overlapsSpan(m.start(), m.end(), occupied)) {
                continue;
            }
            int startYear = Integer.parseInt(m.group(1));
            YearMonth start = YearMonth.of(startYear, 1);
            YearMonth endExclusive;
            if (m.group(3) != null) {
                endExclusive = currentMonth.plusMonths(1);
            } else {
                int endYear = Integer.parseInt(m.group(2));
                endExclusive = startYear == endYear
                        ? YearMonth.of(endYear + 1, 1)
                        : YearMonth.of(endYear, 1);
            }
            addIfValid(start, endExclusive, currentMonth, m.start(), m.end(), occupied, out);
        }
    }

    private static void addIfValid(
            YearMonth start,
            YearMonth endExclusive,
            YearMonth currentMonth,
            int spanStart,
            int spanEnd,
            List<int[]> occupied,
            List<MonthRange> out) {
        if (start == null || endExclusive == null) {
            return;
        }
        if (start.getYear() < 1970 || start.getYear() > currentMonth.getYear() + 1) {
            return;
        }
        if (!endExclusive.isAfter(start)) {
            return;
        }
        occupied.add(new int[]{spanStart, spanEnd});
        out.add(new MonthRange(start, endExclusive));
    }

    private static YearMonth parseMonthYear(String monthToken, String yearToken) {
        String key = monthToken.replace(".", "").toLowerCase(Locale.ROOT);
        Integer month = MONTHS.get(key);
        if (month == null) {
            return null;
        }
        return YearMonth.of(Integer.parseInt(yearToken), month);
    }

    private static boolean overlapsSpan(int start, int end, List<int[]> occupied) {
        for (int[] span : occupied) {
            if (start < span[1] && end > span[0]) {
                return true;
            }
        }
        return false;
    }

    private static List<MonthRange> mergeRanges(List<MonthRange> ranges) {
        List<MonthRange> sorted = new ArrayList<>(ranges);
        sorted.sort(Comparator.comparing(MonthRange::start).thenComparing(MonthRange::endExclusive));

        List<MonthRange> merged = new ArrayList<>();
        MonthRange current = sorted.get(0);
        for (int i = 1; i < sorted.size(); i++) {
            MonthRange next = sorted.get(i);
            if (!next.start().isAfter(current.endExclusive())) {
                YearMonth maxEnd = next.endExclusive().isAfter(current.endExclusive())
                        ? next.endExclusive()
                        : current.endExclusive();
                current = new MonthRange(current.start(), maxEnd);
            } else {
                merged.add(current);
                current = next;
            }
        }
        merged.add(current);
        return merged;
    }

    private record MonthRange(YearMonth start, YearMonth endExclusive) {
    }
}
