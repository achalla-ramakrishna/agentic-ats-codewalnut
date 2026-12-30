package com.codewalnut.ats.repository;

import com.codewalnut.ats.domain.JoiningFacts;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface JoiningFactsRepository extends JpaRepository<JoiningFacts, UUID> {

    Optional<JoiningFacts> findByCandidateId(UUID candidateId);
}
