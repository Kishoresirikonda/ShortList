package com.shortlist.matching;

import java.math.BigDecimal;
import java.util.List;

public final class MatchingDtos {

    private MatchingDtos() {
    }

    public record MatchResponse(int processed) {
    }

    public record RankingResponse(
            Long resumeId,
            String candidateName,
            BigDecimal totalScore,
            ScoreBreakdown breakdown
    ) {
    }

    public record ScoreBreakdown(
            SkillBreakdown requiredSkills,
            SkillBreakdown preferredSkills,
            ExperienceBreakdown experience,
            ScoreOnlyBreakdown education,
            ScoreOnlyBreakdown textSimilarity
    ) {
    }

    public record SkillBreakdown(
            BigDecimal score,
            List<String> matched,
            List<String> missing
    ) {
    }

    public record ExperienceBreakdown(
            BigDecimal score,
            BigDecimal candidateYears,
            BigDecimal required
    ) {
    }

    public record ScoreOnlyBreakdown(
            BigDecimal score
    ) {
    }
}
