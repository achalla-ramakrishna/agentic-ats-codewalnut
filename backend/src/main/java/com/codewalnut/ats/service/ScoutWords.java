package com.codewalnut.ats.service;

import com.codewalnut.ats.domain.Application;

/** INT-61: what Scout writes to candidates itself. The AI interview, the assignment, its reminder and the call have their own emails. */
final class ScoutWords {

    /** template: a key of the emails on the page, so the history shows which one it was. */
    record Mail(String subject, String body, String template) {}

    private ScoutWords() {}

    static Mail of(String kind, Application a) {
        String job = a.getJob().getTitle();
        String hi = "Hi " + first(a.getCandidate().getName()) + ",\n\n";
        String bye = "\n\nBest regards,\nThe CodeWalnut hiring team";
        return switch (kind) {
            case ScoutPlan.ASK_RESUME -> new Mail("Your application for " + job + " at CodeWalnut: please send your résumé",
                    hi + "Thank you for applying for the " + job + " role at CodeWalnut.\n\nTo take it forward, please reply to this email with:\n"
                            + "- your latest résumé (PDF)\n- your notice period, or the day you can join\n\n"
                            + "If it fits the role, the next step is an AI interview of about an hour, which you take in your own time. "
                            + "We keep your application open for " + HiringProcess.limit(HiringProcess.RESUME) + " days." + bye, "resume_request");
            case ScoutPlan.REMIND_CODING -> new Mail("Reminder: your coding assignment for " + job,
                    hi + "A quick reminder: your coding assignment for the " + job + " role is due within a day. Please hand in the link to your pull request "
                            + "with the link in our earlier email.\n\nIf you need more time or have a question, just answer here and tell us the day that works for you."
                            + bye, "remind_coding");
            case ScoutPlan.ASK_ACCESS -> new Mail("Your coding assignment for " + job + ": we can't open the code",
                    hi + "Thank you for handing in your coding assignment for the " + job + " role. We couldn't open the code: the repository seems to be private, "
                            + "or the link has changed.\n\nPlease make the repository public, or answer here with the right link. Please check first that it "
                            + "holds no passwords and nothing that belongs to your employer.\n\nOnce we can open it, we'll review it straight away." + bye, "code_public");
            default -> throw new IllegalArgumentException("No email for " + kind);
        };
    }

    /** INT-65: about the tests they didn't finish; a link that is null isn't about them. until: "Tue 5 Jan, 11:59 PM". */
    static Mail again(Application a, String aiLink, int aiMinutes, String codeLink, int codeHours, String until) {
        String job = a.getJob().getTitle();
        String ai = aiLink == null ? null : "AI interview, about " + aiMinutes + " minutes:\n" + aiLink + "\nSign in with Google as " + a.getCandidate().getEmail()
                + ". The time starts only when you press Start.";
        String code = codeLink == null ? null : "Coding assignment, at most " + codeHours + " hours of work:\n" + codeLink + "\nYou read it and hand in your pull request on that page.";
        String both = ai != null && code != null ? "1. " + ai + "\n\n2. " + code + "\n\nYou can do them in any order." : ai != null ? ai : code;
        String what = ai != null && code != null ? "AI interview and coding assignment" : ai != null ? "AI interview" : "coding assignment";
        return new Mail("Reminder: your " + what + " for " + job, "Hi " + first(a.getCandidate().getName()) + ",\n\nWe haven't received your " + what + " for the " + job
                + " role at CodeWalnut yet, and we'd like to go on with you. " + (ai != null && code != null ? "Both are" : "It is") + " open for you until " + until
                + " (India time).\n\n" + both + "\n\nIf you need more time, or something didn't work, just answer this email.\n\nBest regards,\nThe CodeWalnut hiring team",
                "test_reminder");
    }

    /** What it is about to do; once done it has its name in the log (AutopilotService). */
    static String plan(String kind) {
        return switch (kind) {
            case "SEND_AI_INTERVIEW" -> "Send the AI interview";
            case "SEND_CODING" -> "Send the coding assignment";
            case "REMIND" -> "Remind about the AI interview";
            case "SECOND_CHANCE" -> "Open the AI interview again";
            case "FLAG" -> "Ask a person to look";
            case ScoutPlan.ASK_RESUME -> "Ask for the résumé";
            case ScoutPlan.MAKE_RESUME -> "Make an ATS Generated résumé, then send the AI interview";
            case ScoutPlan.REMIND_CODING -> "Remind about the coding assignment";
            case ScoutPlan.REOPEN -> "Remind, and open the tests again";
            case ScoutPlan.ASK_ACCESS -> "Ask to open up the code";
            case ScoutPlan.REVIEW_CODE -> "Have the code scored";
            case ScoutPlan.ASK_FOR_CALL -> "Ask for times for the 15 min call";
            case ScoutPlan.BOOK_CALL -> "Book the 15 min call";
            case ScoutPlan.HOLD -> "Move to the talent pool";
            case ScoutPlan.BACK -> "Take back from hold";
            default -> AutopilotService.kindLabel(kind);
        };
    }

    /** Why it does this, for the list before Scout is on: "résumé match 62%", "AI interview 44, below 60". Null where the step says it all. */
    static String why(AutopilotService.Step s) {
        if (ScoutPlan.HOLD.equals(s.kind()) || "FLAG".equals(s.kind())) {
            return s.detail().replaceFirst("^Needs a person: ", "");
        }
        int open = s.detail().indexOf('(');
        return open < 0 || !s.detail().endsWith(")") ? null : s.detail().substring(open + 1, s.detail().length() - 1);
    }

    private static String first(String name) {
        return name == null || name.isBlank() ? "there" : name.strip().split("\\s+")[0];
    }
}
