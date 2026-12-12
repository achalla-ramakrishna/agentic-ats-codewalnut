package com.codewalnut.ats.repository;

import com.codewalnut.ats.domain.OnboardingFile;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface OnboardingFileRepository extends JpaRepository<OnboardingFile, UUID> {

    /** A file's details without its bytes. */
    record Info(UUID id, String fileName, String contentType, long sizeBytes) {}

    @Query("select new com.codewalnut.ats.repository.OnboardingFileRepository$Info(f.id, f.fileName, f.contentType, f.sizeBytes)"
            + " from OnboardingFile f where f.id in :ids")
    List<Info> findInfoByIdIn(Collection<UUID> ids);
}
