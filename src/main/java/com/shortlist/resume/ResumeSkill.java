package com.shortlist.resume;

import com.shortlist.skill.Skill;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MapsId;
import jakarta.persistence.Table;

@Entity
@Table(name = "resume_skills")
public class ResumeSkill {

    @EmbeddedId
    private ResumeSkillId id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @MapsId("resumeId")
    @JoinColumn(name = "resume_id")
    private Resume resume;

    @ManyToOne(fetch = FetchType.EAGER, optional = false)
    @MapsId("skillId")
    @JoinColumn(name = "skill_id")
    private Skill skill;

    protected ResumeSkill() {
    }

    public ResumeSkill(Resume resume, Skill skill) {
        this.resume = resume;
        this.skill = skill;
        this.id = new ResumeSkillId(resume.getId(), skill.getId());
    }

    public ResumeSkillId getId() {
        return id;
    }

    public Resume getResume() {
        return resume;
    }

    public Skill getSkill() {
        return skill;
    }
}
