package com.shortlist.matching;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MatchResultRepository extends JpaRepository<MatchResult, Long> {

    Optional<MatchResult> findByJobIdAndResumeId(Long jobId, Long resumeId);

    List<MatchResult> findAllByJobId(Long jobId);

    void deleteByResumeId(Long resumeId);

    @Query("""
            SELECT mr FROM MatchResult mr
            JOIN FETCH mr.resume r
            WHERE mr.job.id = :jobId
              AND r.status = com.shortlist.resume.ResumeStatus.PARSED
            ORDER BY mr.totalScore DESC, r.id ASC
            """)
    List<MatchResult> findAllParsedByJobIdOrderByScoreDesc(@Param("jobId") Long jobId);
}
