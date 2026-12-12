package com.codewalnut.ats.dto;

import com.codewalnut.ats.domain.Role;
import com.codewalnut.ats.dto.CompanyDtos.CompanyOption;
import com.codewalnut.ats.dto.CompanyDtos.CurrentCompany;
import com.codewalnut.ats.security.Capability;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** company: where they are working now (null for a platform admin in no company); companies: where they can switch. */
public record MeResponse(
        UUID id, String email, String name, Set<Role> roles, Set<Capability> capabilities,
        List<NavItem> navigation, CurrentCompany company, List<CompanyOption> companies) {}
