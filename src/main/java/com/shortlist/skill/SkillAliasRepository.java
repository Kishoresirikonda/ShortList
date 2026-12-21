package com.shortlist.skill;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SkillAliasRepository extends JpaRepository<SkillAlias, SkillAliasId> {

    @Query("SELECT sa FROM SkillAlias sa JOIN FETCH sa.skill WHERE LOWER(sa.id.alias) = LOWER(:alias)")
    Optional<SkillAlias> findByAliasIgnoreCase(@Param("alias") String alias);
}
