package com.shortlist.matching;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMin;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.validation.annotation.Validated;

@Component
@Validated
@ConfigurationProperties(prefix = "shortlist.scoring")
public class ScoringProperties {

    @DecimalMin("0.0")
    private double requiredSkills = 45.0;

    @DecimalMin("0.0")
    private double preferredSkills = 15.0;

    @DecimalMin("0.0")
    private double experience = 20.0;

    @DecimalMin("0.0")
    private double education = 10.0;

    @DecimalMin("0.0")
    private double textSimilarity = 10.0;

    @AssertTrue(message = "shortlist.scoring weights must sum to 100")
    public boolean isWeightsSumValid() {
        double sum = requiredSkills + preferredSkills + experience + education + textSimilarity;
        return Math.abs(sum - 100.0) < 0.001;
    }

    public double getRequiredSkills() {
        return requiredSkills;
    }

    public void setRequiredSkills(double requiredSkills) {
        this.requiredSkills = requiredSkills;
    }

    public double getPreferredSkills() {
        return preferredSkills;
    }

    public void setPreferredSkills(double preferredSkills) {
        this.preferredSkills = preferredSkills;
    }

    public double getExperience() {
        return experience;
    }

    public void setExperience(double experience) {
        this.experience = experience;
    }

    public double getEducation() {
        return education;
    }

    public void setEducation(double education) {
        this.education = education;
    }

    public double getTextSimilarity() {
        return textSimilarity;
    }

    public void setTextSimilarity(double textSimilarity) {
        this.textSimilarity = textSimilarity;
    }
}
