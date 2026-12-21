package com.shortlist.resume;

import java.math.BigDecimal;
import java.util.List;

public final class ResumeDtos {

    private ResumeDtos() {
    }

    public record ResumeUploadResponse(
            Long id,
            ResumeStatus status
    ) {
    }

    public record ResumeResponse(
            Long id,
            String originalFilename,
            ResumeStatus status,
            String candidateName,
            BigDecimal years,
            List<String> skills,
            String failureReason
    ) {
    }
}
