package com.shortlist.resume;

import com.shortlist.parsing.ParsedResume;
import com.shortlist.parsing.ResumeParser;
import com.shortlist.skill.Skill;
import com.shortlist.skill.SkillRepository;
import com.shortlist.storage.FileStorage;
import java.io.IOException;
import java.io.InputStream;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.apache.tika.exception.TikaException;
import org.apache.tika.exception.WriteLimitReachedException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.xml.sax.SAXException;

@Service
public class ResumeParsingService {

    private static final Logger log = LoggerFactory.getLogger(ResumeParsingService.class);

    private final ResumeRepository resumeRepository;
    private final SkillRepository skillRepository;
    private final FileStorage fileStorage;
    private final ResumeTextExtractor textExtractor;
    private final ResumeParser resumeParser;
    private final TransactionTemplate transactionTemplate;

    public ResumeParsingService(
            ResumeRepository resumeRepository,
            SkillRepository skillRepository,
            FileStorage fileStorage,
            ResumeTextExtractor textExtractor,
            ResumeParser resumeParser,
            TransactionTemplate transactionTemplate) {
        this.resumeRepository = resumeRepository;
        this.skillRepository = skillRepository;
        this.fileStorage = fileStorage;
        this.textExtractor = textExtractor;
        this.resumeParser = resumeParser;
        this.transactionTemplate = transactionTemplate;
    }

    public void parseResume(Long resumeId) {
        ResumeTarget target = resumeRepository.findById(resumeId)
                .map(r -> new ResumeTarget(r.getFilePath(), r.getOriginalFilename(), r.getStatus()))
                .orElse(null);

        if (target == null) {
            return;
        }
        // Idempotent guard: already parsed resumes are skipped on duplicate delivery
        if (target.status() == ResumeStatus.PARSED) {
            log.debug("Skipping already PARSED resumeId={}", resumeId);
            return;
        }

        try (InputStream stream = fileStorage.open(target.filePath())) {
            String normalizedText = textExtractor.extractNormalizedText(stream);
            if (normalizedText.isBlank()) {
                throw new ResumeParsingException(
                        "No extractable text found in document (it may be a scanned image or empty file)");
            }
            ParsedResume parsed = resumeParser.parse(normalizedText, target.originalFilename());
            markParsed(resumeId, normalizedText, parsed);
        } catch (WriteLimitReachedException ex) {
            log.warn("Resume text write limit reached for resumeId={}", resumeId);
            throw new ResumeParsingException("Resume text exceeds the maximum allowed character limit", ex);
        } catch (TikaException | SAXException | IOException ex) {
            log.warn("Resume text extraction failed for resumeId={} ({})", resumeId, ex.getClass().getSimpleName());
            throw new ResumeParsingException("Could not extract text from the uploaded document", ex);
        }
    }

    public void markFailed(Long resumeId, String reason) {
        transactionTemplate.executeWithoutResult(status ->
                resumeRepository.findById(resumeId).ifPresent(resume -> {
                    if (resume.getStatus() == ResumeStatus.PARSED) {
                        return;
                    }
                    resume.markFailed(reason);
                    resumeRepository.save(resume);
                }));
    }

    private void markParsed(Long resumeId, String normalizedText, ParsedResume parsed) {
        Map<String, Object> parsedJson = toParsedJsonMap(parsed);
        transactionTemplate.executeWithoutResult(status ->
                resumeRepository.findByIdWithSkills(resumeId).ifPresent(resume -> {
                    if (resume.getStatus() == ResumeStatus.PARSED) {
                        return;
                    }
                    if (!resume.getResumeSkills().isEmpty()) {
                        resume.getResumeSkills().clear();
                        resumeRepository.flush();
                    }
                    if (parsed.skills() != null && !parsed.skills().isEmpty()) {
                        List<Skill> matchedSkills = skillRepository.findByNameIn(parsed.skills());
                        for (Skill skill : matchedSkills) {
                            resume.getResumeSkills().add(new ResumeSkill(resume, skill));
                        }
                    }
                    resume.markParsed(normalizedText, parsedJson);
                    resumeRepository.save(resume);
                }));
    }

    private static Map<String, Object> toParsedJsonMap(ParsedResume parsed) {
        Map<String, Object> json = new LinkedHashMap<>();
        json.put("name", parsed.name());
        json.put("email", parsed.email());
        json.put("phone", parsed.phone());
        json.put("years", parsed.years());
        json.put("educationLevel", parsed.educationLevel());
        json.put("skills", parsed.skills() != null ? parsed.skills() : List.of());
        json.put("confidence", Map.of(
                "foundFields", parsed.confidence().foundFields(),
                "ofFields", parsed.confidence().ofFields()));
        return json;
    }

    private record ResumeTarget(String filePath, String originalFilename, ResumeStatus status) {
    }
}
