package com.codewalnut.ats.service;

import com.codewalnut.ats.client.AutopilotGoogle;
import com.codewalnut.ats.client.InterviewAgent;
import com.codewalnut.ats.client.MailClient;
import com.codewalnut.ats.client.MailReader;
import com.codewalnut.ats.client.MailRules;
import com.codewalnut.ats.domain.AppUser;
import com.codewalnut.ats.domain.Application;
import com.codewalnut.ats.domain.AssessmentInvite;
import com.codewalnut.ats.domain.AutopilotAction;
import com.codewalnut.ats.domain.AutopilotMail;
import com.codewalnut.ats.domain.AutopilotSetting;
import com.codewalnut.ats.domain.Candidate;
import com.codewalnut.ats.domain.DocumentKind;
import com.codewalnut.ats.domain.JobOpening;
import com.codewalnut.ats.domain.JobStatus;
import com.codewalnut.ats.dto.HiringSyncDtos.Change;
import com.codewalnut.ats.repository.AppUserRepository;
import com.codewalnut.ats.repository.ApplicationRepository;
import com.codewalnut.ats.repository.AssessmentInviteRepository;
import com.codewalnut.ats.repository.AutopilotAccountRepository;
import com.codewalnut.ats.repository.AutopilotActionRepository;
import com.codewalnut.ats.repository.AutopilotMailRepository;
import com.codewalnut.ats.repository.AutopilotSettingRepository;
import com.codewalnut.ats.repository.CandidateDocumentRepository;
import com.codewalnut.ats.repository.CandidateRepository;
import com.codewalnut.ats.repository.JobOpeningRepository;
import com.codewalnut.ats.security.AccessPolicy;
import com.codewalnut.ats.security.Capability;
import com.codewalnut.ats.security.CompanyContext;
import com.codewalnut.ats.security.Members;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.InputStream;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

/**
 * PIPE-50 (ADR-0047): the Autopilot reads its connected account's inbox (only when that account granted
 * {@code gmail.readonly}) with every hiring check (PIPE-60) and acts on what is safe:
 * <ul>
 *   <li>what somebody wrote to a candidate from this mailbox, and what the candidate answered, go onto their candidate page as
 *       communication notes (PIPE-61); asking for more time extends their open
 *       Coffee Chat / AI interview by 2 days (once) and tells them, if the Autopilot is on for their opening; wanting to
 *       withdraw is flagged, never acted on;</li>
 *   <li>coding assignments sent from this mailbox, and work handed in by email, are recorded (ASMT-57);</li>
 *   <li>a Fathom or Google Meet recap is matched to the candidate by name and saved as a note;</li>
 *   <li>an emailed CV is imported into the open opening its subject names.</li>
 * </ul>
 * Each email is handled once. The AI only sees emails from known people, recaps and ones with attachments.
 */
@Slf4j
@Service
public class AutopilotInbox {

    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    private static final Pattern ADDRESS = Pattern.compile("<?([^<>\\s]+@[^<>\\s]+)>?\\s*$");
    private static final Pattern LINK = Pattern.compile("https://(fathom\\.video|meet\\.google\\.com|docs\\.google\\.com)/\\S+");
    private static final Pattern FATHOM = Pattern.compile("https://fathom\\.video/[^\\s<>\"')\\]]+");
    private static final String INBOX = " -in:sent -in:chats -category:promotions -category:social";
    /** New emails are read from the last days; work that was handed in is looked for a little further back. */
    private static final int DAYS = 3;
    private static final Pattern CV_NAME = Pattern.compile("(?i)r[eé]sum[eé]|(?<![a-z])cv(?![a-z])|curriculum|bio-?data");
    private static final Pattern NOT_A_CV = Pattern.compile("(?i)aadha?ar|\\bpan\\b|passport|licen[cs]e|payslip|salary|offer|letter|certificate|marksheet|statement");
    private static final int LONGEST = 14;
    /** The rest waits for the next check. */
    private static final int AT_ONCE = 200;
    /** Our own emails, and older ones that weren't about hiring: only remembered so each is read once; not shown. */
    private static final String QUIET = "SENT";

    private final AutopilotGoogle google;
    private final MailReader reader;
    private final MailClient mail;
    private final InterviewAgent agent;
    private final AutopilotEngine engine;
    private final AutopilotMailRepository mails;
    private final AutopilotAccountRepository accounts;
    private final AutopilotSettingRepository hiringSettings;
    private final AutopilotActionRepository hiringActions;
    private final CandidateRepository candidates;
    private final ApplicationRepository applications;
    private final AssessmentInviteRepository invites;
    private final AssessmentInviteService inviteService;
    private final JobOpeningRepository jobs;
    private final TrackerService tracker;
    private final ResumeIntelligenceService resumes;
    private final AppUserRepository users;
    private final Members members;
    private final AccessPolicy accessPolicy;
    private final com.codewalnut.ats.repository.InterviewRepository interviews;
    private final EmailedCoding coding;
    private final EmailNotes notes;
    private final DocumentService documents;
    private final CandidateDocumentRepository files;
    private final java.util.Set<UUID> reading = java.util.concurrent.ConcurrentHashMap.newKeySet();

    public AutopilotInbox(AutopilotGoogle google, MailReader reader, MailClient mail, InterviewAgent agent, AutopilotEngine engine,
            AutopilotMailRepository mails, AutopilotAccountRepository accounts, AutopilotSettingRepository hiringSettings,
            AutopilotActionRepository hiringActions, CandidateRepository candidates, ApplicationRepository applications,
            AssessmentInviteRepository invites, AssessmentInviteService inviteService, JobOpeningRepository jobs, TrackerService tracker,
            ResumeIntelligenceService resumes, AppUserRepository users, Members members, AccessPolicy accessPolicy,
            com.codewalnut.ats.repository.InterviewRepository interviews, EmailedCoding coding, EmailNotes notes,
            DocumentService documents, CandidateDocumentRepository files) {
        this.notes = notes;
        this.documents = documents;
        this.files = files;
        this.interviews = interviews;
        this.coding = coding;
        this.google = google;
        this.reader = reader;
        this.mail = mail;
        this.agent = agent;
        this.engine = engine;
        this.mails = mails;
        this.accounts = accounts;
        this.hiringSettings = hiringSettings;
        this.hiringActions = hiringActions;
        this.candidates = candidates;
        this.applications = applications;
        this.invites = invites;
        this.inviteService = inviteService;
        this.jobs = jobs;
        this.tracker = tracker;
        this.resumes = resumes;
        this.users = users;
        this.members = members;
        this.accessPolicy = accessPolicy;
    }

    public record Result(int read, int acted, String message) {}

    public record Item(String from, String subject, String kind, String outcome, Instant at) {}

    public List<Item> recent(AppUser actor) {
        accessPolicy.require(actor, Capability.MANAGE_JOBS);
        return mails.findTop50ByKindNotOrderByCreatedAtDesc(QUIET).stream()
                .map(m -> new Item(m.getFromEmail(), m.getSubject(), m.getKind(), m.getOutcome(), m.getCreatedAt())).toList();
    }

    public boolean canRead() {
        return google.canRead();
    }

    public Result readNow(AppUser actor, String base) {
        accessPolicy.require(actor, Capability.MANAGE_JOBS);
        return read(base, 0, new ArrayList<>());
    }

    /**
     * Reads new mail for the current company, one reader at a time. days: how far back at least; changes: gets what is worth telling
     * the hiring team. Quietly does nothing unless the account may be read.
     */
    Result read(String base, int days, List<Change> changes) {
        UUID company = CompanyContext.current().orElse(CompanyContext.ROOT);
        if (!reading.add(company)) {
            return new Result(0, 0, "The inbox is being read right now.");
        }
        try {
            return readAll(base, Math.max(DAYS, Math.min(LONGEST, days)), changes);
        } finally {
            reading.remove(company);
        }
    }

    private Result readAll(String base, int days, List<Change> changes) {
        if (!google.canRead()) {
            return new Result(0, 0, "The Autopilot's account hasn't allowed reading its inbox. Connect it again with “also read its inbox” ticked.");
        }
        AppUser hiring = hiringOwner();
        if (hiring == null) {
            return new Result(0, 0, "Nobody who can manage openings connected this account. Connect it again.");
        }
        String self = Optional.ofNullable(google.accountEmail()).orElse("").toLowerCase(Locale.ROOT);
        String link = engine.baseUrl(base);
        int[] counts = new int[2];
        Instant answerable = Instant.now().minus(Duration.ofDays(DAYS));
        engine.asAccount(() -> {
            sent(hiring, EmailedCoding.SENT, changes);
            sent(hiring, "in:sent -in:chats", changes);
            older(hiring, "github -from:github.com ", days, changes);
            older(hiring, "", days, changes);
            for (String id : unread("newer_than:" + days + "d" + INBOX)) {
                MailReader.InboxMessage m = reader.message(id);
                if (m == null) {
                    continue;
                }
                counts[0]++;
                String from = address(m.from());
                String outcome;
                String kind;
                try {
                    // A copy of an email the app sent for a colleague (INT-58) has a résumé attached that is no new application.
                    String[] r = from.equals(self) || m.fromApp() ? new String[] {"OTHER", "Sent by the Autopilot's own account or by this app; skipped."}
                            : handle(m, from, hiring, link, m.at().isAfter(answerable), changes);
                    kind = r[0];
                    outcome = r[1];
                    if (!"OTHER".equals(kind)) {
                        counts[1]++;
                    }
                } catch (RuntimeException e) {
                    log.warn("Autopilot couldn't handle email {}: {}", id, e.getMessage());
                    kind = "OTHER";
                    outcome = "Couldn't handle it: " + e.getMessage();
                }
                keep(m, from, kind, outcome);
            }
            return null;
        });
        return new Result(counts[0], counts[1], counts[0] == 0 ? "No new email." : "Read " + counts[0] + " new email" + (counts[0] == 1 ? "" : "s")
                + "; acted on " + counts[1] + ".");
    }

    /** The emails that match and weren't read before, oldest first. */
    private List<String> unread(String query) {
        List<String> ids = reader.search(query, 1000);
        if (ids.isEmpty()) {
            return List.of();
        }
        java.util.Set<String> before = mails.handled(ids);
        List<String> fresh = new ArrayList<>(ids.stream().filter(id -> !before.contains(id)).limit(AT_ONCE).toList());
        java.util.Collections.reverse(fresh);
        return fresh;
    }

    private void keep(MailReader.InboxMessage m, String from, String kind, String outcome) {
        AutopilotMail row = new AutopilotMail();
        row.setMessageId(m.id());
        row.setFromEmail(from.length() > 254 ? from.substring(0, 254) : from);
        row.setSubject(m.subject() == null ? null : m.subject().length() > 500 ? m.subject().substring(0, 500) : m.subject());
        row.setKind(kind);
        row.setOutcome(outcome);
        row.setCreatedAt(Instant.now());
        mails.save(row);
    }

    /** ASMT-57, PIPE-61: the coding assignments, and everything else somebody wrote to a candidate from this mailbox. */
    private void sent(AppUser hiring, String query, List<Change> changes) {
        for (String id : unread(query + " newer_than:" + LONGEST + "d")) {
            MailReader.InboxMessage m = reader.message(id);
            if (m == null) {
                continue;
            }
            int to = 0;
            try {
                if (EmailedCoding.template(m.subject(), m.text()) != null) {
                    List<Change> found = coding.sent(hiring, m); // the coding step itself says it was sent
                    changes.addAll(found);
                    to = found.size();
                } else {
                    to = notes.sent(hiring, m);
                }
            } catch (RuntimeException e) {
                log.warn("Couldn't record sent email {}: {}", id, e.getMessage());
            }
            quietly(m, "Recorded for " + to + ".");
        }
    }

    /**
     * ASMT-57, PIPE-61: candidates' emails from before the days that are read in full: work they handed in, and what they wrote.
     * Nothing else is done about them, no AI reads them, and anyone else's are left alone.
     */
    private void older(AppUser hiring, String query, int days, List<Change> changes) {
        if (days >= LONGEST) {
            return;
        }
        for (String id : unread(query + "newer_than:" + LONGEST + "d older_than:" + days + "d" + INBOX)) {
            MailReader.InboxMessage m = reader.message(id);
            Candidate c = m == null ? null : candidates.findByEmail(address(m.from())).orElse(null);
            if (m == null || m.at().isAfter(Instant.now().minus(Duration.ofDays(days)))) {
                continue;
            }
            Application app = c == null ? null : theirs(c);
            if (app == null) {
                quietly(m, "An older email; left alone.");
                continue;
            }
            Change work = coding.handedIn(hiring, m, c);
            if (work != null) {
                changes.add(work);
            }
            notes.received(hiring, m, c, app, "(no text)", "");
            keep(m, address(m.from()), "CANDIDATE_REPLY", (work == null ? "" : work.text() + " ") + "Saved as a note on " + c.getName() + ".");
        }
    }

    /** Remembers that it was read, not what it was about. */
    private void quietly(MailReader.InboxMessage m, String outcome) {
        AutopilotMail row = new AutopilotMail();
        row.setMessageId(m.id());
        row.setFromEmail("");
        row.setKind(QUIET);
        row.setOutcome(outcome);
        row.setCreatedAt(Instant.now());
        mails.save(row);
    }

    /** The application a candidate's email is about: the latest one still in the process, else the latest. */
    private Application theirs(Candidate candidate) {
        List<Application> all = applications.findByCandidateIdOrderByCreatedAtDesc(candidate.getId());
        return all.stream().filter(a -> !a.getStage().isExit()).findFirst().orElse(all.isEmpty() ? null : all.get(0));
    }

    /** {kind, outcome}. */
    private String[] handle(MailReader.InboxMessage m, String from, AppUser hiring, String base, boolean answerable, List<Change> changes) {
        List<String> names = m.attachments().stream().map(MailReader.Attachment::fileName).toList();
        Candidate candidate = candidates.findByEmail(from).orElse(null);
        boolean recap = MailRules.recapSender(m.from(), m.subject());
        boolean cv = names.stream().anyMatch(n -> n.toLowerCase(Locale.ROOT).matches(".*\\.(pdf|docx?)$"));
        Change work = candidate == null || hiring == null ? null : coding.handedIn(hiring, m, candidate);
        if (work != null) {
            changes.add(work);
        }
        if (candidate == null && !recap && EmailedCoding.answersOurs(m.subject()) && EmailedCoding.work(m.subject(), m.text()) != null) {
            changes.add(Change.of("UNMATCHED", from + " sent their coding assignment, but no candidate has this email address.", null));
        }
        if (candidate == null && !recap && !cv) {
            return new String[] {"OTHER", "Not from a candidate; left alone."}; // no AI spent on it
        }
        InterviewAgent.MailRead read = agent.readEmail(m.from(), m.subject(), m.text(), names);
        String kind = read == null ? "OTHER" : read.kind();
        String summary = read == null || !StringUtils.hasText(read.summary()) ? m.subject() : read.summary().strip();
        if ("MEETING_RECAP".equals(kind) || recap) {
            return recap(m, read, summary, hiring);
        }
        if (candidate != null) {
            return reply(m, candidate, read, summary, hiring, base, answerable, work, changes);
        }
        if ("RESUME".equals(kind) || cv) {
            String[] r = resume(m, hiring);
            if (r[1].startsWith("Imported")) {
                changes.add(Change.of("RESUME", r[1].replace("Imported", "Résumés that came by email:"), null));
            }
            return r;
        }
        return new String[] {"OTHER", summary};
    }

    private String[] reply(MailReader.InboxMessage m, Candidate candidate, InterviewAgent.MailRead read, String summary, AppUser hiring,
            String base, boolean answerable, Change work, List<Change> changes) {
        if (hiring == null) {
            return new String[] {"CANDIDATE_REPLY", "From " + candidate.getName() + "; nobody who manages openings connected this account, so nothing was done."};
        }
        Application app = theirs(candidate);
        if (app == null) {
            return new String[] {"CANDIDATE_REPLY", "From " + candidate.getName() + ", who has no application."};
        }
        String intent = read == null ? "OTHER" : read.intent();
        notes.received(hiring, m, candidate, app, summary, ("WITHDRAWN".equals(intent) ? "\n⚠ They seem to want to withdraw — please confirm and update their stage." : ""));
        boolean resume = keepResume(m, candidate, hiring, read != null && "RESUME".equals(read.kind()));
        if (resume) {
            changes.add(Change.of("RESUME", candidate.getName() + " sent their résumé; it is on their page.", app.getId()));
        }
        String outcome = (work == null ? "" : "Handed in the coding assignment. ") + "Saved as a note on " + candidate.getName() + "."
                + (resume ? " Their résumé is on their page." : "");
        String asks = null;
        if ("NEEDS_MORE_TIME".equals(intent)) {
            // An email to the candidate goes only where someone turned the Autopilot on.
            boolean on = hiringSettings.findById(app.getJob().getId()).map(AutopilotSetting::isEnabled).orElse(false);
            outcome += " " + (on && answerable ? extend(m, candidate, app, hiring, base) : "Asks for more time; nobody has answered them.");
            asks = on && answerable ? null : " asks for more time.";
        } else if ("WITHDRAWN".equals(intent)) {
            outcome += " Flagged: may want to withdraw.";
            asks = " may want to withdraw.";
        } else if ("RESCHEDULE".equals(intent)) {
            outcome += " Flagged: asks to reschedule.";
            asks = " asks for another time.";
        } else if ("QUESTION".equals(intent)) {
            asks = " asks: " + summary;
        }
        if (asks != null) {
            changes.add(Change.of("ASKS", candidate.getName() + asks, app.getId()));
            // PIPE-71: whoever starts their day sees it until somebody has answered.
            String said = asks.strip();
            hiringActions.save(AutopilotAction.builder().jobId(app.getJob().getId()).applicationId(app.getId()).kind("ASKED").refKey("asked:" + m.id())
                    .status(AutopilotAction.DONE).detail(Character.toUpperCase(said.charAt(0)) + said.substring(1)).createdAt(m.at()).doneAt(Instant.now()).build());
        } else if (work == null) {
            changes.add(Change.of("REPLY", candidate.getName() + " wrote: " + summary, app.getId()));
        }
        logHiring(app, "READ_EMAIL", "mail:" + m.id(), AutopilotAction.DONE, "Email: " + summary + " → " + outcome);
        return new String[] {"CANDIDATE_REPLY", outcome};
    }

    /**
     * PIPE-76: most people come from a job portal without a résumé; the one they send us by email goes on their page and is read. Only the
     * first: a newer one is for a person to choose. Other files (letters, identity papers) stay in the mailbox.
     */
    private boolean keepResume(MailReader.InboxMessage m, Candidate candidate, AppUser hiring, boolean aboutResume) {
        List<MailReader.Attachment> pages = m.attachments().stream().filter(AutopilotInbox::readable).toList();
        MailReader.Attachment it = pages.stream().filter(a -> CV_NAME.matcher(a.fileName()).find()).findFirst()
                .orElse(aboutResume && pages.size() == 1 && !NOT_A_CV.matcher(pages.getFirst().fileName()).find() ? pages.getFirst() : null);
        if (it == null || files.existsByCandidateIdAndKind(candidate.getId(), DocumentKind.ORIGINAL_RESUME)) {
            return false;
        }
        try {
            documents.upload(hiring, candidate.getId(), DocumentKind.ORIGINAL_RESUME, new Bytes(it.fileName(), it.mimeType(), reader.attachment(m.id(), it.attachmentId())));
            return true;
        } catch (IllegalArgumentException | java.io.IOException e) {
            log.warn("The résumé in email {} couldn't be kept: {}", m.id(), e.getMessage());
            return false;
        }
    }

    /** Extends the candidate's open (or just-expired) AI step by 2 days, once per invite, and tells them. */
    private String extend(MailReader.InboxMessage m, Candidate candidate, Application app, AppUser hiring, String base) {
        Instant now = Instant.now();
        List<AssessmentInvite> open = invites.findByApplicationIdOrderBySentAtDesc(app.getId()).stream()
                .filter(i -> (i.getStatus() == AssessmentInvite.Status.SENT || i.getStatus() == AssessmentInvite.Status.EXPIRED)
                        && i.getDueAt() != null && i.getDueAt().isAfter(now.minus(Duration.ofDays(5))))
                .filter(i -> hiringActions.findByApplicationIdIn(List.of(app.getId())).stream()
                        .noneMatch(a -> ("extend:" + i.getId()).equals(a.getRefKey())))
                .toList();
        if (open.isEmpty()) {
            return "Asked for more time, but nothing open to extend (or it was already extended once).";
        }
        var ext = inviteService.extend(hiring, open.stream().map(AssessmentInvite::getId).toList(), 2);
        open.forEach(i -> logHiring(app, "REMIND", "extend:" + i.getId(), AutopilotAction.DONE, "Extended by 2 days after their email"));
        String until = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH).format(ext.dueAt().atZone(INDIA));
        mail.send(new MailClient.Email(candidate.getEmail(), "Re: " + m.subject(),
                "Hi " + candidate.getName().strip().split("\\s+")[0] + ",\n\nNo problem — we've extended your deadline to " + until
                        + " (end of day, India time). Use the same link from our earlier email.\n\nAll the best!"));
        return "Extended to " + until + " and told them.";
    }

    private String[] recap(MailReader.InboxMessage m, InterviewAgent.MailRead read, String summary, AppUser hiring) {
        String hay = ((read == null ? "" : read.person()) + "\n" + m.subject() + "\n" + (m.text() == null ? "" : m.text())).toLowerCase(Locale.ROOT);
        Matcher lm = LINK.matcher(m.text() == null ? "" : m.text());
        String link = lm.find() && !summary.contains(lm.group()) ? "\n" + lm.group() : "";
        if (hiring != null) {
            Application app = applications.findByJobStatusNotOrderByUpdatedAtDesc(JobStatus.CLOSED, org.springframework.data.domain.Pageable.unpaged()).stream()
                    .filter(a -> !a.getStage().isExit() && named(hay, a.getCandidate().getName()))
                    .findFirst().orElse(null);
            if (app != null) {
                notes.recap(hiring, m, app, summary + link);
                logHiring(app, "READ_EMAIL", "mail:" + m.id(), AutopilotAction.DONE, "Meeting recap saved as a note");
                boolean inPack = keepRecording(app, m.text());
                return new String[] {"MEETING_RECAP", "Saved as a note on " + app.getCandidate().getName()
                        + (inPack ? ", and the recording is in the candidate pack." : ".")};
            }
        }
        return new String[] {"MEETING_RECAP", "Couldn't tell who the meeting was with; not saved."};
    }

    /** INT-48: the Fathom link goes on the interview it is about (the latest one held this week), unless one is there. */
    private boolean keepRecording(Application app, String text) {
        Matcher lm = FATHOM.matcher(text == null ? "" : text);
        if (!lm.find() || lm.group().length() > 1000) {
            return false;
        }
        Instant now = Instant.now();
        com.codewalnut.ats.domain.Interview held = interviews.findByApplicationIdOrderByStartAtDesc(app.getId()).stream()
                .filter(i -> i.getStatus() != com.codewalnut.ats.domain.InterviewStatus.CANCELLED && i.getStartAt().isBefore(now)
                        && i.getStartAt().isAfter(now.minus(java.time.Duration.ofDays(7))))
                .findFirst().orElse(null);
        if (held == null || StringUtils.hasText(held.getRecordingUrl())) {
            return false;
        }
        held.setRecordingUrl(lm.group());
        interviews.save(held);
        return true;
    }

    private static boolean readable(MailReader.Attachment a) {
        return a.fileName().toLowerCase(Locale.ROOT).matches(".*\\.(pdf|docx?)$") && a.size() <= 10L * 1024 * 1024;
    }

    private String[] resume(MailReader.InboxMessage m, AppUser hiring) {
        if (hiring == null) {
            return new String[] {"RESUME", "A résumé arrived, but the hiring Autopilot is off, so it wasn't imported."};
        }
        JobOpening job = jobFor(m.subject(), m.text());
        if (job == null) {
            return new String[] {"RESUME", "A résumé arrived but its subject doesn't name an open opening; upload it by hand."};
        }
        List<MultipartFile> files = new ArrayList<>();
        for (MailReader.Attachment a : m.attachments()) {
            if (readable(a)) {
                files.add(new Bytes(a.fileName(), a.mimeType(), reader.attachment(m.id(), a.attachmentId())));
            }
        }
        if (files.isEmpty()) {
            return new String[] {"RESUME", "No PDF or Word file under 10 MB to import."};
        }
        try {
            resumes.upload(hiring, job.getId(), files.subList(0, Math.min(5, files.size())));
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
        return new String[] {"RESUME", "Imported " + files.size() + " file" + (files.size() == 1 ? "" : "s") + " into " + job.getTitle() + "."};
    }

    /** The open opening the subject names; the start of the email only when the subject names none. */
    private JobOpening jobFor(String subject, String text) {
        List<JobOpening> open = jobs.findAllByOrderByCreatedAtDesc().stream().filter(j -> j.getStatus() == JobStatus.OPEN).toList();
        JobOpening named = jobFor(subject, open);
        return named != null || text == null ? named : jobFor(text.substring(0, Math.min(500, text.length())), open);
    }

    /**
     * The opening whose title the text gives, or most of its longer words; what a title has in brackets doesn't count, e.g.
     * "Java Full Stack Developer (Spring Boot)" for "Java Full Stack Engineer, 3-4 years". Of two as good, the one with more words.
     */
    static JobOpening jobFor(String text, List<JobOpening> open) {
        Set<String> said = words(text == null ? "" : text);
        JobOpening best = null;
        double bestScore = 0;
        long bestFound = 0;
        for (JobOpening j : open) {
            Set<String> words = words(j.getTitle().replaceAll("\\([^)]*\\)", " "));
            long found = words.stream().filter(said::contains).count();
            double score = words.isEmpty() ? 0 : (double) found / words.size();
            if (score > bestScore || score == bestScore && found > bestFound) {
                bestScore = score;
                bestFound = found;
                best = j;
            }
        }
        return bestScore >= 0.6 ? best : null;
    }

    private static Set<String> words(String text) {
        return java.util.Arrays.stream(text.toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{N}]+")).filter(w -> w.length() >= 4)
                .collect(java.util.stream.Collectors.toSet());
    }

    static boolean named(String hay, String name) {
        if (name == null || name.strip().length() < 5) {
            return false;
        }
        return hay.contains(name.strip().toLowerCase(Locale.ROOT).replaceAll("\\s+", " "));
    }

    private void logHiring(Application app, String kind, String ref, String status, String detail) {
        hiringActions.save(AutopilotAction.builder().jobId(app.getJob().getId()).applicationId(app.getId()).kind(kind).refKey(ref)
                .status(status).detail(detail).createdAt(Instant.now()).doneAt(Instant.now()).build());
    }

    /** Whose name goes on what is recorded: who turned the hiring Autopilot on, else who connected the account. */
    AppUser hiringOwner() {
        return hiringSettings.findByEnabledTrue().stream().sorted(Comparator.comparing(AutopilotSetting::getUpdatedAt).reversed())
                .map(s -> user(s.getOwnerEmail(), Capability.MANAGE_JOBS)).filter(java.util.Objects::nonNull).findFirst()
                .orElseGet(() -> accounts.findFirstByOrderByConnectedAtDesc().map(a -> user(a.getConnectedBy(), Capability.MANAGE_JOBS)).orElse(null));
    }

    private AppUser user(String email, Capability needed) {
        AppUser u = users.findByEmail(email).map(members::withRoles).orElse(null);
        return u != null && u.isActive() && accessPolicy.has(u, needed) ? u : null;
    }

    static String address(String from) {
        if (from == null) {
            return "";
        }
        Matcher m = ADDRESS.matcher(from.strip());
        return (m.find() ? m.group(1) : from.strip()).toLowerCase(Locale.ROOT);
    }

    /** An attachment as an uploaded file. */
    record Bytes(String name, String type, byte[] data) implements MultipartFile {
        @Override public String getName() { return "files"; }
        @Override public String getOriginalFilename() { return name; }
        @Override public String getContentType() { return type; }
        @Override public boolean isEmpty() { return data == null || data.length == 0; }
        @Override public long getSize() { return data == null ? 0 : data.length; }
        @Override public byte[] getBytes() { return data; }
        @Override public InputStream getInputStream() { return new ByteArrayInputStream(data); }
        @Override public void transferTo(File dest) { throw new UnsupportedOperationException(); }
    }
}
