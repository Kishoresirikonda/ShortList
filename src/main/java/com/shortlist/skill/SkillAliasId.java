package com.shortlist.skill;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.io.Serializable;
import java.util.Objects;

@Embeddable
public class SkillAliasId implements Serializable {

    @Column(name = "skill_id")
    private Long skillId;

    @Column(name = "alias", length = 120)
    private String alias;

    protected SkillAliasId() {
    }

    public SkillAliasId(Long skillId, String alias) {
        this.skillId = skillId;
        this.alias = alias;
    }

    public Long getSkillId() {
        return skillId;
    }

    public String getAlias() {
        return alias;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof SkillAliasId that)) return false;
        return Objects.equals(skillId, that.skillId) && Objects.equals(alias, that.alias);
    }

    @Override
    public int hashCode() {
        return Objects.hash(skillId, alias);
    }
}
