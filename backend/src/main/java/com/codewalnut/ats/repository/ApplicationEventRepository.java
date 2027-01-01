package com.codewalnut.ats.repository;

import com.codewalnut.ats.domain.ApplicationEvent;
import com.codewalnut.ats.domain.ApplicationEventType;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Append-only: save and read, no update or delete. */
public interface ApplicationEventRepository extends Repository<ApplicationEvent, UUID> {

    ApplicationEvent save(ApplicationEvent event);

    List<ApplicationEvent> findByApplicationIdOrderByCreatedAtDesc(UUID applicationId);

    List<ApplicationEvent> findAllByOrderByCreatedAtDesc(Pageable pageable);

    List<ApplicationEvent> findByApplicationIdIn(java.util.Collection<UUID> applicationIds);

    /** When somebody last emailed each of these candidates from their own mailbox, about any opening: [applicationId, Instant]. */
    @Query("select a.id, max(e.createdAt) from Application a, ApplicationEvent e where a.id in :applicationIds and e.application.candidate = a.candidate"
            + " and e.type = com.codewalnut.ats.domain.ApplicationEventType.CONTACT_LOGGED and e.note like 'Email%' group by a.id")
    List<Object[]> lastEmailed(@Param("applicationIds") Collection<UUID> applicationIds);

    /**
     * PIPE-62: when each of these people was last in touch with us, either way and about any opening: [candidateId, Instant]. An email
     * they wrote and a meeting's recap are kept as notes that begin with a sign of their own.
     */
    @Query("select a.candidate.id, max(e.createdAt) from ApplicationEvent e join e.application a where a.candidate.id in :candidateIds"
            + " and (e.type in :types or (e.type = com.codewalnut.ats.domain.ApplicationEventType.NOTE"
            + " and (e.note like '%Email from %(“%' or e.note like '%Meeting recap (%'))) group by a.candidate.id")
    List<Object[]> lastInTouch(@Param("candidateIds") Collection<UUID> candidateIds, @Param("types") Collection<ApplicationEventType> types);

    /** PIPE-71: when somebody of the team was last in touch with each of these candidates, about any opening: [applicationId, Instant]. */
    @Query("select a.id, max(e.createdAt) from Application a, ApplicationEvent e where a.id in :applicationIds and e.application.candidate = a.candidate"
            + " and e.type in :types group by a.id")
    List<Object[]> lastContacted(@Param("applicationIds") Collection<UUID> applicationIds, @Param("types") Collection<ApplicationEventType> types);

    /** INT-61: when each of these people last wrote to us, about any opening: [applicationId, Instant]. Their emails are kept as notes. */
    @Query("select a.id, max(e.createdAt) from Application a, ApplicationEvent e where a.id in :applicationIds and e.application.candidate = a.candidate"
            + " and e.type = com.codewalnut.ats.domain.ApplicationEventType.NOTE and e.note like '%Email from %(“%' group by a.id")
    List<Object[]> lastWritten(@Param("applicationIds") Collection<UUID> applicationIds);

    /** INT-61: when each of these applications last changed its stage: [applicationId, Instant]. */
    @Query("select e.application.id, max(e.createdAt) from ApplicationEvent e where e.application.id in :applicationIds"
            + " and e.type = com.codewalnut.ats.domain.ApplicationEventType.STAGE_CHANGED group by e.application.id")
    List<Object[]> lastMoved(@Param("applicationIds") Collection<UUID> applicationIds);

    /** The candidates one of these happened to since then. */
    @Query("select distinct e.application.id from ApplicationEvent e where e.type in :types and e.createdAt > :since")
    Set<UUID> happenedTo(@Param("types") Collection<ApplicationEventType> types, @Param("since") Instant since);
}
