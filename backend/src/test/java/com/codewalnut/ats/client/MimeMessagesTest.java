package com.codewalnut.ats.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import org.junit.jupiter.api.Test;

class MimeMessagesTest {

    @Test
    void subjectCannotInjectHeaders() {
        String mime = MimeMessages.of(new MailClient.Email("a@example.com", "Hi\r\nBcc: evil@example.com", "body"));

        String headers = mime.substring(0, mime.indexOf("\r\n\r\n"));
        assertThat(headers).doesNotContain("Bcc:");
        assertThat(headers.lines().map(l -> l.substring(0, l.indexOf(':'))))
                .containsExactly("To", "Subject", MimeMessages.FROM_THE_APP, "MIME-Version", "Content-Type", "Content-Transfer-Encoding");
        String encoded = headers.lines().filter(l -> l.startsWith("Subject:")).findFirst().orElseThrow();
        String subject = new String(Base64.getDecoder().decode(encoded.replace("Subject: =?UTF-8?B?", "").replace("?=", "")),
                StandardCharsets.UTF_8);
        assertThat(subject).isEqualTo("Hi Bcc: evil@example.com");
    }

    @Test
    void recipientMustBeOneSafeAddress() {
        for (String bad : new String[] {"a@example.com, b@example.com", "a@example.com\r\nBcc: x@y.z", "Name <a@example.com>", "nope"}) {
            assertThatThrownBy(() -> MimeMessages.of(new MailClient.Email(bad, "s", "b")))
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }

    /** INT-58 */
    @Test
    void peopleAreCopiedAndOnlySafeAddresses() {
        String mime = MimeMessages.of(new MailClient.Email("a@example.com", "s", "b", java.util.List.of(), java.util.List.of("b@example.com", "c@example.com")));
        assertThat(mime.substring(0, mime.indexOf("\r\n\r\n")).lines()).contains("To: a@example.com", "Cc: b@example.com, c@example.com");
        assertThat(MimeMessages.of(new MailClient.Email("a@example.com", "s", "b"))).doesNotContain("Cc:");
        for (String bad : new String[] {"b@example.com, x@y.z", "b@example.com\r\nBcc: x@y.z", "nope"}) {
            assertThatThrownBy(() -> MimeMessages.of(new MailClient.Email("a@example.com", "s", "b", java.util.List.of(), java.util.List.of(bad))))
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Test
    void filesGoWithTheTextAndTheirNamesCannotInjectHeaders() {
        String mime = MimeMessages.of(new MailClient.Email("a@example.com", "s", "Hello", java.util.List.of(
                new MailClient.Attachment("Résumé \"Asha\".pdf", "application/pdf", "%PDF-1".getBytes(StandardCharsets.UTF_8)),
                new MailClient.Attachment("x\r\nBcc: evil@example.com", "text/html\r\nBcc: evil@example.com", new byte[] {1, 2}))));

        String boundary = mime.replaceAll("(?s).*boundary=\"([^\"]+)\".*", "$1");
        String[] parts = mime.split("--" + boundary);
        assertThat(parts).hasSize(5);
        assertThat(parts[0]).contains("Content-Type: multipart/mixed");
        assertThat(parts[1]).contains("text/plain").contains(Base64.getEncoder().encodeToString("Hello".getBytes(StandardCharsets.UTF_8)));
        assertThat(parts[2]).contains("Content-Type: application/pdf\r\n", "filename=\"R_sum_ _Asha_.pdf\"",
                "filename*=UTF-8''R%C3%A9sum%C3%A9%20_Asha_.pdf", Base64.getEncoder().encodeToString("%PDF-1".getBytes(StandardCharsets.UTF_8)));
        assertThat(parts[3]).contains("Content-Type: application/octet-stream\r\n");
        assertThat(mime.lines()).noneMatch(l -> l.startsWith("Bcc:"));
        assertThat(parts[4]).isEqualTo("--\r\n");
    }

    @Test
    void bodyIsUtf8Base64() {
        String mime = MimeMessages.of(new MailClient.Email("a@example.com", "s", "Namaste 🙏\nLine two"));
        String body = mime.substring(mime.indexOf("\r\n\r\n") + 4).replace("\r\n", "");
        assertThat(new String(Base64.getDecoder().decode(body), StandardCharsets.UTF_8)).isEqualTo("Namaste 🙏\r\nLine two");
    }

    /** PIPE-68 */
    @Test
    void aLayoutGoesNextToTheText() {
        String mime = MimeMessages.of(new MailClient.Email("a@example.com", "s", "Plain", java.util.List.of(), java.util.List.of(), "<p>Laid out ✓</p>"));
        String boundary = mime.replaceAll("(?s).*multipart/alternative; boundary=\"([^\"]+)\".*", "$1");
        String[] parts = mime.split("--" + java.util.regex.Pattern.quote(boundary));
        assertThat(parts).hasSize(4);
        assertThat(content(parts[1])).isEqualTo("Plain");
        assertThat(parts[2]).contains("Content-Type: text/html; charset=UTF-8");
        assertThat(content(parts[2])).isEqualTo("<p>Laid out ✓</p>");
    }

    private static String content(String part) {
        return new String(Base64.getMimeDecoder().decode(part.substring(part.indexOf("\r\n\r\n"))), StandardCharsets.UTF_8);
    }
}
