package com.codewalnut.ats.controller;

import com.codewalnut.ats.config.AuthProperties;
import com.codewalnut.ats.domain.AppUser;
import com.codewalnut.ats.domain.Role;
import com.codewalnut.ats.dto.AuthConfigResponse;
import com.codewalnut.ats.dto.AuthConfigResponse.DevUser;
import com.codewalnut.ats.security.SignInRefusal;
import jakarta.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

@RestController
@RequiredArgsConstructor
public class AuthConfigController {

    static final String DEV_CANDIDATE_EMAIL = "dev.candidate@gmail.com";

    private final ObjectProvider<ClientRegistrationRepository> clientRegistrations;
    private final ObjectProvider<DevLoginController> devLogin;
    private final com.codewalnut.ats.security.Members members;
    private final AuthProperties authProperties;
    private final com.codewalnut.ats.config.OnboardingApp onboardingApp;

    @GetMapping("/api/v1/auth/config")
    public AuthConfigResponse config(HttpServletRequest request) {
        boolean devLoginEnabled = devLogin.getIfAvailable() != null;
        List<DevUser> devUsers = devLoginEnabled
                ? com.codewalnut.ats.security.CompanyContext.runAs(
                                com.codewalnut.ats.security.CompanyContext.home(), members::activeUsers).stream()
                        .filter(AppUser::isActive)
                        .sorted(java.util.Comparator.comparing(AppUser::getEmail))
                        .map(u -> new DevUser(u.getEmail(), u.rolesView().stream()
                                .map(Role::getLabel).collect(Collectors.joining(", "))))
                        .collect(Collectors.toCollection(ArrayList::new))
                : new ArrayList<DevUser>();
        if (devLoginEnabled) {
            // Any non-staff email signs in as a candidate; offer one for convenience.
            devUsers.add(new DevUser(DEV_CANDIDATE_EMAIL, "Candidate (personal Gmail)"));
        }
        boolean googleEnabled = clientRegistrations.getIfAvailable() != null;
        String googleRedirectUri = googleEnabled
                ? ServletUriComponentsBuilder.fromCurrentContextPath().path("/login/oauth2/code/google").toUriString()
                : null;
        return new AuthConfigResponse(googleEnabled, googleRedirectUri, devLoginEnabled,
                devLoginEnabled && !authProperties.demoAccessCode().isEmpty(), devUsers, SignInRefusal.take(request), onboardingApp.url());
    }
}
