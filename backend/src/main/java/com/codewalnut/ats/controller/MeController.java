package com.codewalnut.ats.controller;

import com.codewalnut.ats.domain.AppUser;
import com.codewalnut.ats.dto.CompanyDtos.CompanyOption;
import com.codewalnut.ats.dto.CompanyDtos.SwitchCompanyRequest;
import com.codewalnut.ats.dto.MeResponse;
import com.codewalnut.ats.security.Capability;
import com.codewalnut.ats.security.CurrentUserService;
import com.codewalnut.ats.security.Members;
import com.codewalnut.ats.service.CompanyService;
import com.codewalnut.ats.service.NavigationService;
import jakarta.validation.Valid;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class MeController {

    private final CurrentUserService currentUserService;
    private final NavigationService navigationService;
    private final Members members;
    private final CompanyService companyService;

    @GetMapping("/api/v1/me")
    public MeResponse me() {
        AppUser user = currentUserService.require();
        Set<Capability> capabilities = members.capabilitiesOf(user);
        return new MeResponse(user.getId(), user.getEmail(), user.getName(), user.rolesView(),
                capabilities, navigationService.navigationFor(capabilities),
                companyService.current().orElse(null), companyService.companiesOf(user));
    }

    /** The company switcher (ADR-0034): the next requests work in the chosen company. */
    @PostMapping("/api/v1/me/company")
    public CompanyOption switchCompany(@Valid @RequestBody SwitchCompanyRequest request) {
        return companyService.switchTo(currentUserService.real(), request.companyId());
    }
}
