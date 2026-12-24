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
import com.codewalnut.ats.domain.JobOpening;
import com.codewalnut.ats.domain.JobStatus;
import com.codewalnut.ats.domain.OnboardingAutopilot;
import com.codewalnut.ats.domain.OnboardingPacket;
import com.codewalnut.ats.domain.OnboardingPacketStatus;
import com.codewalnut.ats.repository.AppUserRepository;
import com.codewalnut.ats.repository.ApplicationRepository;
import com.codewalnut.ats.repository.AssessmentInviteRepository;
import com.codewalnut.ats.repository.AutopilotAccountRepository;
import com.codewalnut.ats.repository.AutopilotActionRepository;
import com.codewalnut.ats.repository.AutopilotMailRepository;
import com.codewalnut.ats.repository.AutopilotSettingRepository;
import com.codewalnut.ats.repository.CandidateRepository;
import com.codewalnut.ats.repository.JobOpeningRepository;
import com.codewalnut.ats.repository.OnboardingAutopilotRepository;
import com.codewalnut.ats.repository.OnboardingPacketRepository;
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
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

/**
 * PIPE-50 (ADR-0047): the Autopilot reads its connected account's inbox (only when that account granted
 * {@code gmail.readonly}) every 30 minutes and acts on what is safe:
 * <ul>
 *   <li>a candidate's reply goes onto their candidate page as a team note; asking for more time extends their open
 *       Coffee Chat / AI interview by 2 days (once) and tells them; wanting to withdraw is flagged, never acted on;</li>
 *   <li>a Fathom or Google Meet recap is matched to the candidate or new hire by name and saved as a note;</li>
 *   <li>an emailed CV is imported into the open opening its subject names;</li>
 *   <li>a new hire's email is logged for the Onboarding Autopilot's digest.</li>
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
    static final String QUERY = "newer_than:3d -in:sent -in:chats -category:promotions -category:social";

    private final AutopilotGoogle google;
    private final MailReader reader;
    private final MailClient mail;
    private final InterviewAgent agent;
    private final AutopilotEngine engine;
    private final AutopilotMailRepository mails;
    private final AutopilotAccountRepository accounts;
    private final AutopilotSettingRepository hiringSettings;
    private final AutopilotActionRepository hiringActions;
    private final OnboardingAutopilotRepository onboardingSettings;
    private final OnboardingAutopilotService onboarding;
    private final OnboardingPacketRepository packets;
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

    public AutopilotInbox(AutopilotGoogle google, MailReader reader, MailClient mail, InterviewAgent agent, AutopilotEngine engine,
            AutopilotMailRepository mails, AutopilotAccountRepository accounts, AutopilotSettingRepository hiringSettings,
            AutopilotActionRepository hiringActions, OnboardingAutopilotRepository onboardingSettings, OnboardingAutopilotService onboarding,
            OnboardingPacketRepository packets, CandidateRepository candidates, ApplicationRepository applications,
            AssessmentInviteRepository invites, AssessmentInviteService inviteService, JobOpeningRepository jobs, TrackerService tracker,
            ResumeIntelligenceService resumes, AppUserRepository users, Members members, AccessPolicy accessPolicy,
            com.codewalnut.ats.repository.InterviewRepository interviews) {
        this.interviews = interviews;
        this.google = google;
        this.reader = reader;
        this.mail = mail;
        this.agent = agent;
        this.engine = engine;
        this.mails = mails;
        this.accounts = accounts;
        this.hiringSettings = hiringSettings;
        this.hiringActions = hiringActions;
        this.onboardingSettings = onboardingSettings;
        this.onboarding = onboarding;
        this.packets = packets;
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
        requireAny(actor);
        return mails.findTop50ByOrderByCreatedAtDesc().stream()
                .map(m -> new Item(m.getFromEmail(), m.getSubject(), m.getKind(), m.getOutcome(), m.getCreatedAt())).toList();
    }

    public boolean canRead() {
        return google.canRead();
    }

    private void requireAny(AppUser actor) {
        if (!accessPolicy.has(actor, Capability.MANAGE_ONBOARDING)) {
            accessPolicy.require(actor, Capability.MANAGE_JOBS);
        }
    }

    public Result readNow(AppUser actor, String base) {
        requireAny(actor);
        return read(base);
    }

    /** Reads new mail for the current company. Quietly does nothing unless the account may be read and an Autopilot is on. */
    Result read(String base) {
        if (!google.canRead()) {
            return new Result(0, 0, "The Autopilot's account hasn't allowed reading its inbox. Connect it again with “also read its inbox” ticked.");
        }
        AppUser hiring = hiringOwner();
        AppUser onboardingOwner = onboardingOwner();
        if (hiring == null && onboardingOwner == null) {
            return new Result(0, 0, "Turn on the hiring or Onboarding Autopilot first.");
        }
        String self = Optional.ofNullable(google.accountEmail()).orElse("").toLowerCase(Locale.ROOT);
        String link = engine.baseUrl(base);
        int[] counts = new int[2];
        engine.asAccount(() -> {
            for (String id : reader.search(QUERY, 40)) {
                if (mails.existsByMessageId(id)) {
                    continue;
                }
                MailReader.InboxMessage m = reader.message(id);
                if (m == null) {
                    continue;
                }
                counts[0]++;
                String from = address(m.from());
                String outcome;
                String kind;
                try {
                    String[] r = from.equals(self) ? new String[] {"OTHER", "Sent by the Autopilot's own account; skipped."}
                            : handle(m, from, hiring, link);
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
                AutopilotMail row = new AutopilotMail();
                row.setMessageId(id);
                row.setFromEmail(from.length() > 254 ? from.substring(0, 254) : from);
                row.setSubject(m.subject() == null ? null : m.subject().length() > 500 ? m.subject().substring(0, 500) : m.subject());
                row.setKind(kind);
                row.setOutcome(outcome);
                row.setCreatedAt(Instant.now());
                mails.save(row);
            }
            return null;
        });
        return new Result(counts[0], counts[1], counts[0] == 0 ? "No new email." : "Read " + counts[0] + " new email" + (counts[0] == 1 ? "" : "s")
                + "; acted on " + counts[1] + ".");
    }

    /** {kind, outcome}. */
    private String[] handle(MailReader.InboxMessage m, String from, AppUser hiring, String base) {
        List<String> names = m.attachments().stream().map(MailReader.Attachment::fileName).toList();
        Candidate candidate = candidates.findByEmail(from).orElse(null);
        OnboardingPacket hire = packetOf(from);
        boolean recap = MailRules.recapSender(m.from(), m.subject());
        boolean cv = names.stream().anyMatch(n -> n.toLowerCase(Locale.ROOT).matches(".*\\.(pdf|docx?)$"));
        if (candidate == null && hire == null && !recap && !cv) {
            return new String[] {"OTHER", "Not from a candidate or new hire; left alone."}; // no AI spent on it
        }
        InterviewAgent.MailRead read = agent.readEmail(m.from(), m.subject(), m.text(), names);
        String kind = read == null ? "OTHER" : read.kind();
        String summary = read == null || !StringUtils.hasText(read.summary()) ? m.subject() : read.summary().strip();
        if ("MEETING_RECAP".equals(kind) || recap) {
            return recap(m, read, summary, hiring);
        }
        if (hire != null && candidate == null) {
            onboarding.log(hire.getId(), "READ_EMAIL", "mail:" + m.id(), "Email from " + hire.getNewHireName() + ": " + summary);
            return new String[] {"NEW_HIRE_REPLY", "Logged for onboarding: " + summary};
        }
        if (candidate != null) {
            return reply(m, candidate, read, summary, hiring, base);
        }
        if ("RESUME".equals(kind) || cv) {
            return resume(m, hiring);
        }
        return new String[] {"OTHER", summary};
    }

    private String[] reply(MailReader.InboxMessage m, Candidate candidate, InterviewAgent.MailRead read, String summary, AppUser hiring,
            String base) {
        if (hiring == null) {
            return new String[] {"CANDIDATE_REPLY", "From " + candidate.getName() + "; the hiring Autopilot is off, so nothing was done."};
        }
        Application app = applications.findByCandidateIdOrderByCreatedAtDesc(candidate.getId()).stream()
                .filter(a -> !a.getStage().isExit()).findFirst()
                .orElse(applications.findByCandidateIdOrderByCreatedAtDesc(candidate.getId()).stream().findFirst().orElse(null));
        if (app == null) {
            return new String[] {"CANDIDATE_REPLY", "From " + candidate.getName() + ", who has no application."};
        }
        String intent = read == null ? "OTHER" : read.intent();
        tracker.addNote(hiring, app.getId(), "📧 Email from " + candidate.getName() + " (“" + m.subject() + "”): " + summary
                + ("WITHDRAWN".equals(intent) ? "\n⚠ They seem to want to withdraw — please confirm and update their stage." : ""));
        String outcome = "Saved as a note on " + candidate.getName() + ".";
        if ("NEEDS_MORE_TIME".equals(intent)) {
            outcome += " " + extend(m, candidate, app, hiring, base);
        } else if ("WITHDRAWN".equals(intent)) {
            outcome += " Flagged: may want to withdraw.";
        } else if ("RESCHEDULE".equals(intent)) {
            outcome += " Flagged: asks to reschedule.";
        }
        logHiring(app, "READ_EMAIL", "mail:" + m.id(), AutopilotAction.DONE, "Email: " + summary + " → " + outcome);
        return new String[] {"CANDIDATE_REPLY", outcome};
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
        for (OnboardingPacket p : packets.findAllByOrderByCreatedAtDesc()) {
            if (p.getStatus() == OnboardingPacketStatus.ACTIVE && named(hay, p.getNewHireName())) {
                onboarding.log(p.getId(), "READ_EMAIL", "mail:" + m.id(), "Meeting recap with " + p.getNewHireName() + ": " + summary + link);
                return new String[] {"MEETING_RECAP", "Matched new hire " + p.getNewHireName() + "; logged for onboarding."};
            }
        }
        if (hiring != null) {
            Application app = applications.findByJobStatusNotOrderByUpdatedAtDesc(JobStatus.CLOSED, org.springframework.data.domain.Pageable.unpaged()).stream()
                    .filter(a -> !a.getStage().isExit() && named(hay, a.getCandidate().getName()))
                    .findFirst().orElse(null);
            if (app != null) {
                tracker.addNote(hiring, app.getId(), "🎥 Meeting recap (" + m.subject() + "): " + summary + link);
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

    private String[] resume(MailReader.InboxMessage m, AppUser hiring) {
        if (hiring == null) {
            return new String[] {"RESUME", "A résumé arrived, but the hiring Autopilot is off, so it wasn't imported."};
        }
        JobOpening job = jobFor(m.subject() + " " + (m.text() == null ? "" : m.text().substring(0, Math.min(500, m.text().length()))));
        if (job == null) {
            return new String[] {"RESUME", "A résumé arrived but its subject doesn't name an open opening; upload it by hand."};
        }
        List<MultipartFile> files = new ArrayList<>();
        for (MailReader.Attachment a : m.attachments()) {
            if (a.fileName().toLowerCase(Locale.ROOT).matches(".*\\.(pdf|docx?)$") && a.size() <= 10L * 1024 * 1024) {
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

    /** The open opening the subject names: its whole title, or most of its longer words. */
    JobOpening jobFor(String text) {
        String t = text.toLowerCase(Locale.ROOT);
        JobOpening best = null;
        double bestScore = 0;
        for (JobOpening j : jobs.findAllByOrderByCreatedAtDesc()) {
            if (j.getStatus() != JobStatus.OPEN) {
                continue;
            }
            String title = j.getTitle().toLowerCase(Locale.ROOT);
            if (t.contains(title)) {
                return j;
            }
            List<String> words = List.of(title.split("[^\\p{L}\\p{N}]+")).stream().filter(w -> w.length() >= 4).toList();
            if (words.isEmpty()) {
                continue;
            }
            double score = (double) words.stream().filter(t::contains).count() / words.size();
            if (score > bestScore) {
                bestScore = score;
                best = j;
            }
        }
        return bestScore >= 0.6 ? best : null;
    }

    static boolean named(String hay, String name) {
        if (name == null || name.strip().length() < 5) {
            return false;
        }
        return hay.contains(name.strip().toLowerCase(Locale.ROOT).replaceAll("\\s+", " "));
    }

    private OnboardingPacket packetOf(String email) {
        List<OnboardingPacket> list = new ArrayList<>(packets.findByNewHireEmailIgnoreCaseAndStatusNotOrderByCreatedAtDesc(email, OnboardingPacketStatus.CANCELLED));
        list.addAll(packets.findByWorkEmailIgnoreCaseAndStatusNotOrderByCreatedAtDesc(email, OnboardingPacketStatus.CANCELLED));
        return list.stream().filter(p -> p.getStatus() == OnboardingPacketStatus.ACTIVE).findFirst().orElse(null);
    }

    private void logHiring(Application app, String kind, String ref, String status, String detail) {
        hiringActions.save(AutopilotAction.builder().jobId(app.getJob().getId()).applicationId(app.getId()).kind(kind).refKey(ref)
                .status(status).detail(detail).createdAt(Instant.now()).doneAt(Instant.now()).build());
    }

    private AppUser hiringOwner() {
        return hiringSettings.findByEnabledTrue().stream().sorted(Comparator.comparing(AutopilotSetting::getUpdatedAt).reversed())
                .map(s -> user(s.getOwnerEmail(), Capability.MANAGE_JOBS)).filter(java.util.Objects::nonNull).findFirst().orElse(null);
    }

    private AppUser onboardingOwner() {
        return onboardingSettings.findFirstBy().filter(OnboardingAutopilot::isEnabled)
                .map(s -> user(s.getOwnerEmail(), Capability.MANAGE_ONBOARDING)).orElse(null);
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

    /** Every 30 minutes, each company whose Autopilot account may read its inbox. */
    @org.springframework.stereotype.Component
    @EnableScheduling
    @ConditionalOnProperty(name = "ats.autopilot.schedule", havingValue = "true", matchIfMissing = true)
    @lombok.RequiredArgsConstructor
    static class Timer {
        private final AutopilotInbox inbox;
        private final AutopilotAccountRepository accounts;

        @Scheduled(fixedDelayString = "${ats.autopilot.interval-ms:1800000}", initialDelayString = "${ats.autopilot.inbox-initial-ms:600000}")
        public void tick() {
            java.util.List<com.codewalnut.ats.domain.AutopilotAccount> all = CompanyContext.runAs(CompanyContext.ROOT,
                    (java.util.function.Supplier<java.util.List<com.codewalnut.ats.domain.AutopilotAccount>>) accounts::findAll);
            for (var a : all) {
                if (!a.isCanRead()) {
                    continue;
                }
                try {
                    CompanyContext.runAs(a.getCompanyId(), () -> {
                        Result r = inbox.read(null);
                        if (r.read() > 0) {
                            log.info("Autopilot inbox {}: {}", a.getCompanyId(), r.message());
                        }
                    });
                } catch (RuntimeException e) {
                    log.warn("Autopilot inbox for {} stopped: {}", a.getCompanyId(), e.getMessage());
                }
            }
        }
    }
}
