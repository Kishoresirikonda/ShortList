package com.shortlist.common.config;

import com.shortlist.auth.User;
import com.shortlist.auth.UserRepository;
import com.shortlist.auth.UserRole;
import com.shortlist.job.JobDtos.JobRequest;
import com.shortlist.job.JobRepository;
import com.shortlist.job.JobService;
import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

@Component
@Profile("dev")
public class DevDataInitializer implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DevDataInitializer.class);

    private final UserRepository userRepository;
    private final JobRepository jobRepository;
    private final JobService jobService;
    private final PasswordEncoder passwordEncoder;
    private final String recruiterEmail;
    private final String recruiterPassword;
    private final String candidateEmail;
    private final String candidatePassword;

    public DevDataInitializer(
            UserRepository userRepository,
            JobRepository jobRepository,
            JobService jobService,
            PasswordEncoder passwordEncoder,
            @Value("${shortlist.dev.recruiter-email:recruiter@shortlist.dev}") String recruiterEmail,
            @Value("${shortlist.dev.recruiter-password:}") String recruiterPassword,
            @Value("${shortlist.dev.candidate-email:candidate@shortlist.dev}") String candidateEmail,
            @Value("${shortlist.dev.candidate-password:}") String candidatePassword) {
        this.userRepository = userRepository;
        this.jobRepository = jobRepository;
        this.jobService = jobService;
        this.passwordEncoder = passwordEncoder;
        this.recruiterEmail = recruiterEmail;
        this.recruiterPassword = recruiterPassword;
        this.candidateEmail = candidateEmail;
        this.candidatePassword = candidatePassword;
    }

    @Override
    public void run(ApplicationArguments args) {
        User recruiter = ensureDemoUser(recruiterEmail, recruiterPassword, UserRole.RECRUITER);
        ensureDemoUser(candidateEmail, candidatePassword, UserRole.CANDIDATE);

        if (recruiter != null && jobRepository.count() == 0) {
            jobService.createJob(recruiter.getId(), new JobRequest(
                    "Senior Java Backend Engineer",
                    "Build scalable Spring Boot microservices backed by PostgreSQL, Docker, and Redis.",
                    new BigDecimal("3.0"),
                    2,
                    List.of("Java", "Spring Boot", "PostgreSQL"),
                    List.of("Docker", "Redis", "Kubernetes")
            ));
            log.info("Seeded sample dev job posting");
        }
    }

    private User ensureDemoUser(String email, String rawPassword, UserRole role) {
        String normalized = email.trim().toLowerCase(Locale.ROOT);
        User existing = userRepository.findByEmailIgnoreCase(normalized).orElse(null);
        if (existing != null) {
            return existing;
        }
        if (rawPassword == null || rawPassword.isBlank()) {
            log.info("Skipping demo {} account creation (password env var not set)", role);
            return null;
        }
        User created = userRepository.save(new User(normalized, passwordEncoder.encode(rawPassword), role));
        log.info("Seeded demo {} account id={}", role, created.getId());
        return created;
    }
}
