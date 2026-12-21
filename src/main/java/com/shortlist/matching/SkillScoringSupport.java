package com.shortlist.matching;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

final class SkillScoringSupport {

    private SkillScoringSupport() {
    }

    static BigDecimal round1(double value) {
        return BigDecimal.valueOf(value).setScale(1, RoundingMode.HALF_UP);
    }

    static SkillScoreResult scoreSkills(
            Collection<String> targetSkills,
            Collection<String> candidateSkills,
            double weight) {
        if (targetSkills == null || targetSkills.isEmpty()) {
            return new SkillScoreResult(round1(weight), List.of(), List.of());
        }

        Set<String> candidateLower = candidateSkills == null
                ? Set.of()
                : candidateSkills.stream()
                        .filter(s -> s != null && !s.isBlank())
                        .map(s -> s.trim().toLowerCase(Locale.ROOT))
                        .collect(Collectors.toSet());

        List<String> matched = new ArrayList<>();
        List<String> missing = new ArrayList<>();
        for (String skill : targetSkills) {
            if (skill == null || skill.isBlank()) {
                continue;
            }
            if (candidateLower.contains(skill.trim().toLowerCase(Locale.ROOT))) {
                matched.add(skill);
            } else {
                missing.add(skill);
            }
        }

        int total = matched.size() + missing.size();
        if (total == 0) {
            return new SkillScoreResult(round1(weight), List.of(), List.of());
        }

        double raw = weight * matched.size() / (double) total;
        return new SkillScoreResult(round1(raw), List.copyOf(matched), List.copyOf(missing));
    }

    record SkillScoreResult(BigDecimal score, List<String> matched, List<String> missing) {
    }
}
