package com.codewalnut.ats.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.codewalnut.ats.security.SessionType;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizedClientRepository;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/** MSG-31: the company's connected Google account serves the person it belongs to, and nobody else. */
class GoogleAccessTest {

    private static final String OWNER = "owner@codewalnut.test";
    private final OAuth2AuthorizedClientRepository sessions = mock(OAuth2AuthorizedClientRepository.class);
    private GoogleAccess google;

    @BeforeEach
    void setUp() {
        ClientRegistrationRepository registrations = mock(ClientRegistrationRepository.class);
        when(registrations.findByRegistrationId(eq(GoogleAccess.REGISTRATION_ID))).thenReturn(mock(ClientRegistration.class));
        when(sessions.loadAuthorizedClient(any(), any(), any())).thenReturn(null);
        google = new GoogleAccess(registrations, sessions, email -> OWNER.equals(email) ? "connected-token" : null);
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(new MockHttpServletRequest(), new MockHttpServletResponse()));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
        RequestContextHolder.resetRequestAttributes();
    }

    private static void signedIn(String email, String... authorities) {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(email, null,
                List.of(authorities).stream().map(SimpleGrantedAuthority::new).toList()));
    }

    @Test
    void theOwnerSendsAndBooksWithoutConnectingAgain() {
        signedIn(OWNER);
        assertThat(google.token(GoogleAccess.GMAIL_SEND_SCOPE)).isEqualTo("connected-token");
        assertThat(google.token(GoogleAccess.CALENDAR_SCOPE)).isEqualTo("connected-token");
        // Reading the inbox stays background work of the account.
        assertThat(google.token(GoogleAccess.GMAIL_READ_SCOPE)).isNull();
    }

    @Test
    void nobodyElseSendsFromIt() {
        signedIn("colleague@codewalnut.test");
        assertThat(google.token(GoogleAccess.GMAIL_SEND_SCOPE)).isNull();
        signedIn(OWNER, SessionType.CANDIDATE.authority());
        assertThat(google.token(GoogleAccess.GMAIL_SEND_SCOPE)).isNull();
    }

    @Test
    void afterGoogleRefusesItTheyAreAskedToConnect() {
        signedIn(OWNER);
        google.forget();
        assertThat(google.token(GoogleAccess.GMAIL_SEND_SCOPE)).isNull();
    }
}
