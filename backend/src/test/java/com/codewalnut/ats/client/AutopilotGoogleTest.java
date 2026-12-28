package com.codewalnut.ats.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.codewalnut.ats.domain.AutopilotAccount;
import com.codewalnut.ats.repository.AutopilotAccountRepository;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.MediaType;
import org.springframework.security.config.oauth2.client.CommonOAuth2Provider;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/** PIPE-60: which Google permission the connected account works with, against a mock Google. */
class AutopilotGoogleTest {

    private static final String TOKENS = "https://oauth2.googleapis.com/token";

    private final AutopilotAccountRepository accounts = mock(AutopilotAccountRepository.class);
    private final RestClient.Builder builder = RestClient.builder();
    private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
    private final AutopilotGoogle google = new AutopilotGoogle(accounts, registrations(), builder, "a-key-for-this-test");

    @SuppressWarnings("unchecked")
    private static ObjectProvider<ClientRegistrationRepository> registrations() {
        ObjectProvider<ClientRegistrationRepository> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(new InMemoryClientRegistrationRepository(
                CommonOAuth2Provider.GOOGLE.getBuilder(GoogleAccess.REGISTRATION_ID).clientId("id").clientSecret("test-value").build()));
        return provider;
    }

    private void googleGives(String refreshToken, String accessToken) {
        server.reset();
        server.expect(requestTo(TOKENS)).andExpect(content().formDataContains(Map.of("refresh_token", refreshToken)))
                .andRespond(withSuccess("{\"access_token\":\"" + accessToken + "\",\"expires_in\":3600}", MediaType.APPLICATION_JSON));
    }

    @Test
    void connectingAgainWorksWithTheNewPermissionAtOnce() {
        AutopilotAccount account = AutopilotAccount.builder().id(UUID.randomUUID()).email("hiring@example.com")
                .refreshToken(google.encrypt("calendar-only")).connectedAt(Instant.now()).build();
        when(accounts.findFirstByOrderByConnectedAtDesc()).thenReturn(Optional.of(account));

        googleGives("calendar-only", "old-access");
        assertThat(google.accessToken()).isEqualTo("old-access");
        assertThat(google.accessToken()).isEqualTo("old-access"); // still good: Google isn't asked again
        server.verify();

        account.setRefreshToken(google.encrypt("calendar-and-gmail")); // the same account, connected again with more allowed
        googleGives("calendar-and-gmail", "new-access");
        assertThat(google.accessToken()).isEqualTo("new-access");
        server.verify();
    }
}
