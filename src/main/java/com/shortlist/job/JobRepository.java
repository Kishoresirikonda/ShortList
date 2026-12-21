package com.shortlist.job;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface JobRepository extends JpaRepository<Job, Long> {

    @Query("SELECT DISTINCT j FROM Job j LEFT JOIN FETCH j.jobSkills js LEFT JOIN FETCH js.skill ORDER BY j.createdAt DESC")
    List<Job> findAllWithSkills();

    @Query("SELECT j FROM Job j LEFT JOIN FETCH j.jobSkills js LEFT JOIN FETCH js.skill WHERE j.id = :id")
    Optional<Job> findByIdWithSkills(@Param("id") Long id);
}
