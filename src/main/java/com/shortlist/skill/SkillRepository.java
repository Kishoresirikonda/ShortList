package com.shortlist.skill;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface SkillRepository extends JpaRepository<Skill, Long> {

    Optional<Skill> findByNameIgnoreCase(String name);

    List<Skill> findByNameIn(Collection<String> names);

    @Query("SELECT DISTINCT s FROM Skill s LEFT JOIN FETCH s.aliases")
    List<Skill> findAllWithAliases();
}
