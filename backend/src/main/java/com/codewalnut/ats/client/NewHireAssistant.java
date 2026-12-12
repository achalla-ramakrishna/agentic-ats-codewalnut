package com.codewalnut.ats.client;

import java.util.List;
import java.util.Map;

/**
 * Helps a new hire through onboarding without forms (ONB-11, ONB-16, ADR-0037): reads what they upload or write into
 * the fields a task asks for, and answers their questions from the handbook and their own packet. Advisory: the
 * new hire confirms every value before it is saved.
 */
public interface NewHireAssistant {

    /** A text field to fill; type is TEXT, LONG_TEXT or DATE (dates as yyyy-MM-dd). */
    record Field(String key, String label, String hint, String type) {}

    /** A document the task asks for. */
    record DocumentSlot(String key, String label) {}

    record Upload(String fileName, String contentType, byte[] data) {}

    /** Values by field key (only keys that were asked for), the document slot the upload looks like, and a note. */
    record Reading(Map<String, String> values, String documentKey, String note) {}

    record Article(String id, String title, String body) {}

    record Turn(boolean fromNewHire, String text) {}

    /** sourceIds name articles (or "packet") the answer came from; confident false when it isn't in them. */
    record Answer(String text, List<String> sourceIds, boolean confident) {}

    /** True when Claude does the work; false for the built-in fallback, which only spots simple patterns. */
    boolean usesAi();

    String model();

    /**
     * @param upload the file the new hire dropped, or null
     * @param text what they wrote, or null
     */
    Reading read(String taskTitle, List<Field> fields, List<DocumentSlot> documents, Upload upload, String text);

    /** @param facts the new hire's own packet, in plain text (joining date, tasks, who does what) */
    Answer answer(String facts, List<Article> articles, List<Turn> history, String question);
}
