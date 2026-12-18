package com.codewalnut.ats.client;

import java.util.List;

/** Stand-in for dev, demo and tests: off unless a test switches it on. */
public class FakeSpeechToText implements SpeechToText {

    private volatile String reply;

    @Override
    public boolean enabled() {
        return reply != null;
    }

    @Override
    public String transcribe(byte[] oggOpus, List<String> phrases) {
        return reply == null ? "" : reply;
    }

    /** null switches it off. */
    public void setReply(String reply) {
        this.reply = reply;
    }
}
