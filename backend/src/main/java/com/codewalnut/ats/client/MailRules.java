package com.codewalnut.ats.client;

import java.util.List;
import java.util.Locale;

/** PIPE-50: the built-in reading of an email when no model is available (or the model fails). */
public final class MailRules {

    private MailRules() {}

    public static boolean recapSender(String from, String subject) {
        String f = from == null ? "" : from.toLowerCase(Locale.ROOT);
        String s = subject == null ? "" : subject.toLowerCase(Locale.ROOT);
        return f.contains("fathom") || f.contains("gemini-notes") || f.contains("meet-recordings") || f.contains("meetings-noreply")
                || s.startsWith("notes:") || s.contains("meeting recap") || s.contains("recap of");
    }

    public static InterviewAgent.MailRead read(String from, String subject, String text, List<String> attachmentNames) {
        String all = ((subject == null ? "" : subject) + "\n" + (text == null ? "" : text)).toLowerCase(Locale.ROOT);
        if (recapSender(from, subject)) {
            return new InterviewAgent.MailRead("MEETING_RECAP", "OTHER", "", firstLine(text));
        }
        boolean cv = attachmentNames.stream().anyMatch(n -> n.toLowerCase(Locale.ROOT).matches(".*\\.(pdf|docx?)$"))
                && all.matches("(?s).*\\b(resume|résumé|cv|curriculum|apply|application|applying|interested)\\b.*");
        if (cv) {
            return new InterviewAgent.MailRead("RESUME", "OTHER", "", "Sent a résumé");
        }
        String intent = all.matches("(?s).*\\b(withdraw|not interested|no longer interested|accepted (an|another) offer|other offer)\\b.*") ? "WITHDRAWN"
                : all.matches("(?s).*\\b(more time|extend|extension|extra (day|days|time)|couple of days|few more days|deadline)\\b.*") ? "NEEDS_MORE_TIME"
                : all.matches("(?s).*\\b(reschedule|another time|not available|can we move|different time|postpone)\\b.*") ? "RESCHEDULE"
                : all.contains("?") ? "QUESTION" : "OTHER";
        return new InterviewAgent.MailRead("REPLY", intent, "", firstLine(text));
    }

    private static String firstLine(String text) {
        if (text == null) {
            return "";
        }
        String t = text.strip().replaceAll("\\s+", " ");
        return t.length() > 200 ? t.substring(0, 200) + "…" : t;
    }
}
