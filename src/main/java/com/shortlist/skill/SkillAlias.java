package com.shortlist.skill;

import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MapsId;
import jakarta.persistence.Table;

@Entity
@Table(name = "skill_aliases")
public class SkillAlias {

    @EmbeddedId
    private SkillAliasId id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @MapsId("skillId")
    @JoinColumn(name = "skill_id")
    private Skill skill;

    protected SkillAlias() {
    }

    public SkillAlias(Skill skill, String alias) {
        this.skill = skill;
        this.id = new SkillAliasId(skill.getId(), alias);
    }

    public SkillAliasId getId() {
        return id;
    }

    public Skill getSkill() {
        return skill;
    }

    public String getAlias() {
        return id != null ? id.getAlias() : null;
    }
}
