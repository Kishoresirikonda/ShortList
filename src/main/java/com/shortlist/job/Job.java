package com.shortlist.job;

import com.shortlist.auth.User;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.HashSet;
import java.util.Set;

@Entity
@Table(name = "jobs")
public class Job {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "recruiter_id", nullable = false)
    private User recruiter;

    @Column(nullable = false)
    private String title;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String description;

    @Column(name = "min_experience_years", nullable = false, precision = 4, scale = 1)
    private BigDecimal minExperienceYears = BigDecimal.ZERO;

    @Column(name = "min_education_level", nullable = false)
    private int minEducationLevel = 0;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @OneToMany(mappedBy = "job", cascade = CascadeType.ALL, orphanRemoval = true)
    private Set<JobSkill> jobSkills = new HashSet<>();

    protected Job() {
    }

    public Job(User recruiter, String title, String description, BigDecimal minExperienceYears) {
        this(recruiter, title, description, minExperienceYears, 0);
    }

    public Job(User recruiter, String title, String description, BigDecimal minExperienceYears, int minEducationLevel) {
        this.recruiter = recruiter;
        this.title = title;
        this.description = description;
        this.minExperienceYears = minExperienceYears != null ? minExperienceYears : BigDecimal.ZERO;
        this.minEducationLevel = minEducationLevel;
    }

    @PrePersist
    void onCreate() {
        if (this.createdAt == null) {
            this.createdAt = Instant.now();
        }
    }

    public void update(String newTitle, String newDescription, BigDecimal newMinExperience) {
        update(newTitle, newDescription, newMinExperience, 0);
    }

    public void update(String newTitle, String newDescription, BigDecimal newMinExperience, int newMinEducationLevel) {
        this.title = newTitle;
        this.description = newDescription;
        this.minExperienceYears = newMinExperience != null ? newMinExperience : BigDecimal.ZERO;
        this.minEducationLevel = newMinEducationLevel;
    }

    public void addSkill(JobSkill jobSkill) {
        jobSkills.add(jobSkill);
    }

    public Long getId() {
        return id;
    }

    public User getRecruiter() {
        return recruiter;
    }

    public String getTitle() {
        return title;
    }

    public String getDescription() {
        return description;
    }

    public BigDecimal getMinExperienceYears() {
        return minExperienceYears;
    }

    public int getMinEducationLevel() {
        return minEducationLevel;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Set<JobSkill> getJobSkills() {
        return jobSkills;
    }
}
