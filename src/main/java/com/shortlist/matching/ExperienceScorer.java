package com.shortlist.matching;

import java.math.BigDecimal;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

@Component
public class ExperienceScorer {

    private final double weight;

    @Autowired
    public ExperienceScorer(ScoringProperties properties) {
        this(properties.getExperience());
    }

    public ExperienceScorer(double weight) {
        this.weight = weight;
    }

    public ExperienceScoreResult score(BigDecimal candidateYears, BigDecimal requiredYears) {
        BigDecimal required = requiredYears != null ? requiredYears : BigDecimal.ZERO;
        double req = required.doubleValue();
        if (req <= 0.0) {
            return new ExperienceScoreResult(SkillScoringSupport.round1(weight), candidateYears, required);
        }

        double cand = candidateYears != null ? Math.max(0.0, candidateYears.doubleValue()) : 0.0;
        double ratio = Math.min(1.0, cand / Math.max(req, 0.01));
        return new ExperienceScoreResult(SkillScoringSupport.round1(weight * ratio), candidateYears, required);
    }

    public record ExperienceScoreResult(BigDecimal score, BigDecimal candidateYears, BigDecimal required) {
    }
}
