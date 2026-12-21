package com.shortlist.resume;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.io.Serializable;
import java.util.Objects;

@Embeddable
public class ResumeSkillId implements Serializable {

    @Column(name = "resume_id")
    private Long resumeId;

    @Column(name = "skill_id")
    private Long skillId;

    protected ResumeSkillId() {
    }

    public ResumeSkillId(Long resumeId, Long skillId) {
        this.resumeId = resumeId;
        this.skillId = skillId;
    }

    public Long getResumeId() {
        return resumeId;
    }

    public Long getSkillId() {
        return skillId;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof ResumeSkillId that)) return false;
        return Objects.equals(resumeId, that.resumeId) && Objects.equals(skillId, that.skillId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(resumeId, skillId);
    }
}
