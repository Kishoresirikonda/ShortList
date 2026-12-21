package com.shortlist.matching;

import com.shortlist.matching.SkillScoringSupport.SkillScoreResult;
import java.util.Collection;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

@Component
public class PreferredSkillsScorer {

    private final double weight;

    @Autowired
    public PreferredSkillsScorer(ScoringProperties properties) {
        this(properties.getPreferredSkills());
    }

    public PreferredSkillsScorer(double weight) {
        this.weight = weight;
    }

    public SkillScoreResult score(Collection<String> preferredSkills, Collection<String> candidateSkills) {
        return SkillScoringSupport.scoreSkills(preferredSkills, candidateSkills, weight);
    }
}
