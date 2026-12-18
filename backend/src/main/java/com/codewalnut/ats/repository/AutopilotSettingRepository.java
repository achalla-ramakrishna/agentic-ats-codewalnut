package com.codewalnut.ats.repository;

import com.codewalnut.ats.domain.AutopilotSetting;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AutopilotSettingRepository extends JpaRepository<AutopilotSetting, UUID> {

    List<AutopilotSetting> findByEnabledTrue();
}
