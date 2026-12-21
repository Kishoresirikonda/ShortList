package com.shortlist.resume;

import com.shortlist.auth.UserPrincipal;
import com.shortlist.resume.ResumeDtos.ResumeResponse;
import com.shortlist.resume.ResumeDtos.ResumeUploadResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/resumes")
@Validated
@Tag(name = "Resumes", description = "Resume upload, listing, retrieval, and deletion")
public class ResumeController {

    private final ResumeService resumeService;

    public ResumeController(ResumeService resumeService) {
        this.resumeService = resumeService;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "Upload a resume (PDF, DOCX, or DOC; max 5 MB)")
    public ResponseEntity<ResumeUploadResponse> upload(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam("file") @NotNull MultipartFile file) {
        return ResponseEntity.accepted().body(resumeService.upload(principal.getId(), file));
    }

    @GetMapping
    @Operation(summary = "List resumes (all for recruiter, own for candidate)")
    public ResponseEntity<List<ResumeResponse>> listResumes(@AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(resumeService.listResumes(principal));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get a resume by ID")
    public ResponseEntity<ResumeResponse> getResume(
            @PathVariable Long id,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(resumeService.getResume(id, principal));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Delete a resume by ID (owner or recruiter)")
    public ResponseEntity<Void> deleteResume(
            @PathVariable Long id,
            @AuthenticationPrincipal UserPrincipal principal) {
        resumeService.deleteResume(id, principal);
        return ResponseEntity.noContent().build();
    }
}
