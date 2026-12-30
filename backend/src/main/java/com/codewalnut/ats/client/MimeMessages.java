package com.codewalnut.ats.client;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.UUID;
import java.util.regex.Pattern;

/** Builds a minimal RFC 5322 message, plain text with or without a layout and files, safe against header injection. */
final class MimeMessages {

    private static final Pattern SAFE_ADDRESS = Pattern.compile("^[^@\\s,;<>\"()\\\\]+@[^@\\s,;<>\"()\\\\]+$");

    private static final Pattern MIME_TYPE = Pattern.compile("^[\\w.+-]+/[\\w.+-]+$");

    /** Marks an email the app sent, so reading the mailbox it left from doesn't take it for one somebody wrote (PIPE-61). */
    static final String FROM_THE_APP = "X-ATS-Grove";

    private MimeMessages() {}

    static String of(MailClient.Email email) {
        if (email.to() == null || !SAFE_ADDRESS.matcher(email.to()).matches()) {
            throw new IllegalArgumentException("email: the candidate's email address isn't valid");
        }
        if (email.cc().stream().anyMatch(c -> !SAFE_ADDRESS.matcher(c).matches())) {
            throw new IllegalArgumentException("cc: one of the addresses to copy isn't valid");
        }
        String subject = email.subject() == null ? "" : email.subject().replaceAll("[\\r\\n\\t]+", " ").trim();
        String body = email.body() == null ? "" : email.body().replace("\r\n", "\n").replace("\n", "\r\n");
        String text = part("text/plain", body);
        if (email.html() != null) {
            String either = "alt-" + UUID.randomUUID();
            text = "Content-Type: multipart/alternative; boundary=\"" + either + "\"\r\n\r\n"
                    + "--" + either + "\r\n" + text + "--" + either + "\r\n" + part("text/html", email.html()) + "--" + either + "--\r\n";
        }
        String head = "To: " + email.to() + "\r\n"
                + (email.cc().isEmpty() ? "" : "Cc: " + String.join(", ", email.cc()) + "\r\n")
                + "Subject: =?UTF-8?B?" + base64(subject) + "?=\r\n"
                + FROM_THE_APP + ": 1\r\n"
                + "MIME-Version: 1.0\r\n";
        if (email.attachments().isEmpty()) {
            return head + text;
        }
        String boundary = "ats-" + UUID.randomUUID();
        StringBuilder all = new StringBuilder(head).append("Content-Type: multipart/mixed; boundary=\"").append(boundary).append("\"\r\n\r\n")
                .append("--").append(boundary).append("\r\n").append(text);
        for (MailClient.Attachment a : email.attachments()) {
            all.append("--").append(boundary).append("\r\n").append(file(a));
        }
        return all.append("--").append(boundary).append("--\r\n").toString();
    }

    private static String part(String type, String content) {
        return "Content-Type: " + type + "; charset=UTF-8\r\n"
                + "Content-Transfer-Encoding: base64\r\n"
                + "\r\n"
                + lines(content.getBytes(StandardCharsets.UTF_8));
    }

    private static String file(MailClient.Attachment a) {
        String name = a.fileName() == null ? "file" : a.fileName().replaceAll("[\\p{Cntrl}\"\\\\/]+", "_");
        String type = a.contentType() != null && MIME_TYPE.matcher(a.contentType()).matches() ? a.contentType() : "application/octet-stream";
        return "Content-Type: " + type + "\r\n"
                + "Content-Disposition: attachment; filename=\"" + name.replaceAll("[^\\x20-\\x7E]", "_") + "\"; filename*=UTF-8''"
                + URLEncoder.encode(name, StandardCharsets.UTF_8).replace("+", "%20").replace("*", "%2A") + "\r\n"
                + "Content-Transfer-Encoding: base64\r\n"
                + "\r\n"
                + lines(a.content());
    }

    private static String lines(byte[] content) {
        return Base64.getMimeEncoder(76, new byte[] {'\r', '\n'}).encodeToString(content) + "\r\n";
    }

    private static String base64(String text) {
        return Base64.getEncoder().encodeToString(text.getBytes(StandardCharsets.UTF_8));
    }
}
