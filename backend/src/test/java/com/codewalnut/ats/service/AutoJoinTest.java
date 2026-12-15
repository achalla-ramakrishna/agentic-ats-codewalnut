package com.codewalnut.ats.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.codewalnut.ats.domain.AppUser;
import com.codewalnut.ats.domain.Role;
import com.codewalnut.ats.security.LoginRejectedException;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/** Everyone at an auto-join domain (e.g. leadwalnut.com) gets a staff account on first Google sign-in. Fake people only. */
@SpringBootTest(properties = {"ats.auth.auto-join-domains=LeadWalnut.test", "ats.auth.auto-join-role=hiring_manager"})
class AutoJoinTest {

    @Autowired
    private AuthService authService;

    @Test
    void aFirstSignInFromAnAutoJoinDomainCreatesTheAccountWithTheSetRole() {
        String email = "ajay-" + UUID.randomUUID().toString().substring(0, 8) + "@leadwalnut.test";
        assertThat(authService.isStaffDomain(email)).isTrue();
        assertThat(authService.isStaff(email.toUpperCase())).isTrue();

        AppUser user = authService.completeLogin(email.toUpperCase(), "Ajay Test", "google-" + email);
        assertThat(user.getEmail()).isEqualTo(email);
        assertThat(user.getRoles()).containsExactly(Role.HIRING_MANAGER);

        // Signing in again uses the same account; the role isn't reset.
        AppUser again = authService.completeLogin(email, "Ajay Test", "google-" + email);
        assertThat(again.getId()).isEqualTo(user.getId());
    }

    @Test
    void otherDomainsStillNeedAnAdminToAddThem() {
        String email = "someone-" + UUID.randomUUID().toString().substring(0, 8) + "@elsewhere.test";
        assertThatThrownBy(() -> authService.completeLogin(email, "Someone", "sub"))
                .isInstanceOf(LoginRejectedException.class);
    }
}
