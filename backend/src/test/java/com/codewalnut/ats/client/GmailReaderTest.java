package com.codewalnut.ats.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.time.Duration;
import java.util.List;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.web.client.ExpectedCount;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.client.ResponseCreator;
import org.springframework.web.client.RestClient;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/** PIPE-60: a long inbox is read to the end although Gmail limits how much is read in a minute; against a mock Google. */
class GmailReaderTest {

    private static final ResponseCreator TOO_FAST = withStatus(HttpStatus.FORBIDDEN).contentType(MediaType.APPLICATION_JSON).body("""
            {"error":{"code":403,"message":"Quota exceeded for quota metric 'Total Query Cost' and limit 'Units per minute per user'",
             "errors":[{"reason":"rateLimitExceeded"}],"status":"PERMISSION_DENIED"}}""");

    private final RestClient.Builder builder = RestClient.builder().baseUrl(GmailClient.BASE_URL);
    private final MockRestServiceServer google = MockRestServiceServer.bindTo(builder).build();
    private final GmailReader reader = new GmailReader(new GoogleAccess(null, null), builder.build(), Duration.ofMillis(1));

    private List<String> search() {
        return GoogleAccess.actingAs("tok-1", () -> reader.search("newer_than:3d", 10));
    }

    @AfterEach
    void noRequest() {
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    void waitsForTheLimitAndGoesOn() {
        google.expect(ExpectedCount.times(2), requestTo(Matchers.containsString("/users/me/messages"))).andRespond(TOO_FAST);
        google.expect(requestTo(Matchers.containsString("/users/me/messages")))
                .andRespond(withSuccess("{\"messages\":[{\"id\":\"m1\"}]}", MediaType.APPLICATION_JSON));
        assertThat(search()).containsExactly("m1");
        google.verify();
    }

    @Test
    void givesUpAfterAWhileAndSaysTheRestComesLater() {
        google.expect(ExpectedCount.times(6), requestTo(Matchers.containsString("/users/me/messages"))).andRespond(TOO_FAST);
        assertThatThrownBy(this::search).isInstanceOf(CalendarException.class).hasMessageContaining("The rest is read at the next check");
        google.verify();
    }

    @Test
    void doesNotKeepSomeoneWaitingForThePage() {
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(new MockHttpServletRequest()));
        google.expect(ExpectedCount.once(), requestTo(Matchers.containsString("/users/me/messages"))).andRespond(TOO_FAST);
        assertThatThrownBy(this::search).isInstanceOf(CalendarException.class).hasMessageContaining("in a minute");
        google.verify();
    }
}
