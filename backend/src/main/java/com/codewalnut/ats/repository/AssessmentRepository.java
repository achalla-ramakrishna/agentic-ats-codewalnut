package com.codewalnut.ats.repository;

import com.codewalnut.ats.domain.Assessment;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AssessmentRepository extends JpaRepository<Assessment, UUID> {

    List<Assessment> findAllByOrderByUpdatedAtDesc();

    /** An opening's AI interviews of one format and status, newest first (the AI Tech Interview to reuse, AINT-33). */
    List<Assessment> findByJobIdAndFormatAndStatusOrderByCreatedAtDesc(UUID jobId, Assessment.Format format, Assessment.Status status);
}
