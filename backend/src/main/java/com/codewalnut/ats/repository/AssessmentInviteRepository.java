package com.codewalnut.ats.repository;

import com.codewalnut.ats.domain.Assessment;
import com.codewalnut.ats.domain.AssessmentInvite;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AssessmentInviteRepository extends JpaRepository<AssessmentInvite, UUID> {

    List<AssessmentInvite> findByApplicationIdOrderBySentAtDesc(UUID applicationId);

    List<AssessmentInvite> findByApplicationIdInOrderBySentAtDesc(Collection<UUID> applicationIds);

    List<AssessmentInvite> findByApplicationCandidateIdOrderBySentAtDesc(UUID candidateId);

    long countByAssessmentId(UUID assessmentId);

    List<AssessmentInvite> findByAssessmentId(UUID assessmentId);

    List<AssessmentInvite> findByStatus(AssessmentInvite.Status status);

    /** PIPE-65: submitted since then. */
    List<AssessmentInvite> findByStatusAndSubmittedAtGreaterThanEqual(AssessmentInvite.Status status, java.time.Instant since);

    /** PIPE-69: sent since then. */
    List<AssessmentInvite> findBySentAtGreaterThanEqualOrderBySentAtDesc(java.time.Instant since);

    /** Every invite to tests of one category (AI interviews: INTERVIEW), newest first. */
    List<AssessmentInvite> findByAssessmentCategoryOrderBySentAtDesc(Assessment.Category category);

    /** Submitted results nobody has looked at yet, newest first. */
    List<AssessmentInvite> findByStatusAndReviewedAtIsNullOrderBySubmittedAtDesc(AssessmentInvite.Status status);

    /** Submitted tests whose code is waiting to be graded (ADR-0016). */
    List<AssessmentInvite> findByGrading(AssessmentInvite.Grading grading);

    /** AI interviews waiting for (or retrying) their AI review (ADR-0030). */
    List<AssessmentInvite> findByEvaluation(AssessmentInvite.Evaluation evaluation);

    /** Invites someone has started or submitted: the test has been taken. */
    long countByAssessmentIdAndStatusIn(UUID assessmentId, Collection<AssessmentInvite.Status> statuses);
}
