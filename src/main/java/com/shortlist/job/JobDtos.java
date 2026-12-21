package com.shortlist.job;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;

public final class JobDtos {

    private JobDtos() {
    }

    public record JobRequest(
            @NotBlank @Size(max = 255) String title,
            @NotBlank String description,
            @NotNull @DecimalMin("0.0") BigDecimal minExperienceYears,
            @Min(0) @Max(4) Integer minEducationLevel,
            List<String> requiredSkills,
            List<String> preferredSkills
    ) {
    }

    public record JobResponse(
            Long id,
            String title,
            String description,
            BigDecimal minExperienceYears,
            int minEducationLevel,
            List<String> requiredSkills,
            List<String> preferredSkills
    ) {
    }
}
