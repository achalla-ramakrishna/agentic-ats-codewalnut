package com.codewalnut.ats.client;

import java.util.List;

/** AINT-41: speech-to-text for recorded answers (Google Speech-to-Text in production). */
public interface SpeechToText {

    boolean enabled();

    /**
     * Transcribes mono Ogg Opus audio (48 kHz). phrases: words likely to be said (technical terms, names) to bias
     * recognition. Returns the text, or "" when nothing was recognised. Throws CalendarException on a failure.
     */
    String transcribe(byte[] oggOpus, List<String> phrases);

    /** AINT-42: the text and how sure the service was (0..1, null when it doesn't say). */
    record Result(String text, Double confidence) {}

    default Result transcribeWithConfidence(byte[] oggOpus, List<String> phrases) {
        return new Result(transcribe(oggOpus, phrases), null);
    }

    /** No transcription configured: the browser's transcript is kept. */
    SpeechToText NONE = new SpeechToText() {
        @Override
        public boolean enabled() {
            return false;
        }

        @Override
        public String transcribe(byte[] oggOpus, List<String> phrases) {
            return "";
        }
    };
}
