package com.shortlist.matching;

import com.shortlist.job.Job;
import com.shortlist.resume.Resume;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(
        name = "match_results",
        uniqueConstraints = @UniqueConstraint(name = "uq_match_job_resume", columnNames = {"job_id", "resume_id"})
)
public class MatchResult {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "job_id", nullable = false)
    private Job job;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "resume_id", nullable = false)
    private Resume resume;

    @Column(name = "total_score", nullable = false, precision = 5, scale = 2)
    private BigDecimal totalScore;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "breakdown_json", nullable = false, columnDefinition = "jsonb")
    private Map<String, Object> breakdownJson;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected MatchResult() {
    }

    public MatchResult(Job job, Resume resume, BigDecimal totalScore, Map<String, Object> breakdownJson) {
        this.job = job;
        this.resume = resume;
        this.totalScore = totalScore;
        this.breakdownJson = breakdownJson;
    }

    @PrePersist
    void onCreate() {
        if (this.createdAt == null) {
            this.createdAt = Instant.now();
        }
    }

    public void updateScore(BigDecimal totalScore, Map<String, Object> breakdownJson) {
        this.totalScore = totalScore;
        this.breakdownJson = breakdownJson;
        this.createdAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public Job getJob() {
        return job;
    }

    public Resume getResume() {
        return resume;
    }

    public BigDecimal getTotalScore() {
        return totalScore;
    }

    public Map<String, Object> getBreakdownJson() {
        return breakdownJson;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
