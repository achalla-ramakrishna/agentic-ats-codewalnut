package com.codewalnut.ats.client;

import java.time.Instant;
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

    /**
     * internetId: the RFC Message-ID header, the same in every mailbox that got the email (blank if missing). to: everyone it was
     * sent to, as in its To and Bcc headers. at: when it was sent. fromApp: this app sent it, nobody wrote it by hand.
     */
    record InboxMessage(String id, String internetId, String from, String to, String subject, String text, Instant at,
            List<Attachment> attachments, boolean fromApp) {}
}
