package com.codewalnut.ats.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/** INT-55: what is asked of the Google Meet API and how its answers read, against a mock Google. */
class GoogleMeetRecordsTest {

    private static final Instant FROM = Instant.parse("2030-01-15T04:30:00Z");
    private static final Instant TO = Instant.parse("2030-01-15T09:15:00Z");
    private static final String LINK = "https://meet.google.com/abc-defg-hij";

    private final RestClient.Builder builder = RestClient.builder().baseUrl(GoogleMeetRecords.BASE_URL);
    private final MockRestServiceServer google = MockRestServiceServer.bindTo(builder).build();
    private final GoogleMeetRecords records = new GoogleMeetRecords(new GoogleAccess(null, null), builder.build());

    private List<MeetRecords.Person> joined(String link) {
        return GoogleAccess.actingAs("tok-1", () -> records.joined(link, FROM, TO));
    }

    @Test
    void addsUpHowLongEachPersonWasInTheCalls() {
        google.expect(requestTo(Matchers.allOf(Matchers.startsWith("https://meet.googleapis.com/v2/conferenceRecords?pageSize=50&filter="),
                        Matchers.containsString("abc-defg-hij"), Matchers.containsString("2030-01-15T04%3A30%3A00Z"))))
                .andExpect(header("Authorization", "Bearer tok-1"))
                .andRespond(withSuccess("{\"conferenceRecords\":[{\"name\":\"conferenceRecords/one\"},{\"name\":\"conferenceRecords/two\"}]}", MediaType.APPLICATION_JSON));
        google.expect(requestTo("https://meet.googleapis.com/v2/conferenceRecords/one/participants?pageSize=100"))
                .andRespond(withSuccess("""
                        {"participants":[{"earliestStartTime":"2030-01-15T05:30:00Z","latestEndTime":"2030-01-15T05:40:00.5Z","signedinUser":{"displayName":"Asha Example"}},
                         {"earliestStartTime":"2030-01-15T05:31:00Z","latestEndTime":"2030-01-15T05:40:00Z","phoneUser":{"displayName":"+91 ••• 21"}}]}""", MediaType.APPLICATION_JSON));
        google.expect(requestTo("https://meet.googleapis.com/v2/conferenceRecords/two/participants?pageSize=100"))
                .andRespond(withSuccess("{\"participants\":[{\"earliestStartTime\":\"2030-01-15T05:45:00Z\",\"latestEndTime\":\"2030-01-15T06:15:00Z\",\"signedinUser\":{\"displayName\":\"Asha Example\"}}]}", MediaType.APPLICATION_JSON));
        List<MeetRecords.Person> people = joined(LINK);
        assertThat(people).extracting(MeetRecords.Person::name).containsExactly("Asha Example", "+91 ••• 21");
        assertThat(people.get(0).stayed()).isEqualTo(Duration.ofMinutes(40).plusMillis(500));
        google.verify();
    }

    @Test
    void saysWhyItCannotTell() {
        assertThat(joined("https://example.com/other-video")).isEmpty(); // not a Google Meet: nothing is asked
        google.expect(requestTo(Matchers.startsWith("https://meet.googleapis.com/v2/conferenceRecords"))).andRespond(withStatus(HttpStatus.FORBIDDEN)
                .contentType(MediaType.APPLICATION_JSON).body("{\"error\":{\"status\":\"PERMISSION_DENIED\",\"message\":\"Google Meet API has not been used in project 1 before or it is disabled.\"}}"));
        assertThatThrownBy(() -> joined(LINK)).isInstanceOf(CalendarException.class).hasMessageContaining("isn't turned on");
        google.reset();
        google.expect(requestTo(Matchers.startsWith("https://meet.googleapis.com/v2/conferenceRecords"))).andRespond(withStatus(HttpStatus.FORBIDDEN)
                .contentType(MediaType.APPLICATION_JSON).body("{\"error\":{\"status\":\"PERMISSION_DENIED\",\"message\":\"Request had insufficient authentication scopes.\"}}"));
        assertThatThrownBy(() -> joined(LINK)).isInstanceOf(CalendarNotConnectedException.class);
    }

    @Test
    void readsAnEmailThatOnlyHasHtml() {
        assertThat(GmailReader.plain("<style>p{}</style><p>Hi &amp; hello,</p><div>my work is <a class='x' href=\"https://github.com/asha/catalog/pull/1\">here</a></div>"))
                .contains("Hi & hello,").contains("https://github.com/asha/catalog/pull/1").contains("here").doesNotContain("<").doesNotContain("p{}");
    }
}
