package com.codewalnut.ats.repository;

import com.codewalnut.ats.domain.SharedAnswer;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SharedAnswerRepository extends JpaRepository<SharedAnswer, UUID> {}
