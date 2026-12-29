package com.codewalnut.ats.repository;

import com.codewalnut.ats.domain.Application;
import com.codewalnut.ats.domain.Stage;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface ApplicationRepository extends JpaRepository<Application, UUID> {

    List<Application> findBySourceAndPortalProfileIsNull(com.codewalnut.ats.domain.ApplicationSource source);

    List<Application> findByJobIdOrderByCandidateNameAsc(UUID jobId);

    boolean existsByJobIdAndCandidateId(UUID jobId, UUID candidateId);

    List<Application> findByCandidateIdOrderByCreatedAtDesc(UUID candidateId);

    /** Candidates at a given stage, e.g. Offer sent, for starting onboarding (ONB-04). */
    List<Application> findByStageInOrderByUpdatedAtDesc(java.util.Collection<Stage> stages);

    /** For people with neither email nor phone: the same name in the same opening counts as the same person. */
    boolean existsByJobIdAndCandidateNameIgnoreCase(UUID jobId, String name);

    @Query("select a.job.id, a.stage, count(a) from Application a group by a.job.id, a.stage")
    List<Object[]> countByJobAndStage();

    @Query("""
            select a from Application a
            where (:q is null
                   or lower(a.candidate.name) like lower(concat('%', :q, '%'))
                   or lower(a.candidate.email) like lower(concat('%', :q, '%'))
                   or a.candidate.phone like concat('%', :q, '%'))
              and (:stage is null or a.stage = :stage)
            order by a.updatedAt desc
            """)
    List<Application> search(String q, Stage stage);

    /** PIPE-62: by name, email or phone, in one opening or all, latest first. */
    @Query("""
            select a from Application a
            where (:jobId is null or a.job.id = :jobId)
              and (:q is null
                   or lower(a.candidate.name) like lower(concat('%', :q, '%'))
                   or lower(a.candidate.email) like lower(concat('%', :q, '%'))
                   or a.candidate.phone like concat('%', :q, '%'))
            order by a.updatedAt desc
            """)
    List<Application> matching(String q, UUID jobId);

    /** INT-54: the candidates in openings with this status, in one opening or all, by name, email or phone. */
    @Query("""
            select a from Application a
            where a.job.status = :status and (:jobId is null or a.job.id = :jobId)
              and (:q is null
                   or lower(a.candidate.name) like lower(concat('%', :q, '%'))
                   or lower(a.candidate.email) like lower(concat('%', :q, '%'))
                   or a.candidate.phone like concat('%', :q, '%'))
            """)
    List<Application> inOpenings(com.codewalnut.ats.domain.JobStatus status, UUID jobId, String q);

    /** Everyone in openings that aren't closed, most recently active first (the workflow view's default). */
    List<Application> findByJobStatusNotOrderByUpdatedAtDesc(com.codewalnut.ats.domain.JobStatus status,
            org.springframework.data.domain.Pageable page);
}
