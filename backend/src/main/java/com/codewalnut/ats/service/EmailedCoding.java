package com.codewalnut.ats.service;

import com.codewalnut.ats.client.MailReader;
import com.codewalnut.ats.domain.AppUser;
import com.codewalnut.ats.domain.Application;
import com.codewalnut.ats.domain.Candidate;
import com.codewalnut.ats.dto.HiringSyncDtos.Change;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * ASMT-57: coding assignments sent from the connected mailbox by hand, and work handed in by replying to them. Plain rules, no AI:
 * the links and the words our emails use. It only records; nobody is emailed.
 */
@Component
@RequiredArgsConstructor
class EmailedCoding {

    /** Sent by the connected account; {@link #template} looks closer. */
    static final String SENT = "in:sent (greenfield OR brownfield OR \"coding exercise\" OR \"coding assignment\" OR \"coding challenge\""
            + " OR \"technical assessment\")";

    /** What the app's own email is called ({@link TakeHomeService#send}); those are recorded when they are sent. */
    private static final String FROM_THE_APP = "coding assignment from codewalnut:";
    private static final Pattern OUR_REPO = Pattern.compile("(?i)github\\.com/CW-Codewalnut/codewalnut-catalog-(greenfield|brownfield|repair)");
    private static final Pattern ASSIGNMENT = Pattern.compile("\\b(coding (exercise|assignment|challenge)|technical assessment)\\b");
    private static final Pattern ABOUT_ONE = Pattern.compile("\\b(feedback|review|results?|received|submission|reminder|ready for)\\b");
    private static final Pattern REPLY = Pattern.compile("^\\s*(re|fwd?|aw)\\s*:.*", Pattern.DOTALL);
    private static final Pattern LINK = Pattern.compile("(?i)https?://(?:www\\.)?github\\.com/([\\w.-]+)/([\\w.-]+?)(?:\\.git)?(/pull/\\d+)?(?=[/\\s<>()\\[\\]\"',;]|\\.?\\s|\\.?$)");
    private static final Pattern THE_WORK = Pattern.compile("(?i)greenfield|brownfield|catalog|codewalnut|search");
    private static final Pattern SAYS_SO = Pattern.compile("(?i)\\b(assignment|exercise|challenge|greenfield|brownfield|assessment|submission|submitted|submitting|solution)\\b");
    private static final Pattern ADDRESS = Pattern.compile("[^\\s<>,;\"]+@[^\\s<>,;\"]+");

    private final CandidateMatch match;
    private final TakeHomeService takeHomes;

    /** An email of ours: records the assignment for each candidate it went to. */
    List<Change> sent(AppUser actor, MailReader.InboxMessage m) {
        String template = template(m.subject(), m.text());
        if (template == null) {
            return List.of();
        }
        List<Change> changes = new ArrayList<>();
        Matcher to = ADDRESS.matcher(m.to() == null ? "" : m.to());
        while (to.find()) {
            Candidate c = match.candidate(to.group());
            Application app = c == null ? null : CandidateMatch.best(match.applications(c), m.subject());
            if (app != null && takeHomes.sentByEmail(actor, app, match.applications(c), template, m.at())) {
                changes.add(Change.of("CODING_SENT", c.getName() + " was sent the coding assignment by email.", app.getId()));
            }
        }
        return changes;
    }

    /** A candidate's email: records the pull request or repository in it if they were sent an assignment. Null: nothing new. */
    Change handedIn(AppUser actor, MailReader.InboxMessage m, Candidate candidate) {
        String url = work(m.subject(), m.text());
        Application app = url == null ? null : takeHomes.handedInByEmail(actor, match.applications(candidate), url, m.at());
        return app == null ? null : Change.of("CODING_IN", candidate.getName() + " handed in the coding assignment by email.", app.getId());
    }

    /** Which assignment an email of ours carries; null when it carries none, or the app sent it. */
    static String template(String subject, String text) {
        String s = subject == null ? "" : subject.toLowerCase(Locale.ROOT);
        String own = written(text);
        if (s.startsWith(FROM_THE_APP)) {
            return null;
        }
        Matcher repo = OUR_REPO.matcher(own);
        String linked = repo.find() ? repo.group(1).toLowerCase(Locale.ROOT) : null;
        boolean named = !REPLY.matcher(s).matches() && ASSIGNMENT.matcher(s).find() && !ABOUT_ONE.matcher(s).find();
        if (linked == null && !named) {
            return null;
        }
        boolean repair = s.contains("brownfield") || (linked != null && !linked.equals("greenfield"));
        return repair ? "REPAIR" : "GREENFIELD";
    }

    /**
     * The work a candidate's email links to: a pull request, else their repository when the email is about the assignment. Links in
     * what they quote from us, and our own repositories, don't count.
     */
    static String work(String subject, String text) {
        String own = written(text);
        String repository = null;
        Matcher l = LINK.matcher(own);
        while (l.find()) {
            String url = "https://github.com/" + l.group(1) + "/" + l.group(2);
            if (l.group(3) != null) {
                return url + l.group(3);
            }
            if (!"CW-Codewalnut".equalsIgnoreCase(l.group(1))
                    && (repository == null || (!THE_WORK.matcher(repository).find() && THE_WORK.matcher(l.group(2)).find()))) {
                repository = url;
            }
        }
        boolean aboutIt = SAYS_SO.matcher(own).find() || ASSIGNMENT.matcher((subject == null ? "" : subject).toLowerCase(Locale.ROOT)).find();
        return aboutIt ? repository : null;
    }

    /** A reply to an email that carried an assignment. */
    static boolean answersOurs(String subject) {
        String s = subject == null ? "" : subject.toLowerCase(Locale.ROOT);
        return REPLY.matcher(s).matches() && (ASSIGNMENT.matcher(s).find() || THE_WORK.matcher(s).find());
    }

    /** What the sender wrote themselves, without the email they reply to. */
    static String written(String text) {
        if (text == null) {
            return "";
        }
        String t = text.replace("\r", "");
        Matcher quote = Pattern.compile("(?m)^(On .{5,200}\\n?.{0,200}wrote:|-{2,} ?(Original|Forwarded) [Mm]essage.*|_{10,})\\s*$").matcher(t);
        if (quote.find()) {
            t = t.substring(0, quote.start());
        }
        return t.replaceAll("(?m)^\\s*>.*$", "");
    }
}
