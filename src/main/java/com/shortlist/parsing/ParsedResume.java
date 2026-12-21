package com.shortlist.parsing;

import java.math.BigDecimal;
import java.util.List;

public record ParsedResume(
        String name,
        String email,
        String phone,
        BigDecimal years,
        Integer educationLevelCode,
        String educationLevel,
        List<String> skills,
        Confidence confidence
) {

    public record Confidence(int foundFields, int ofFields) {
    }
}
