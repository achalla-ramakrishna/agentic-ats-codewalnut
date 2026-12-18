package com.codewalnut.ats.client;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Stand-in inbox for dev, demo and tests. */
public class FakeMailReader implements MailReader {

    private final Map<String, InboxMessage> messages = new LinkedHashMap<>();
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
        List<String> ids = new ArrayList<>(messages.keySet());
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
    public synchronized void add(String id, String from, String subject, String text, Map<String, byte[]> attachments) {
        List<Attachment> list = new ArrayList<>();
        int i = 0;
        for (Map.Entry<String, byte[]> e : attachments.entrySet()) {
            String att = "att" + i++;
            files.put(id + "/" + att, e.getValue());
            String name = e.getKey();
            list.add(new Attachment(name, name.endsWith(".pdf") ? "application/pdf" : "application/octet-stream", att, e.getValue().length));
        }
        messages.put(id, new InboxMessage(id, "<" + subject.hashCode() + "." + from + ">", from, subject, text, list));
    }

    public synchronized void clear() {
        messages.clear();
        files.clear();
    }

    public void setConnected(boolean connected) {
        this.connected = connected;
    }
}
