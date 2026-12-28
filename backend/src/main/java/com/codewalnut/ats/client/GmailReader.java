package com.codewalnut.ats.client;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.context.request.RequestContextHolder;

/** Gmail API reads ({@code users.messages.list/get}, attachments) as the Autopilot account (PIPE-50). */
@Slf4j
public class GmailReader implements MailReader {

    /** Gmail counts what is read per minute, so this many pauses outlast its limit. */
    private static final int PAUSES = 5;

    private final GoogleAccess google;
    private final RestClient rest;
    private final Duration pause;

    public GmailReader(GoogleAccess google, RestClient rest) {
        this(google, rest, Duration.ofSeconds(15));
    }

    GmailReader(GoogleAccess google, RestClient rest, Duration pause) {
        this.google = google;
        this.rest = rest;
        this.pause = pause;
    }

    @Override
    public boolean connected() {
        return google.token(GoogleAccess.GMAIL_READ_SCOPE) != null;
    }

    private String token() {
        if (!google.available()) {
            throw new CalendarException("Gmail isn't set up for this app yet. Ask an admin.");
        }
        String token = google.token(GoogleAccess.GMAIL_READ_SCOPE);
        if (token == null) {
            throw new CalendarNotConnectedException();
        }
        return token;
    }

    @Override
    @SuppressWarnings("unchecked")
    public List<String> search(String query, int max) {
        String token = token();
        List<String> ids = new ArrayList<>();
        String page = null;
        do {
            String p = page;
            Map<String, Object> body = call(() -> rest.get()
                    .uri(u -> {
                        u.path("/users/me/messages").queryParam("q", query).queryParam("maxResults", Math.min(100, max));
                        if (p != null) {
                            u.queryParam("pageToken", p);
                        }
                        return u.build();
                    })
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                    .retrieve().body(Map.class));
            for (Object m : (List<Object>) body.getOrDefault("messages", List.of())) {
                ids.add((String) ((Map<String, Object>) m).get("id"));
            }
            page = (String) body.get("nextPageToken");
        } while (page != null && ids.size() < max);
        return ids.size() > max ? ids.subList(0, max) : ids;
    }

    @Override
    @SuppressWarnings("unchecked")
    public InboxMessage message(String id) {
        String token = token();
        Map<String, Object> msg = call(() -> rest.get().uri("/users/me/messages/{id}?format=full", id)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token).retrieve().body(Map.class));
        Map<String, Object> payload = (Map<String, Object>) msg.getOrDefault("payload", Map.of());
        String from = "";
        String subject = "";
        String internetId = "";
        boolean fromApp = false;
        StringBuilder to = new StringBuilder();
        for (Object h : (List<Object>) payload.getOrDefault("headers", List.of())) {
            Map<String, Object> header = (Map<String, Object>) h;
            if ("From".equalsIgnoreCase((String) header.get("name"))) {
                from = (String) header.get("value");
            } else if ("Subject".equalsIgnoreCase((String) header.get("name"))) {
                subject = (String) header.get("value");
            } else if ("To".equalsIgnoreCase((String) header.get("name")) || "Bcc".equalsIgnoreCase((String) header.get("name"))) {
                to.append(to.isEmpty() ? "" : ", ").append(header.get("value"));
            } else if ("Message-ID".equalsIgnoreCase((String) header.get("name"))) {
                internetId = (String) header.get("value");
            } else if (MimeMessages.FROM_THE_APP.equalsIgnoreCase((String) header.get("name"))) {
                fromApp = true;
            }
        }
        List<Attachment> attachments = new ArrayList<>();
        StringBuilder text = new StringBuilder();
        StringBuilder html = new StringBuilder();
        walk(payload, attachments, text, html);
        String plain = !text.isEmpty() ? text.toString() : !html.isEmpty() ? plain(html.toString()) : String.valueOf(msg.getOrDefault("snippet", ""));
        Instant at = msg.get("internalDate") instanceof String ms ? Instant.ofEpochMilli(Long.parseLong(ms)) : Instant.now();
        return new InboxMessage(id, internetId, from, to.toString(), subject, plain.length() > 4000 ? plain.substring(0, 4000) : plain, at,
                attachments, fromApp);
    }

    /** The words and link addresses of an email that only has an HTML version. */
    static String plain(String html) {
        return html.replaceAll("(?is)<(style|script|head)\\b.*?</\\1>", " ").replaceAll("(?is)<a\\b[^>]*?href=[\"']([^\"']+)[\"'][^>]*>", " $1 ")
                .replaceAll("(?i)<(br|/p|/div|/tr|/li|/h\\d|blockquote)\\b[^>]*>", "\n").replaceAll("<[^>]*>", " ")
                .replace("&nbsp;", " ").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'")
                .replace("&amp;", "&").replaceAll("[ \\t]+", " ").replaceAll("\\s*\\n\\s*", "\n").strip();
    }

    @SuppressWarnings("unchecked")
    private static void walk(Map<String, Object> part, List<Attachment> attachments, StringBuilder text, StringBuilder html) {
        String name = (String) part.get("filename");
        String mime = String.valueOf(part.getOrDefault("mimeType", ""));
        Map<String, Object> body = (Map<String, Object>) part.getOrDefault("body", Map.of());
        if (name != null && !name.isBlank() && body.get("attachmentId") != null) {
            attachments.add(new Attachment(name, mime, (String) body.get("attachmentId"),
                    ((Number) body.getOrDefault("size", 0)).longValue()));
        } else if ("text/plain".equals(mime) && body.get("data") != null && text.length() < 4000) {
            text.append(new String(Base64.getUrlDecoder().decode((String) body.get("data")), java.nio.charset.StandardCharsets.UTF_8));
        } else if ("text/html".equals(mime) && body.get("data") != null && html.isEmpty()) {
            html.append(new String(Base64.getUrlDecoder().decode((String) body.get("data")), java.nio.charset.StandardCharsets.UTF_8));
        }
        for (Object p : (List<Object>) part.getOrDefault("parts", List.of())) {
            walk((Map<String, Object>) p, attachments, text, html);
        }
    }

    @Override
    @SuppressWarnings("unchecked")
    public byte[] attachment(String messageId, String attachmentId) {
        String token = token();
        Map<String, Object> body = call(() -> rest.get().uri("/users/me/messages/{m}/attachments/{a}", messageId, attachmentId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token).retrieve().body(Map.class));
        return Base64.getUrlDecoder().decode((String) body.get("data"));
    }

    /** Too fast for Gmail: waits and asks again, unless someone is waiting for the page. */
    private <T> T call(java.util.function.Supplier<T> request) {
        for (int paused = 0; ; paused++) {
            try {
                return once(request);
            } catch (TooFast e) {
                if (paused == PAUSES || RequestContextHolder.getRequestAttributes() != null) {
                    throw e;
                }
                try {
                    Thread.sleep(pause.toMillis());
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw e;
                }
            }
        }
    }

    private static final class TooFast extends CalendarException {
        TooFast() {
            super("Gmail limits how many emails can be read in a minute. The rest is read at the next check.");
        }
    }

    private <T> T once(java.util.function.Supplier<T> request) {
        try {
            T result = request.get();
            if (result == null) {
                throw new CalendarException("Gmail returned an empty answer. Please try again.");
            }
            return result;
        } catch (RestClientResponseException e) {
            int status = e.getStatusCode().value();
            GoogleErrors.Details details = GoogleErrors.of(e);
            log.warn("Gmail read failed with HTTP {} ({}): {}", status, details.reason(), details.message());
            if (status == 401 || details.kind() == GoogleErrors.Kind.SCOPE_MISSING) {
                google.forget();
                throw new CalendarNotConnectedException();
            }
            if (details.kind() == GoogleErrors.Kind.API_DISABLED) {
                throw new CalendarException("The Gmail API isn't turned on for this app's Google project. Ask an admin.");
            }
            if (details.kind() == GoogleErrors.Kind.TOO_FAST) {
                throw new TooFast();
            }
            throw new CalendarException("Couldn't read Gmail just now. Please try again.");
        }
    }
}
