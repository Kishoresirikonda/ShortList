package com.shortlist.matching;

import com.shortlist.auth.UserPrincipal;
import com.shortlist.matching.MatchingDtos.MatchResponse;
import com.shortlist.matching.MatchingDtos.RankingResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/jobs")
@Tag(name = "Matching", description = "Candidate matching and rankings for jobs")
public class MatchingController {

    private final MatchingService matchingService;

    public MatchingController(MatchingService matchingService) {
        this.matchingService = matchingService;
    }

    @PostMapping("/{id}/match")
    @PreAuthorize("hasRole('RECRUITER')")
    @Operation(summary = "Score all PARSED resumes against a job (RECRUITER owner only)")
    public ResponseEntity<MatchResponse> runMatch(
            @PathVariable Long id,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(matchingService.runMatching(id, principal.getId()));
    }

    @GetMapping("/{id}/rankings")
    @PreAuthorize("hasRole('RECRUITER')")
    @Operation(summary = "Get ranked match results for a job (RECRUITER owner only)")
    public ResponseEntity<List<RankingResponse>> getRankings(
            @PathVariable Long id,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(matchingService.getRankings(id, principal.getId()));
    }
}
