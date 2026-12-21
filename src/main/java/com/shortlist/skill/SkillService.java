package com.shortlist.skill;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SkillService {

    private static final String DEFAULT_CUSTOM_CATEGORY = "Custom";

    private final SkillRepository skillRepository;
    private final SkillAliasRepository skillAliasRepository;
    private final ApplicationEventPublisher eventPublisher;

    public SkillService(
            SkillRepository skillRepository,
            SkillAliasRepository skillAliasRepository,
            ApplicationEventPublisher eventPublisher) {
        this.skillRepository = skillRepository;
        this.skillAliasRepository = skillAliasRepository;
        this.eventPublisher = eventPublisher;
    }

    @Transactional
    public List<Skill> resolveOrCreateAll(List<String> rawNames) {
        if (rawNames == null || rawNames.isEmpty()) {
            return List.of();
        }
        Map<Long, Skill> uniqueSkills = new LinkedHashMap<>();
        for (String rawName : rawNames) {
            if (rawName == null || rawName.isBlank()) {
                continue;
            }
            Skill skill = resolveOrCreate(rawName.trim());
            uniqueSkills.put(skill.getId(), skill);
        }
        return new ArrayList<>(uniqueSkills.values());
    }

    @Transactional
    public Skill resolveOrCreate(String trimmedName) {
        return skillRepository.findByNameIgnoreCase(trimmedName)
                .or(() -> skillAliasRepository.findByAliasIgnoreCase(trimmedName).map(SkillAlias::getSkill))
                .orElseGet(() -> createSafely(trimmedName));
    }

    private Skill createSafely(String name) {
        try {
            Skill saved = skillRepository.save(new Skill(name, DEFAULT_CUSTOM_CATEGORY));
            eventPublisher.publishEvent(new SkillsChangedEvent());
            return saved;
        } catch (DataIntegrityViolationException ex) {
            // Handle concurrent insert of the same skill name
            return skillRepository.findByNameIgnoreCase(name).orElseThrow(() -> ex);
        }
    }
}
