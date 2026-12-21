package com.shortlist.parsing;

import com.shortlist.skill.Skill;
import com.shortlist.skill.SkillAlias;
import com.shortlist.skill.SkillRepository;
import com.shortlist.skill.SkillsChangedEvent;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.ahocorasick.trie.Emit;
import org.ahocorasick.trie.Trie;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
public class SkillExtractor {

    private final SkillRepository skillRepository;
    private volatile TrieIndex cachedIndex;

    public SkillExtractor(SkillRepository skillRepository) {
        this.skillRepository = skillRepository;
    }

    public List<String> extract(String text) {
        if (text == null || text.isBlank()) {
            return List.of();
        }
        TrieIndex index = getOrBuildIndex();
        if (index.entries().isEmpty()) {
            return List.of();
        }

        List<MatchedHit> validHits = new ArrayList<>();
        for (Emit emit : index.trie().parseText(text)) {
            String keywordLower = emit.getKeyword().toLowerCase(Locale.ROOT);
            SkillEntry entry = index.entries().get(keywordLower);
            if (entry == null) {
                continue;
            }

            int start = emit.getStart();
            int end = emit.getEnd();

            if (!hasValidBoundaries(text, start, end, entry.pattern())) {
                continue;
            }
            if (entry.caseSensitive() && !text.substring(start, end + 1).equals(entry.pattern())) {
                continue;
            }

            validHits.add(new MatchedHit(start, end, entry.canonicalName()));
        }

        Set<String> canonicalSkills = new TreeSet<>();
        for (int i = 0; i < validHits.size(); i++) {
            MatchedHit candidate = validHits.get(i);
            boolean containedInLonger = false;
            for (int j = 0; j < validHits.size(); j++) {
                if (i == j) {
                    continue;
                }
                MatchedHit other = validHits.get(j);
                if (other.start() <= candidate.start()
                        && other.end() >= candidate.end()
                        && other.length() > candidate.length()) {
                    containedInLonger = true;
                    break;
                }
            }
            if (!containedInLonger) {
                canonicalSkills.add(candidate.canonicalName());
            }
        }
        return List.copyOf(canonicalSkills);
    }

    public void invalidateCache() {
        cachedIndex = null;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onSkillsChanged(SkillsChangedEvent event) {
        invalidateCache();
    }

    private TrieIndex getOrBuildIndex() {
        TrieIndex current = cachedIndex;
        if (current != null) {
            return current;
        }
        synchronized (this) {
            if (cachedIndex == null) {
                cachedIndex = buildIndex();
            }
            return cachedIndex;
        }
    }

    private TrieIndex buildIndex() {
        List<Skill> skills = skillRepository.findAllWithAliases();
        Trie.TrieBuilder builder = Trie.builder().ignoreCase();
        Map<String, SkillEntry> entries = new HashMap<>();

        for (Skill skill : skills) {
            String canonical = skill.getName();
            String key = canonical.toLowerCase(Locale.ROOT);
            builder.addKeyword(canonical);
            entries.put(key, new SkillEntry(canonical, canonical, skill.isCaseSensitive()));
        }

        for (Skill skill : skills) {
            String canonical = skill.getName();
            for (SkillAlias alias : skill.getAliases()) {
                String aliasText = alias.getAlias();
                if (aliasText == null || aliasText.isBlank()) {
                    continue;
                }
                String key = aliasText.toLowerCase(Locale.ROOT);
                if (!entries.containsKey(key)) {
                    builder.addKeyword(aliasText);
                    // Short/ambiguous aliases on case-sensitive skills respect exact case if same length as canonical
                    boolean aliasCaseSensitive = skill.isCaseSensitive() && aliasText.length() <= 2;
                    entries.put(key, new SkillEntry(canonical, aliasText, aliasCaseSensitive));
                }
            }
        }

        return new TrieIndex(builder.build(), Map.copyOf(entries));
    }

    private static boolean hasValidBoundaries(String text, int start, int end, String pattern) {
        if (start > 0 && Character.isLetterOrDigit(text.charAt(start - 1))) {
            return false;
        }
        if (end + 1 < text.length()) {
            char next = text.charAt(end + 1);
            if (Character.isLetterOrDigit(next)) {
                return false;
            }
            if (next == '+' || next == '#') {
                char last = pattern.charAt(pattern.length() - 1);
                return last == '+' || last == '#';
            }
        }
        return true;
    }

    private record SkillEntry(String canonicalName, String pattern, boolean caseSensitive) {
    }

    private record TrieIndex(Trie trie, Map<String, SkillEntry> entries) {
    }

    private record MatchedHit(int start, int end, String canonicalName) {
        int length() {
            return end - start + 1;
        }
    }
}
