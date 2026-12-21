package com.shortlist.resume;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shortlist.auth.User;
import com.shortlist.auth.UserPrincipal;
import com.shortlist.auth.UserRepository;
import com.shortlist.auth.UserRole;
import com.shortlist.common.exceptions.BadRequestException;
import com.shortlist.common.exceptions.ForbiddenException;
import com.shortlist.common.exceptions.ResourceNotFoundException;
import com.shortlist.matching.MatchResultRepository;
import com.shortlist.outbox.OutboxEvent;
import com.shortlist.outbox.OutboxEventRepository;
import com.shortlist.resume.ResumeDtos.ResumeResponse;
import com.shortlist.resume.ResumeDtos.ResumeUploadResponse;
import com.shortlist.storage.FileStorage;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartFile;

@Service
public class ResumeService {

    private static final Logger log = LoggerFactory.getLogger(ResumeService.class);
    private static final int MAX_ORIGINAL_FILENAME_LENGTH = 255;

    private final ResumeRepository resumeRepository;
    private final MatchResultRepository matchResultRepository;
    private final OutboxEventRepository outboxEventRepository;
    private final UserRepository userRepository;
    private final FileStorage fileStorage;
    private final ResumeTextExtractor textExtractor;
    private final ObjectMapper objectMapper;
    private final String resumeUploadedTopic;
    private final long maxFileSizeBytes;

    public ResumeService(
            ResumeRepository resumeRepository,
            MatchResultRepository matchResultRepository,
            OutboxEventRepository outboxEventRepository,
            UserRepository userRepository,
            FileStorage fileStorage,
            ResumeTextExtractor textExtractor,
            ObjectMapper objectMapper,
            @Value("${shortlist.kafka.topic:resume.uploaded}") String resumeUploadedTopic,
            @Value("${shortlist.storage.max-file-size-bytes:5242880}") long maxFileSizeBytes) {
        this.resumeRepository = resumeRepository;
        this.matchResultRepository = matchResultRepository;
        this.outboxEventRepository = outboxEventRepository;
        this.userRepository = userRepository;
        this.fileStorage = fileStorage;
        this.textExtractor = textExtractor;
        this.objectMapper = objectMapper;
        this.resumeUploadedTopic = resumeUploadedTopic;
        this.maxFileSizeBytes = maxFileSizeBytes;
    }

    @Transactional
    public ResumeUploadResponse upload(Long candidateId, MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BadRequestException("Uploaded file must not be empty");
        }
        if (file.getSize() > maxFileSizeBytes) {
            throw new MaxUploadSizeExceededException(maxFileSizeBytes);
        }

        byte[] content = readBytes(file);
        if (content.length == 0) {
            throw new BadRequestException("Uploaded file must not be empty");
        }
        if (content.length > maxFileSizeBytes) {
            throw new MaxUploadSizeExceededException(maxFileSizeBytes);
        }

        String extension = textExtractor.detectAllowedExtension(content);
        String originalFilename = sanitizeOriginalFilename(file.getOriginalFilename(), extension);

        User candidate = userRepository.findById(candidateId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        String storedPath = fileStorage.store(content, extension);
        Resume saved;
        try {
            Resume resume = new Resume(candidate, originalFilename, storedPath);
            saved = resumeRepository.save(resume);
            String payload = serializeUploadedEvent(saved.getId());
            outboxEventRepository.save(
                    new OutboxEvent(resumeUploadedTopic, String.valueOf(saved.getId()), payload));
        } catch (RuntimeException ex) {
            deleteQuietly(storedPath);
            throw ex;
        }

        log.info("Accepted resume upload resumeId={} status={}", saved.getId(), saved.getStatus());
        return new ResumeUploadResponse(saved.getId(), saved.getStatus());
    }

    @Transactional(readOnly = true)
    public List<ResumeResponse> listResumes(UserPrincipal principal) {
        List<Resume> resumes = principal.getRole() == UserRole.RECRUITER
                ? resumeRepository.findAllWithSkills()
                : resumeRepository.findAllByCandidateIdWithSkills(principal.getId());

        return resumes.stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public ResumeResponse getResume(Long id, UserPrincipal principal) {
        Resume resume = resumeRepository.findByIdWithSkills(id)
                .orElseThrow(() -> new ResourceNotFoundException("Resume not found: " + id));
        verifyAccess(resume, principal);
        return toResponse(resume);
    }

    @Transactional
    public void deleteResume(Long id, UserPrincipal principal) {
        Resume resume = resumeRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Resume not found: " + id));
        verifyAccess(resume, principal);

        String storedPath = resume.getFilePath();
        matchResultRepository.deleteByResumeId(id);
        resumeRepository.delete(resume);
        resumeRepository.flush();

        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    deleteQuietly(storedPath);
                }
            });
        } else {
            deleteQuietly(storedPath);
        }
        log.info("Deleted resumeId={}", id);
    }

    private void verifyAccess(Resume resume, UserPrincipal principal) {
        if (principal.getRole() != UserRole.RECRUITER
                && !resume.getCandidate().getId().equals(principal.getId())) {
            throw new ForbiddenException("You do not have access to this resume");
        }
    }

    private ResumeResponse toResponse(Resume resume) {
        List<String> skills = resume.getResumeSkills().stream()
                .map(rs -> rs.getSkill().getName())
                .sorted(Comparator.naturalOrder())
                .toList();

        Map<String, Object> parsedJson = resume.getParsedJson();
        String candidateName = extractParsedName(parsedJson);
        if (candidateName == null) {
            candidateName = extractCandidateName(resume.getOriginalFilename());
        }
        BigDecimal years = extractParsedYears(parsedJson);

        return new ResumeResponse(
                resume.getId(),
                resume.getOriginalFilename(),
                resume.getStatus(),
                candidateName,
                years,
                skills,
                resume.getFailureReason()
        );
    }

    private static String extractParsedName(Map<String, Object> parsedJson) {
        if (parsedJson == null) {
            return null;
        }
        Object rawName = parsedJson.get("name");
        if (rawName instanceof String name && !name.isBlank()) {
            return name;
        }
        return null;
    }

    private static BigDecimal extractParsedYears(Map<String, Object> parsedJson) {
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

    private String serializeUploadedEvent(Long resumeId) {
        try {
            return objectMapper.writeValueAsString(new ResumeUploadedEvent(resumeId));
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to serialize resume upload event", ex);
        }
    }

    private byte[] readBytes(MultipartFile file) {
        try {
            return file.getBytes();
        } catch (IOException ex) {
            throw new BadRequestException("Could not read uploaded file");
        }
    }

    private void deleteQuietly(String storedPath) {
        try {
            fileStorage.delete(storedPath);
        } catch (IOException ex) {
            log.warn("Failed to remove stored file during cleanup ({})", ex.getClass().getSimpleName());
        }
    }

    private static String sanitizeOriginalFilename(String rawFilename, String fallbackExt) {
        if (rawFilename == null || rawFilename.isBlank()) {
            return "resume" + fallbackExt;
        }
        int lastForward = rawFilename.lastIndexOf('/');
        int lastBackward = rawFilename.lastIndexOf('\\');
        int cut = Math.max(lastForward, lastBackward);
        String nameOnly = (cut >= 0 ? rawFilename.substring(cut + 1) : rawFilename).trim();
        if (nameOnly.isEmpty()) {
            return "resume" + fallbackExt;
        }
        if (nameOnly.length() > MAX_ORIGINAL_FILENAME_LENGTH) {
            return nameOnly.substring(0, MAX_ORIGINAL_FILENAME_LENGTH);
        }
        return nameOnly;
    }

    private static String extractCandidateName(String originalFilename) {
        if (originalFilename == null || originalFilename.isBlank()) {
            return "";
        }
        int lastDot = originalFilename.lastIndexOf('.');
        if (lastDot > 0) {
            return originalFilename.substring(0, lastDot);
        }
        return originalFilename;
    }
}
