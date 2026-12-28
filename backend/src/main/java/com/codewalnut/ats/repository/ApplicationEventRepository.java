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

    /** The candidates one of these happened to since then. */
    @Query("select distinct e.application.id from ApplicationEvent e where e.type in :types and e.createdAt > :since")
    Set<UUID> happenedTo(@Param("types") Collection<ApplicationEventType> types, @Param("since") Instant since);
}
