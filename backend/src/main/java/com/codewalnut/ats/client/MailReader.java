package com.codewalnut.ats.client;

import java.util.List;

/**
 * PIPE-50: reads the inbox of the Autopilot's connected Google account (scope {@code gmail.readonly}, granted only when
 * someone ticks "also read its inbox" while connecting it), run inside {@code GoogleAccess.actingAs}.
 */
public interface MailReader {

    /** The current token may read the inbox. */
    boolean connected();

    /** Message ids matching a Gmail search, newest first. Throws CalendarNotConnectedException when not connected. */
    List<String> search(String query, int max);

    InboxMessage message(String id);

    byte[] attachment(String messageId, String attachmentId);

    record Attachment(String fileName, String mimeType, String attachmentId, long size) {}

    /** internetId: the RFC Message-ID header, the same in every mailbox that got the email (blank if missing). */
    record InboxMessage(String id, String internetId, String from, String subject, String text, List<Attachment> attachments) {}
}
