package com.shortlist.job;

import com.shortlist.auth.User;
import com.shortlist.auth.UserRepository;
import com.shortlist.common.exceptions.ForbiddenException;
import com.shortlist.common.exceptions.ResourceNotFoundException;
import com.shortlist.job.JobDtos.JobRequest;
import com.shortlist.job.JobDtos.JobResponse;
import com.shortlist.skill.Skill;
import com.shortlist.skill.SkillService;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class JobService {

    private final JobRepository jobRepository;
    private final UserRepository userRepository;
    private final SkillService skillService;

    public JobService(JobRepository jobRepository, UserRepository userRepository, SkillService skillService) {
        this.jobRepository = jobRepository;
        this.userRepository = userRepository;
        this.skillService = skillService;
    }

    @Transactional(readOnly = true)
    public List<JobResponse> getAllJobs() {
        return jobRepository.findAllWithSkills().stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public JobResponse getJob(Long id) {
        Job job = jobRepository.findByIdWithSkills(id)
                .orElseThrow(() -> new ResourceNotFoundException("Job not found: " + id));
        return toResponse(job);
    }

    @Transactional
    public JobResponse createJob(Long recruiterId, JobRequest request) {
        User recruiter = userRepository.findById(recruiterId)
                .orElseThrow(() -> new ResourceNotFoundException("Recruiter not found"));

        int minEdu = request.minEducationLevel() != null ? request.minEducationLevel() : 0;
        Job job = new Job(recruiter, request.title().trim(), request.description().trim(),
                request.minExperienceYears(), minEdu);
        job = jobRepository.save(job);
        applySkills(job, request.requiredSkills(), request.preferredSkills());
        return toResponse(jobRepository.save(job));
    }

    @Transactional
    public JobResponse updateJob(Long id, Long recruiterId, JobRequest request) {
        Job job = jobRepository.findByIdWithSkills(id)
                .orElseThrow(() -> new ResourceNotFoundException("Job not found: " + id));
        verifyOwnership(job, recruiterId);

        Job updated = jobRepository.save(updateFields(job, request));
        return toResponse(updated);
    }

    @Transactional
    public void deleteJob(Long id, Long recruiterId) {
        Job job = jobRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Job not found: " + id));
        verifyOwnership(job, recruiterId);
        jobRepository.delete(job);
    }

    private Job updateFields(Job existing, JobRequest request) {
        int minEdu = request.minEducationLevel() != null ? request.minEducationLevel() : 0;
        existing.update(request.title().trim(), request.description().trim(), request.minExperienceYears(), minEdu);
        existing.getJobSkills().clear();
        // Flush removal of old composite-key rows before inserting new ones
        jobRepository.flush();
        applySkills(existing, request.requiredSkills(), request.preferredSkills());
        return existing;
    }

    private void applySkills(Job job, List<String> requiredNames, List<String> preferredNames) {
        List<Skill> required = skillService.resolveOrCreateAll(requiredNames);
        List<Skill> preferred = skillService.resolveOrCreateAll(preferredNames);

        Set<Long> addedSkillIds = new HashSet<>();
        for (Skill skill : required) {
            job.addSkill(new JobSkill(job, skill, true));
            addedSkillIds.add(skill.getId());
        }
        // Required takes precedence if a skill is listed in both required and preferred
        for (Skill skill : preferred) {
            if (addedSkillIds.add(skill.getId())) {
                job.addSkill(new JobSkill(job, skill, false));
            }
        }
    }

    private void verifyOwnership(Job job, Long recruiterId) {
        if (!job.getRecruiter().getId().equals(recruiterId)) {
            throw new ForbiddenException("You do not own this job posting");
        }
    }

    private JobResponse toResponse(Job job) {
        List<String> required = job.getJobSkills().stream()
                .filter(JobSkill::isRequired)
                .map(js -> js.getSkill().getName())
                .sorted(Comparator.naturalOrder())
                .toList();

        List<String> preferred = job.getJobSkills().stream()
                .filter(js -> !js.isRequired())
                .map(js -> js.getSkill().getName())
                .sorted(Comparator.naturalOrder())
                .toList();

        return new JobResponse(
                job.getId(),
                job.getTitle(),
                job.getDescription(),
                job.getMinExperienceYears(),
                job.getMinEducationLevel(),
                required,
                preferred
        );
    }
}
