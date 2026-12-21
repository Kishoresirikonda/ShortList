package com.shortlist.resume;

import com.shortlist.auth.User;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "resumes")
public class Resume {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "candidate_id", nullable = false)
    private User candidate;

    @Column(name = "original_filename", nullable = false)
    private String originalFilename;

    @Column(name = "file_path", nullable = false, length = 500)
    private String filePath;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ResumeStatus status = ResumeStatus.PENDING;

    @Column(name = "failure_reason", columnDefinition = "TEXT")
    private String failureReason;

    @Column(name = "raw_text", columnDefinition = "TEXT")
    private String rawText;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "parsed_json", columnDefinition = "jsonb")
    private Map<String, Object> parsedJson;

    @Column(name = "uploaded_at", nullable = false)
    private Instant uploadedAt;

    @OneToMany(mappedBy = "resume", cascade = CascadeType.ALL, orphanRemoval = true)
    private Set<ResumeSkill> resumeSkills = new HashSet<>();

    protected Resume() {
    }

    public Resume(User candidate, String originalFilename, String filePath) {
        this.candidate = candidate;
        this.originalFilename = originalFilename;
        this.filePath = filePath;
        this.status = ResumeStatus.PENDING;
    }

    @PrePersist
    void onCreate() {
        if (this.uploadedAt == null) {
            this.uploadedAt = Instant.now();
        }
    }

    public void markParsed(String rawText, Map<String, Object> parsedJson) {
        this.status = ResumeStatus.PARSED;
        this.failureReason = null;
        this.rawText = rawText;
        this.parsedJson = parsedJson;
    }

    public void markFailed(String reason) {
        this.status = ResumeStatus.FAILED;
        this.failureReason = reason;
    }

    public Long getId() {
        return id;
    }

    public User getCandidate() {
        return candidate;
    }

    public String getOriginalFilename() {
        return originalFilename;
    }

    public String getFilePath() {
        return filePath;
    }

    public ResumeStatus getStatus() {
        return status;
    }

    public String getFailureReason() {
        return failureReason;
    }

    public String getRawText() {
        return rawText;
    }

    public Map<String, Object> getParsedJson() {
        return parsedJson;
    }

    public Instant getUploadedAt() {
        return uploadedAt;
    }

    public Set<ResumeSkill> getResumeSkills() {
        return resumeSkills;
    }
}
