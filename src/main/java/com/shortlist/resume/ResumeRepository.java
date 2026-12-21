package com.shortlist.resume;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ResumeRepository extends JpaRepository<Resume, Long> {

    @Query("SELECT DISTINCT r FROM Resume r LEFT JOIN FETCH r.resumeSkills rs LEFT JOIN FETCH rs.skill WHERE r.status = :status")
    List<Resume> findAllByStatusWithSkills(@Param("status") ResumeStatus status);

    @Query("SELECT DISTINCT r FROM Resume r LEFT JOIN FETCH r.resumeSkills rs LEFT JOIN FETCH rs.skill ORDER BY r.uploadedAt DESC")
    List<Resume> findAllWithSkills();

    @Query("SELECT DISTINCT r FROM Resume r LEFT JOIN FETCH r.resumeSkills rs LEFT JOIN FETCH rs.skill WHERE r.candidate.id = :candidateId ORDER BY r.uploadedAt DESC")
    List<Resume> findAllByCandidateIdWithSkills(@Param("candidateId") Long candidateId);

    @Query("SELECT r FROM Resume r LEFT JOIN FETCH r.resumeSkills rs LEFT JOIN FETCH rs.skill WHERE r.id = :id")
    Optional<Resume> findByIdWithSkills(@Param("id") Long id);
}
