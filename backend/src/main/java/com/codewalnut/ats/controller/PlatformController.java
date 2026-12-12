package com.codewalnut.ats.controller;

import com.codewalnut.ats.dto.CompanyDtos.CompanyView;
import com.codewalnut.ats.dto.CompanyDtos.CreateCompanyRequest;
import com.codewalnut.ats.dto.CompanyDtos.UpdateCompanyRequest;
import com.codewalnut.ats.security.CurrentUserService;
import com.codewalnut.ats.service.CompanyService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The platform console: companies, their modules and Google domains (ADR-0034). Platform admins only. */
@RestController
@RequestMapping("/api/v1/platform/companies")
@RequiredArgsConstructor
public class PlatformController {

    private final CompanyService companyService;
    private final CurrentUserService currentUserService;

    @GetMapping
    public List<CompanyView> list() {
        return companyService.list(currentUserService.require());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CompanyView create(@Valid @RequestBody CreateCompanyRequest request) {
        return companyService.create(currentUserService.require(), request);
    }

    @PutMapping("/{id}")
    public CompanyView update(@PathVariable UUID id, @Valid @RequestBody UpdateCompanyRequest request) {
        return companyService.update(currentUserService.require(), id, request);
    }
}
