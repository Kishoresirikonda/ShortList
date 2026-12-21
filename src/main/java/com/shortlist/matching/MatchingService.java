package com.shortlist.matching;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shortlist.common.exceptions.ForbiddenException;
import com.shortlist.common.exceptions.ResourceNotFoundException;
import com.shortlist.job.Job;
import com.shortlist.job.JobRepository;
import com.shortlist.job.JobSkill;
import com.shortlist.matching.ExperienceScorer.ExperienceScoreResult;
import com.shortlist.matching.MatchingDtos.ExperienceBreakdown;
import com.shortlist.matching.MatchingDtos.MatchResponse;
import com.shortlist.matching.MatchingDtos.RankingResponse;
import com.shortlist.matching.MatchingDtos.ScoreBreakdown;
import com.shortlist.matching.MatchingDtos.ScoreOnlyBreakdown;
import com.shortlist.matching.MatchingDtos.SkillBreakdown;
import com.shortlist.matching.SkillScoringSupport.SkillScoreResult;
import com.shortlist.matching.TextSimilarityScorer.TfIdfCorpus;
import com.shortlist.resume.Resume;
import com.shortlist.resume.ResumeRepository;
import com.shortlist.resume.ResumeStatus;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MatchingService {

    private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() {};

    private final JobRepository jobRepository;
    private final ResumeRepository resumeRepository;
    private final MatchResultRepository matchResultRepository;
    private final RequiredSkillsScorer requiredSkillsScorer;
    private final PreferredSkillsScorer preferredSkillsScorer;
    private final ExperienceScorer experienceScorer;
    private final EducationScorer educationScorer;
    private final TextSimilarityScorer textSimilarityScorer;
    private final ObjectMapper objectMapper;

    public MatchingService(
            JobRepository jobRepository,
            ResumeRepository resumeRepository,
            MatchResultRepository matchResultRepository,
            RequiredSkillsScorer requiredSkillsScorer,
            PreferredSkillsScorer preferredSkillsScorer,
            ExperienceScorer experienceScorer,
            EducationScorer educationScorer,
            TextSimilarityScorer textSimilarityScorer,
            ObjectMapper objectMapper) {
        this.jobRepository = jobRepository;
        this.resumeRepository = resumeRepository;
        this.matchResultRepository = matchResultRepository;
        this.requiredSkillsScorer = requiredSkillsScorer;
        this.preferredSkillsScorer = preferredSkillsScorer;
        this.experienceScorer = experienceScorer;
        this.educationScorer = educationScorer;
        this.textSimilarityScorer = textSimilarityScorer;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public MatchResponse runMatching(Long jobId, Long recruiterId) {
        Job job = jobRepository.findByIdWithSkills(jobId)
                .orElseThrow(() -> new ResourceNotFoundException("Job not found: " + jobId));
        verifyOwnership(job, recruiterId);

        List<String> requiredSkills = job.getJobSkills().stream()
                .filter(JobSkill::isRequired)
                .map(js -> js.getSkill().getName())
                .sorted(Comparator.naturalOrder())
                .toList();

        List<String> preferredSkills = job.getJobSkills().stream()
                .filter(js -> !js.isRequired())
                .map(js -> js.getSkill().getName())
                .sorted(Comparator.naturalOrder())
                .toList();

        List<Resume> parsedResumes = resumeRepository.findAllByStatusWithSkills(ResumeStatus.PARSED);
        if (parsedResumes.isEmpty()) {
            return new MatchResponse(0);
        }

        String jobText = buildJobText(job, requiredSkills, preferredSkills);
        List<String> resumeTexts = parsedResumes.stream()
                .map(r -> r.getRawText() != null ? r.getRawText() : "")
                .toList();
        TfIdfCorpus corpus = textSimilarityScorer.buildCorpus(jobText, resumeTexts);

        Map<Long, MatchResult> existingByResumeId = new HashMap<>();
        for (MatchResult existing : matchResultRepository.findAllByJobId(jobId)) {
            existingByResumeId.put(existing.getResume().getId(), existing);
        }

        List<MatchResult> toSave = new ArrayList<>(parsedResumes.size());
        for (Resume resume : parsedResumes) {
            ScoreBreakdown breakdown = scoreResume(job, requiredSkills, preferredSkills, resume, corpus);
            BigDecimal totalScore = sumComponents(breakdown);
            Map<String, Object> breakdownJson = objectMapper.convertValue(breakdown, MAP_TYPE);

            MatchResult result = existingByResumeId.get(resume.getId());
            if (result != null) {
                result.updateScore(totalScore, breakdownJson);
            } else {
                result = new MatchResult(job, resume, totalScore, breakdownJson);
            }
            toSave.add(result);
        }

        matchResultRepository.saveAll(toSave);
        return new MatchResponse(toSave.size());
    }

    @Transactional(readOnly = true)
    public List<RankingResponse> getRankings(Long jobId, Long recruiterId) {
        Job job = jobRepository.findById(jobId)
                .orElseThrow(() -> new ResourceNotFoundException("Job not found: " + jobId));
        verifyOwnership(job, recruiterId);

        return matchResultRepository.findAllParsedByJobIdOrderByScoreDesc(jobId).stream()
                .map(this::toRankingResponse)
                .toList();
    }

    private ScoreBreakdown scoreResume(
            Job job,
            List<String> requiredSkills,
            List<String> preferredSkills,
            Resume resume,
            TfIdfCorpus corpus) {
        Set<String> candidateSkills = resume.getResumeSkills().stream()
                .map(rs -> rs.getSkill().getName())
                .collect(Collectors.toSet());

        SkillScoreResult reqResult = requiredSkillsScorer.score(requiredSkills, candidateSkills);
        SkillScoreResult prefResult = preferredSkillsScorer.score(preferredSkills, candidateSkills);

        BigDecimal candidateYears = extractCandidateYears(resume.getParsedJson());
        ExperienceScoreResult expResult = experienceScorer.score(candidateYears, job.getMinExperienceYears());

        int candidateEduLevel = extractEducationLevel(resume.getParsedJson());
        BigDecimal eduScore = educationScorer.score(candidateEduLevel, job.getMinEducationLevel());

        BigDecimal simScore = textSimilarityScorer.score(resume.getRawText(), corpus);

        return new ScoreBreakdown(
                new SkillBreakdown(reqResult.score(), reqResult.matched(), reqResult.missing()),
                new SkillBreakdown(prefResult.score(), prefResult.matched(), prefResult.missing()),
                new ExperienceBreakdown(expResult.score(), expResult.candidateYears(), expResult.required()),
                new ScoreOnlyBreakdown(eduScore),
                new ScoreOnlyBreakdown(simScore)
        );
    }

    private RankingResponse toRankingResponse(MatchResult mr) {
        Resume resume = mr.getResume();
        ScoreBreakdown breakdown = objectMapper.convertValue(mr.getBreakdownJson(), ScoreBreakdown.class);
        BigDecimal total = mr.getTotalScore() != null
                ? mr.getTotalScore().setScale(1, RoundingMode.HALF_UP)
                : BigDecimal.ZERO.setScale(1, RoundingMode.HALF_UP);

        return new RankingResponse(
                resume.getId(),
                resolveCandidateName(resume),
                total,
                breakdown
        );
    }

    private static BigDecimal sumComponents(ScoreBreakdown breakdown) {
        return breakdown.requiredSkills().score()
                .add(breakdown.preferredSkills().score())
                .add(breakdown.experience().score())
                .add(breakdown.education().score())
                .add(breakdown.textSimilarity().score())
                .setScale(1, RoundingMode.HALF_UP);
    }

    private static String buildJobText(Job job, List<String> requiredSkills, List<String> preferredSkills) {
        StringBuilder sb = new StringBuilder(job.getDescription());
        if (!requiredSkills.isEmpty()) {
            sb.append(' ').append(String.join(" ", requiredSkills));
        }
        if (!preferredSkills.isEmpty()) {
            sb.append(' ').append(String.join(" ", preferredSkills));
        }
        return sb.toString();
    }

    private static void verifyOwnership(Job job, Long recruiterId) {
        if (!job.getRecruiter().getId().equals(recruiterId)) {
            throw new ForbiddenException("You do not own this job posting");
        }
    }

    private static String resolveCandidateName(Resume resume) {
        Map<String, Object> parsedJson = resume.getParsedJson();
        if (parsedJson != null && parsedJson.get("name") instanceof String name && !name.isBlank()) {
            return name;
        }
        String originalFilename = resume.getOriginalFilename();
        if (originalFilename == null || originalFilename.isBlank()) {
            return "";
        }
        int lastDot = originalFilename.lastIndexOf('.');
        return lastDot > 0 ? originalFilename.substring(0, lastDot) : originalFilename;
    }

    private static BigDecimal extractCandidateYears(Map<String, Object> parsedJson) {
        if (parsedJson == null) {
            return null;
        }
        Object rawYears = parsedJson.get("years");
        if (rawYears instanceof BigDecimal bd) {
            return bd.setScale(1, RoundingMode.HALF_UP);
        }
        if (rawYears instanceof Number num) {
            return BigDecimal.valueOf(num.doubleValue()).setScale(1, RoundingMode.HALF_UP);
        }
        if (rawYears instanceof String s && !s.isBlank()) {
            return new BigDecimal(s).setScale(1, RoundingMode.HALF_UP);
        }
        return null;
    }

    private static int extractEducationLevel(Map<String, Object> parsedJson) {
        if (parsedJson == null) {
            return 0;
        }
        Object rawLevel = parsedJson.get("educationLevel");
        if (!(rawLevel instanceof String label)) {
            return 0;
        }
        return switch (label.trim().toLowerCase()) {
            case "phd" -> 4;
            case "master" -> 3;
            case "bachelor" -> 2;
            case "diploma" -> 1;
            default -> 0;
        };
    }
}
