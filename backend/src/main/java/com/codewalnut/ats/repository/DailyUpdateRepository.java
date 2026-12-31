package com.codewalnut.ats.repository;

import com.codewalnut.ats.domain.DailyUpdate;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DailyUpdateRepository extends JpaRepository<DailyUpdate, UUID> {

    List<DailyUpdate> findByDay(LocalDate day);

    Optional<DailyUpdate> findByRecipientIdAndDay(UUID recipientId, LocalDate day);

    /** The last one this reader got. */
    Optional<DailyUpdate> findFirstByRecipientIdAndSentAtNotNullOrderByDayDesc(UUID recipientId);
}
