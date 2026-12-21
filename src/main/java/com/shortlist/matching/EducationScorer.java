package com.shortlist.matching;

import java.math.BigDecimal;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

@Component
public class EducationScorer {

    private final double weight;

    @Autowired
    public EducationScorer(ScoringProperties properties) {
        this(properties.getEducation());
    }

    public EducationScorer(double weight) {
        this.weight = weight;
    }

    public BigDecimal score(int candidateLevel, int requiredLevel) {
        if (requiredLevel <= 0 || candidateLevel >= requiredLevel) {
            return SkillScoringSupport.round1(weight);
        }
        int boundedCandidate = Math.max(0, candidateLevel);
        double raw = weight * boundedCandidate / (double) requiredLevel;
        return SkillScoringSupport.round1(raw);
    }
}
