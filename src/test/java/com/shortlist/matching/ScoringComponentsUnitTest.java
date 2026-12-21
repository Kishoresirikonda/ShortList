package com.shortlist.matching;

import static org.assertj.core.api.Assertions.assertThat;

import com.shortlist.matching.ExperienceScorer.ExperienceScoreResult;
import com.shortlist.matching.SkillScoringSupport.SkillScoreResult;
import com.shortlist.matching.TextSimilarityScorer.TfIdfCorpus;
import java.math.BigDecimal;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ScoringComponentsUnitTest {

    private final RequiredSkillsScorer requiredScorer = new RequiredSkillsScorer(45.0);
    private final PreferredSkillsScorer preferredScorer = new PreferredSkillsScorer(15.0);
    private final ExperienceScorer experienceScorer = new ExperienceScorer(20.0);
    private final EducationScorer educationScorer = new EducationScorer(10.0);
    private final TextSimilarityScorer textScorer = new TextSimilarityScorer(10.0);

    @Test
    void requiredSkillsScorerCalculatesExactScoreMatchedAndMissing() {
        SkillScoreResult result = requiredScorer.score(
                List.of("Java", "Spring Boot", "SQL"),
                Set.of("Java", "SQL", "Docker"));

        assertThat(result.score()).isEqualByComparingTo("30.0");
        assertThat(result.matched()).containsExactly("Java", "SQL");
        assertThat(result.missing()).containsExactly("Spring Boot");

        SkillScoreResult noneRequired = requiredScorer.score(List.of(), Set.of("Java"));
        assertThat(noneRequired.score()).isEqualByComparingTo("45.0");
        assertThat(noneRequired.matched()).isEmpty();
        assertThat(noneRequired.missing()).isEmpty();
    }

    @Test
    void preferredSkillsScorerHandlesPartialAndNoPreferredSkills() {
        SkillScoreResult partial = preferredScorer.score(
                List.of("Docker", "Redis"),
                Set.of("Docker", "Java"));
        assertThat(partial.score()).isEqualByComparingTo("7.5");
        assertThat(partial.matched()).containsExactly("Docker");
        assertThat(partial.missing()).containsExactly("Redis");

        SkillScoreResult noPreferred = preferredScorer.score(List.of(), Set.of("Java"));
        assertThat(noPreferred.score()).isEqualByComparingTo("15.0");
    }

    @Test
    void experienceScorerHandlesFullZeroMinAndNullCandidateYears() {
        ExperienceScoreResult full = experienceScorer.score(new BigDecimal("2.5"), new BigDecimal("2.0"));
        assertThat(full.score()).isEqualByComparingTo("20.0");
        assertThat(full.candidateYears()).isEqualByComparingTo("2.5");
        assertThat(full.required()).isEqualByComparingTo("2.0");

        ExperienceScoreResult partial = experienceScorer.score(new BigDecimal("1.0"), new BigDecimal("4.0"));
        assertThat(partial.score()).isEqualByComparingTo("5.0");

        ExperienceScoreResult zeroRequired = experienceScorer.score(null, BigDecimal.ZERO);
        assertThat(zeroRequired.score()).isEqualByComparingTo("20.0");
        assertThat(zeroRequired.candidateYears()).isNull();

        ExperienceScoreResult nullCandidate = experienceScorer.score(null, new BigDecimal("2.0"));
        assertThat(nullCandidate.score()).isEqualByComparingTo("0.0");
        assertThat(nullCandidate.candidateYears()).isNull();
    }

    @Test
    void educationScorerHandlesLevelsAndZeroRequirement() {
        assertThat(educationScorer.score(3, 2)).isEqualByComparingTo("10.0");
        assertThat(educationScorer.score(2, 2)).isEqualByComparingTo("10.0");
        assertThat(educationScorer.score(2, 4)).isEqualByComparingTo("5.0");
        assertThat(educationScorer.score(0, 0)).isEqualByComparingTo("10.0");
        assertThat(educationScorer.score(0, 2)).isEqualByComparingTo("0.0");
    }

    @Test
    void textSimilarityScorerHandlesIdenticalEmptyAndDisjointTexts() {
        String jobText = "Senior Java backend engineer building Spring Boot microservices with PostgreSQL";
        String strongResume = "Senior Java backend engineer building Spring Boot microservices with PostgreSQL";
        String emptyResume = "";
        String disjointResume = "Graphic designer skilled in Photoshop Illustrator typography";

        TfIdfCorpus corpus = textScorer.buildCorpus(jobText, List.of(strongResume, emptyResume, disjointResume));

        assertThat(textScorer.score(strongResume, corpus)).isEqualByComparingTo("10.0");
        assertThat(textScorer.score(emptyResume, corpus)).isEqualByComparingTo("0.0");
        assertThat(textScorer.score(disjointResume, corpus)).isEqualByComparingTo("0.0");
    }

    @Test
    void identicalResumesReceiveIdenticalScores() {
        String resumeText = "Java Spring Boot PostgreSQL backend developer";
        TfIdfCorpus corpus = textScorer.buildCorpus("Java Spring Boot PostgreSQL", List.of(resumeText, resumeText));

        BigDecimal score1 = textScorer.score(resumeText, corpus);
        BigDecimal score2 = textScorer.score(resumeText, corpus);
        assertThat(score1).isEqualByComparingTo(score2);
    }

    @Test
    void scoringPropertiesValidatesWeightSumEquals100() {
        ScoringProperties valid = new ScoringProperties();
        assertThat(valid.isWeightsSumValid()).isTrue();

        ScoringProperties invalid = new ScoringProperties();
        invalid.setRequiredSkills(50.0);
        assertThat(invalid.isWeightsSumValid()).isFalse();
    }
}
