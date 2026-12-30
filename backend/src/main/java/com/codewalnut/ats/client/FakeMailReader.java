package com.codewalnut.ats.client;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Stand-in inbox for dev, demo and tests. */
public class FakeMailReader implements MailReader {

    private final Map<String, InboxMessage> messages = new LinkedHashMap<>();
    private final java.util.Set<String> sent = new java.util.HashSet<>();
    private final Map<String, byte[]> files = new LinkedHashMap<>();
    private volatile boolean connected = true;

    @Override
    public boolean connected() {
        return connected;
    }

    @Override
    public synchronized List<String> search(String query, int max) {
        if (!connected) {
            throw new CalendarNotConnectedException();
        }
        boolean mine = query.startsWith("in:sent");
        List<String> ids = new ArrayList<>(messages.keySet().stream().filter(id -> sent.contains(id) == mine).toList());
        java.util.Collections.reverse(ids);
        return ids.stream().limit(max).toList();
    }

    @Override
    public synchronized InboxMessage message(String id) {
        return messages.get(id);
    }

    @Override
    public synchronized byte[] attachment(String messageId, String attachmentId) {
        return files.get(messageId + "/" + attachmentId);
    }

    /** Adds a message with one attachment per (fileName, bytes) pair. */
    public void add(String id, String from, String subject, String text, Map<String, byte[]> attachments) {
        add(id, from, subject, text, Instant.now(), attachments);
    }

    /** One the connected account sent itself. */
    public synchronized void addSent(String id, String to, String subject, String text, Instant at) {
        sent.add(id);
        messages.put(id, new InboxMessage(id, "<" + id + ">", "", to, subject, text, at, List.of(), false));
    }

    /** One the app sent through the connected account. */
    public synchronized void addSentByApp(String id, String to, String subject, String text, Instant at) {
        sent.add(id);
        messages.put(id, new InboxMessage(id, "<" + id + ">", "", to, subject, text, at, List.of(), true));
    }

    /** One the app sent through a colleague's account, with this mailbox copied (INT-58). */
    public synchronized void addCopyFromApp(String id, String from, String subject, String text, Map<String, byte[]> attachments) {
        add(id, from, subject, text, attachments);
        InboxMessage m = messages.get(id);
        messages.put(id, new InboxMessage(id, m.internetId(), from, m.to(), subject, text, m.at(), m.attachments(), true));
    }

    public synchronized void add(String id, String from, String subject, String text, Instant at, Map<String, byte[]> attachments) {
        List<Attachment> list = new ArrayList<>();
        int i = 0;
        for (Map.Entry<String, byte[]> e : attachments.entrySet()) {
            String att = "att" + i++;
            files.put(id + "/" + att, e.getValue());
            String name = e.getKey();
            list.add(new Attachment(name, name.endsWith(".pdf") ? "application/pdf" : "application/octet-stream", att, e.getValue().length));
        }
        messages.put(id, new InboxMessage(id, "<" + subject.hashCode() + "." + from + ">", from, "", subject, text, at, list, false));
    }

    public synchronized void clear() {
        messages.clear();
        sent.clear();
        files.clear();
    }

    public void setConnected(boolean connected) {
        this.connected = connected;
    }
}
