package com.codewalnut.ats.client;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/** Google Meet REST API v2: the calls held on a Meet link, and their participants. */
@Slf4j
public class GoogleMeetRecords implements MeetRecords {

    public static final String BASE_URL = "https://meet.googleapis.com/v2";
    private static final Pattern CODE = Pattern.compile("meet\\.google\\.com/([a-z]{3}-[a-z]{4}-[a-z]{3})");

    private final GoogleAccess google;
    private final RestClient rest;

    public GoogleMeetRecords(GoogleAccess google, RestClient rest) {
        this.google = google;
        this.rest = rest;
    }

    @Override
    public List<Person> joined(String meetLink, Instant from, Instant to) {
        Matcher code = CODE.matcher(meetLink == null ? "" : meetLink);
        if (!code.find()) {
            return List.of();
        }
        String token = google.token(GoogleAccess.MEET_READ_SCOPE);
        if (token == null) {
            throw new CalendarNotConnectedException();
        }
        String filter = "space.meeting_code = \"" + code.group(1) + "\" AND start_time>=\"" + from + "\" AND start_time<=\"" + to + "\"";
        Map<String, Duration> stayed = new LinkedHashMap<>();
        for (Map<String, Object> call : pages(token, "/conferenceRecords?pageSize=50&filter={filter}", "conferenceRecords", filter)) {
            for (Map<String, Object> p : pages(token, "/" + call.get("name") + "/participants?pageSize=100", "participants")) {
                Instant in = time(p.get("earliestStartTime"));
                Instant out = time(p.get("latestEndTime"));
                Duration d = in == null ? Duration.ZERO : Duration.between(in, out == null ? Instant.now() : out);
                stayed.merge(name(p), d, Duration::plus);
            }
        }
        return stayed.entrySet().stream().map(e -> new Person(e.getKey(), e.getValue())).toList();
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> pages(String token, String uri, String field, Object... variables) {
        List<Map<String, Object>> all = new ArrayList<>();
        String page = null;
        do {
            Object[] vars = variables;
            String next = uri;
            if (page != null) {
                next = uri + "&pageToken={page}";
                vars = java.util.Arrays.copyOf(variables, variables.length + 1);
                vars[variables.length] = page;
            }
            Map<String, Object> body;
            try {
                body = rest.get().uri(next, vars).header(HttpHeaders.AUTHORIZATION, "Bearer " + token).retrieve().body(Map.class);
            } catch (RestClientResponseException e) {
                throw translate(e);
            } catch (RestClientException e) {
                log.warn("Google Meet lookup failed: {}", e.getMessage());
                throw new CalendarException("Couldn't reach Google Meet just now.");
            }
            all.addAll((List<Map<String, Object>>) (body == null ? List.of() : body.getOrDefault(field, List.of())));
            page = body == null ? null : (String) body.get("nextPageToken");
        } while (page != null && !page.isBlank() && all.size() < 500);
        return all;
    }

    private static RuntimeException translate(RestClientResponseException e) {
        GoogleErrors.Details details = GoogleErrors.of(e);
        log.warn("Google Meet lookup failed with HTTP {} ({}): {}", e.getStatusCode().value(), details.reason(), details.message());
        if (details.kind() == GoogleErrors.Kind.API_DISABLED) {
            return new CalendarException("The Google Meet REST API isn't turned on for this app's Google project. Ask an admin.");
        }
        if (e.getStatusCode().value() == 401 || details.kind() == GoogleErrors.Kind.SCOPE_MISSING) {
            return new CalendarNotConnectedException();
        }
        return new CalendarException("Google Meet had a problem (HTTP " + e.getStatusCode().value() + ").");
    }

    private static Instant time(Object value) {
        return value instanceof String s && !s.isBlank() ? Instant.parse(s) : null;
    }

    private static String name(Map<String, Object> participant) {
        for (String kind : List.of("signedinUser", "anonymousUser", "phoneUser")) {
            if (participant.get(kind) instanceof Map<?, ?> user && user.get("displayName") instanceof String s && !s.isBlank()) {
                return s.strip();
            }
        }
        return "Someone without a name";
    }
}
