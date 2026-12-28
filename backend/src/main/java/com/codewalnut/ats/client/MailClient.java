package com.codewalnut.ats.client;

import java.util.List;

/**
 * Sends an email from the signed-in staff member's own Gmail (ADR-0006). The only way the app
 * sends email. Replies go to their inbox.
 */
public interface MailClient {

    record Status(boolean available, boolean connected) {}

    /** Plain text, with files if there are any. {@code to} and {@code cc} are always addresses the server looked up, never user input. */
    record Email(String to, String subject, String body, List<Attachment> attachments, List<String> cc) {

        public Email(String to, String subject, String body) {
            this(to, subject, body, List.of());
        }

        public Email(String to, String subject, String body, List<Attachment> attachments) {
            this(to, subject, body, attachments, List.of());
        }
    }

    record Attachment(String fileName, String contentType, byte[] content) {}

    Status status();

    /**
     * @return the provider's message id
     * @throws CalendarNotConnectedException when the user hasn't connected Google (or access expired)
     */
    String send(Email email);
}
