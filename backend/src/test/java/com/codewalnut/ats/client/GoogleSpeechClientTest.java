package com.codewalnut.ats.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/** AINT-41: Google Speech-to-Text requests (Indian English, phrase hints) and reading the result. */
class GoogleSpeechClientTest {

    private MockRestServiceServer google;
    private GoogleSpeechClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl(GoogleSpeechClient.BASE_URL);
        google = MockRestServiceServer.bindTo(builder).build();
        client = new GoogleSpeechClient(builder.build(), "key-1", "en-IN", "latest_long");
    }

    @Test
    void startsALongRunningJobPollsItAndJoinsTheResults() {
        google.expect(requestTo(GoogleSpeechClient.BASE_URL + "/speech:longrunningrecognize?key=key-1"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().string(org.hamcrest.Matchers.allOf(
                        org.hamcrest.Matchers.containsString("\"languageCode\":\"en-IN\""),
                        org.hamcrest.Matchers.containsString("\"encoding\":\"OGG_OPUS\""),
                        org.hamcrest.Matchers.containsString("\"JBoss\""))))
                .andRespond(withSuccess("{\"name\":\"op-1\"}", MediaType.APPLICATION_JSON));
        google.expect(requestTo(GoogleSpeechClient.BASE_URL + "/operations/op-1?key=key-1"))
                .andRespond(withSuccess("{\"name\":\"op-1\",\"done\":true,\"response\":{\"results\":["
                        + "{\"alternatives\":[{\"transcript\":\"We migrated from Java 8 to Java 17\"}]},"
                        + "{\"alternatives\":[{\"transcript\":\" on JBoss with JSP and Facelets.\"}]}]}}", MediaType.APPLICATION_JSON));

        assertThat(client.transcribe(new byte[] {1, 2, 3}, List.of("JBoss", "Facelets")))
                .isEqualTo("We migrated from Java 8 to Java 17 on JBoss with JSP and Facelets.");
        google.verify();
    }

    @Test
    void aRefusedKeyIsReportedPlainly() {
        google.expect(requestTo(GoogleSpeechClient.BASE_URL + "/speech:longrunningrecognize?key=key-1"))
                .andRespond(withStatus(HttpStatus.FORBIDDEN).contentType(MediaType.APPLICATION_JSON).body("{}"));
        assertThatThrownBy(() -> client.transcribe(new byte[] {1}, List.of()))
                .isInstanceOf(CalendarException.class).hasMessageContaining("API key");
    }

    @Test
    void reportsHowSureGoogleWasWeightedByLength() {
        google.expect(requestTo(GoogleSpeechClient.BASE_URL + "/speech:longrunningrecognize?key=key-1"))
                .andRespond(withSuccess("{\"name\":\"op-2\",\"done\":true,\"response\":{\"results\":["
                        + "{\"alternatives\":[{\"transcript\":\"aaaaaaaaaa\",\"confidence\":0.9}]},"
                        + "{\"alternatives\":[{\"transcript\":\"bbbbbbbbbbbbbbbbbbbbbbbbbbbbbb\",\"confidence\":0.5}]}]}}", MediaType.APPLICATION_JSON));
        var r = client.transcribeWithConfidence(new byte[] {1}, List.of());
        // AINT-42: (0.9 * 10 + 0.5 * 30) / 40 = 0.6
        assertThat(r.confidence()).isCloseTo(0.6, org.assertj.core.data.Offset.offset(0.001));
        assertThat(r.text()).isEqualTo("aaaaaaaaaa bbbbbbbbbbbbbbbbbbbbbbbbbbbbbb");
    }
}
