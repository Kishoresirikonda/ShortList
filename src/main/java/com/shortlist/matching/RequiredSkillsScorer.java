package com.shortlist.matching;

import com.shortlist.matching.SkillScoringSupport.SkillScoreResult;
import java.util.Collection;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

@Component
public class RequiredSkillsScorer {

    private final double weight;

    @Autowired
    public RequiredSkillsScorer(ScoringProperties properties) {
        this(properties.getRequiredSkills());
    }

    public RequiredSkillsScorer(double weight) {
        this.weight = weight;
    }

    public SkillScoreResult score(Collection<String> requiredSkills, Collection<String> candidateSkills) {
        return SkillScoringSupport.scoreSkills(requiredSkills, candidateSkills, weight);
    }
}
