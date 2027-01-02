package com.codewalnut.ats.service;

import com.codewalnut.ats.client.ResumeInsight;
import com.codewalnut.ats.domain.Application;
import com.codewalnut.ats.domain.Assessment;
import com.codewalnut.ats.domain.AssessmentInvite;
import com.codewalnut.ats.domain.CandidateInsight;
import com.codewalnut.ats.domain.CodeReview;
import com.codewalnut.ats.domain.DocumentKind;
import com.codewalnut.ats.domain.HiringStep;
import com.codewalnut.ats.domain.Interview;
import com.codewalnut.ats.domain.InterviewFeedback;
import com.codewalnut.ats.domain.InterviewRequest;
import com.codewalnut.ats.domain.InterviewRound;
import com.codewalnut.ats.domain.StepStatus;
import com.codewalnut.ats.domain.TakeHome;
import com.codewalnut.ats.dto.CodeReviewDtos.Summary;
import com.codewalnut.ats.dto.HomeDtos.Glance;
import com.codewalnut.ats.dto.HomeDtos.GlanceStep;
import com.codewalnut.ats.dto.HomeDtos.ResumeFile;
import com.codewalnut.ats.dto.TrackerDtos.PortalProfile;
import com.codewalnut.ats.repository.CandidateDocumentRepository;
import com.codewalnut.ats.repository.CandidateInsightRepository;
import com.codewalnut.ats.service.OpeningDashboardService.Data;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * PIPE-74: what somebody who decides about a candidate wants to see without opening their page: every hiring step with its score, who
 * they are, why they suit the opening, what speaks against them, and how soon they can join. It asks no AI: it only puts together what the
 * résumé reading, the AI interview, the code review and the hiring team left behind. Never an amount of pay.
 */
@Component
@RequiredArgsConstructor
class AtAGlance {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH);
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH);
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("d MMM, h:mm a", Locale.ENGLISH);
    private static final Pattern NOT_ON_RESUME = Pattern.compile("(?i)[\\s:,(]*\\bnot (?:evident|shown|stated|mentioned)(?: in (?:the )?r[ée]sum[ée])?(?!\\p{L})");
    private static final Pattern MONTHS = Pattern.compile("(?i)(\\d{1,2})\\s*months?");
    private static final Pattern DAYS = Pattern.compile("(?i)(\\d{1,3})\\s*days?\\b(?! or less)(.*)");
    private static final Pattern AT_ONCE = Pattern.compile("(?i)(?:available )?immediate(?:ly)?(?: joiner)?");
    private static final Pattern SERVING = Pattern.compile("(?i)(?:currently )?serving notice(?: period)?");
    private static final Pattern NOTICE = Pattern.compile("(\\d{1,3}) (day|week|month)");
    /** From this many days on the wait is worth a word of its own. */
    private static final int LONG_WAIT = 60;
    private static final int LINE = 160;
    private static final int RISKS = 3;

    private final CandidateInsightRepository insights;
    private final CandidateDocumentRepository documents;
    private final JoiningService joining;
    private final InterviewReviews reviews;
    private final ObjectMapper objectMapper;

    /** starts: when each can start, as JoiningService says it. */
    Map<UUID, Glance> of(Collection<Application> people, Data d, Map<UUID, Summary> scores, Map<UUID, String> starts, Instant now) {
        List<UUID> ids = people.stream().map(Application::getId).toList();
        Map<UUID, ResumeInsight> resumes = resumes(ids);
        Map<UUID, String> offers = joining.otherOffers(people, d);
        Map<UUID, ResumeFile> files = files(people);
        LocalDate today = LocalDate.ofInstant(now, DayProgressService.INDIA);
        Map<UUID, Glance> out = new HashMap<>();
        for (Application a : people) {
            ResumeInsight r = resumes.get(a.getId());
            PortalProfile p = PortalProfile.read(a.getPortalProfile());
            TakeHome h = OpeningDashboardService.coding(d, a);
            Summary code = h == null ? null : scores.get(h.getId());
            String joins = joins(starts.get(a.getId()), today);
            Integer days = days(joins, today);
            // Code they handed in says more than the projects on a résumé.
            BestFirst.Projects projects = BestFirst.projects(a.getJob(), r);
            Integer built = percent(code) != null ? percent(code) : projects == null ? null : projects.percent();
            StartOfDayService.Match match = StartOfDayService.match(a, d, p);
            out.put(a.getId(), new Glance(steps(a, d, code, now), background(r, p), fits(a, d, r, p), risks(a, d, r, code, days, offers.get(a.getId())), joins,
                    BestFirst.points(match == null ? null : match.percent(), built, days), files.get(a.getCandidate().getId())));
        }
        return out;
    }

    static Integer percent(Summary code) {
        return code == null || code.score() == null || code.most() == null || code.most() <= 0 ? null : Math.round(100f * code.score() / code.most());
    }

    /** What the résumé reading found, for these people; whoever has no résumé isn't in it. */
    Map<UUID, ResumeInsight> resumes(Collection<UUID> ids) {
        Map<UUID, ResumeInsight> resumes = new HashMap<>();
        if (!ids.isEmpty()) {
            insights.findByApplicationIdIn(ids).stream().filter(i -> i.getStatus() == CandidateInsight.Status.DONE).forEach(i -> {
                ResumeInsight r = read(i);
                if (r != null) {
                    resumes.put(i.getApplicationId(), r);
                }
            });
        }
        return resumes;
    }

    private ResumeInsight read(CandidateInsight i) {
        try {
            return i.getData() == null ? null : objectMapper.readValue(i.getData(), ResumeInsight.class);
        } catch (JsonProcessingException e) {
            return null;
        }
    }

    /** PIPE-78: each candidate's résumé, the latest: their own, else the one the ATS made. */
    private Map<UUID, ResumeFile> files(Collection<Application> people) {
        Map<UUID, ResumeFile> files = new HashMap<>();
        if (!people.isEmpty()) {
            documents.findByCandidateIdInAndKindInOrderByUploadedAtAsc(people.stream().map(a -> a.getCandidate().getId()).collect(Collectors.toSet()),
                    List.of(DocumentKind.ORIGINAL_RESUME, DocumentKind.GENERATED_RESUME)).forEach(f -> files.merge(f.getCandidateId(),
                            new ResumeFile(f.getId(), f.getKind() == DocumentKind.GENERATED_RESUME), (before, next) -> next.made() && !before.made() ? before : next));
        }
        return files;
    }

    // ---- the hiring steps ----

    private static List<GlanceStep> steps(Application a, Data d, Summary code, Instant now) {
        return Stream.of(aiInterview(a, d, now), coding(a, d, code, now), call(a, d, now), round(a, d, HiringStep.IN_PERSON, InterviewRound.IN_PERSON, now),
                round(a, d, HiringStep.HR, InterviewRound.HR, now)).map(s -> s.withLink(link(HiringStep.valueOf(s.step()), a, d, code))).toList();
    }

    /** PIPE-78: the answers of an AI interview, the scoring sheet or else the work itself, the page of a meeting with its feedback. */
    private static String link(HiringStep step, Application a, Data d, Summary code) {
        return switch (step) {
            case AI_INTERVIEW -> answers(OpeningDashboardService.ai(d, a));
            case CODING -> {
                TakeHome h = OpeningDashboardService.coding(d, a);
                yield h == null || h.getSubmittedAt() == null ? null : code != null && code.score() != null ? "/api/v1/take-homes/" + h.getId() + "/score-sheet.pdf" : h.getPrUrl();
            }
            case CALL -> {
                String met = meeting(OpeningDashboardService.interview(d, a, InterviewRound.SCREENING));
                yield met != null ? met : answers(OpeningDashboardService.chat(d, a));
            }
            case IN_PERSON -> meeting(OpeningDashboardService.interview(d, a, InterviewRound.IN_PERSON));
            case HR -> meeting(OpeningDashboardService.interview(d, a, InterviewRound.HR));
        };
    }

    private static String answers(AssessmentInvite i) {
        return OpeningDashboardService.taken(i) ? "/ai-reviews/" + i.getId() : null;
    }

    private static String meeting(Interview i) {
        return i == null ? null : "/interviews/" + i.getId() + "/feedback";
    }

    private static GlanceStep call(Application a, Data d, Instant now) {
        AssessmentInvite chat = OpeningDashboardService.chat(d, a);
        return chat == null || OpeningDashboardService.started(d, a, InterviewRound.SCREENING) ? round(a, d, HiringStep.CALL, InterviewRound.SCREENING, now)
                : test(a, d, HiringStep.CALL, chat, "AI Coffee Chat ", now);
    }

    /** A step a person holds: the call, the in person interview, the HR round. */
    private static GlanceStep round(Application a, Data d, HiringStep step, InterviewRound round, Instant now) {
        StepStatus mark = OpeningDashboardService.marked(d, a, step);
        InterviewRequest asked = OpeningDashboardService.request(d, a, round);
        Interview i = OpeningDashboardService.interview(d, a, round);
        boolean over = i != null && !i.getEndAt().isAfter(now);
        boolean held = over && !OpeningDashboardService.missed(d, i);
        String on = i == null ? "" : " on " + DAY.format(i.getStartAt().atZone(DayProgressService.INDIA));
        if (mark != null) {
            return marked(step, mark, held ? "done" + on : null);
        }
        if (i == null) {
            return asked == null ? new GlanceStep(step.name(), "NEXT", "not yet")
                    : new GlanceStep(step.name(), "NOW", InterviewRequest.WINDOWS_GIVEN.equals(asked.getStatus()) ? "gave free times" : "asked for free times");
        }
        String with = round == InterviewRound.SCREENING || i.interviewers().isEmpty() ? ""
                : " with " + i.interviewers().stream().map(e -> StringUtils.capitalize(e.split("@")[0])).collect(Collectors.joining(", "));
        if (!over) {
            return new GlanceStep(step.name(), "NOW", "booked for " + TIME.format(i.getStartAt().atZone(DayProgressService.INDIA)) + with);
        }
        if (!held) {
            return new GlanceStep(step.name(), "NOW", (i.nobodyJoined() ? "nobody joined" : "didn't take place") + on);
        }
        List<InterviewFeedback> said = OpeningDashboardService.feedback(d, a, round);
        if (!said.isEmpty()) {
            boolean yes = AutopilotService.hire(said);
            return new GlanceStep(step.name(), yes ? "DONE" : "FAILED", "done" + on + with + (yes ? ", accepted" : ", not accepted"));
        }
        return new GlanceStep(step.name(), round == InterviewRound.SCREENING ? "DONE" : "NOW", "done" + on + with + (round == InterviewRound.SCREENING ? "" : ", no result yet"));
    }

    private static GlanceStep aiInterview(Application a, Data d, Instant now) {
        AssessmentInvite ai = OpeningDashboardService.ai(d, a);
        return ai != null ? test(a, d, HiringStep.AI_INTERVIEW, ai, "", now)
                : marked(d, a, HiringStep.AI_INTERVIEW, null, new GlanceStep(HiringStep.AI_INTERVIEW.name(), "NEXT", "not sent"));
    }

    private static GlanceStep test(Application a, Data d, HiringStep step, AssessmentInvite i, String name, Instant now) {
        boolean chat = i.getAssessment().getFormat() == Assessment.Format.CALL;
        if (OpeningDashboardService.taken(i)) {
            String text = name + (i.getAiScore() != null ? i.getAiScore() + " of 100" : i.getEvaluation() == AssessmentInvite.Evaluation.DONE ? "taken" : "taken, being scored");
            return marked(d, a, step, text, new GlanceStep(step.name(), "DONE", text));
        }
        String text = i.getStatus() == AssessmentInvite.Status.STARTED ? "started" : NextStep.over(i, now) ? "not taken" + (i.getDueAt() == null ? "" : ", the link ended on " + day(i.getDueAt()))
                : "sent" + (i.getDueAt() == null ? "" : ", open until " + day(i.getDueAt()));
        return marked(d, a, step, null, new GlanceStep(step.name(), "NOW", (chat ? name : "") + text));
    }

    private static GlanceStep coding(Application a, Data d, Summary code, Instant now) {
        String key = HiringStep.CODING.name();
        TakeHome h = OpeningDashboardService.coding(d, a);
        if (h == null) {
            // ASMT-56: it went out from somebody's own mailbox and nothing came back.
            boolean sent = !d.coding().getOrDefault(a.getId(), List.of()).isEmpty();
            return marked(d, a, HiringStep.CODING, null, sent ? new GlanceStep(key, "NOW", "sent by email, nothing handed in yet") : new GlanceStep(key, "NEXT", "not sent"));
        }
        if (h.getSubmittedAt() == null) {
            return marked(d, a, HiringStep.CODING, null, new GlanceStep(key, "NOW", (h.getDueAt().isBefore(now) ? "overdue since " : "sent, due ") + day(h.getDueAt())));
        }
        String text = code != null && code.score() != null ? (code.most() != null && code.most() == 100 ? code.score() + " of 100" : code.total())
                : code != null && CodeReview.BLOCKED.equals(code.status()) ? "handed in, but the code can't be opened" : "handed in, no score yet";
        return marked(d, a, HiringStep.CODING, text, new GlanceStep(key, "DONE", text + (TakeHome.REVIEWED.equals(h.getStatus()) && h.verdictLabel() != null
                ? ", " + h.verdictLabel().toLowerCase(Locale.ROOT) : "")));
    }

    /** What the hiring team said about the step (PIPE-58) comes with what the app knows about it. */
    private static GlanceStep marked(Data d, Application a, HiringStep step, String known, GlanceStep recorded) {
        StepStatus mark = OpeningDashboardService.marked(d, a, step);
        return mark == null ? recorded : marked(step, mark, known);
    }

    private static GlanceStep marked(HiringStep step, StepStatus mark, String known) {
        String before = known == null ? "" : known + ", ";
        return switch (mark) {
            case PASSED -> new GlanceStep(step.name(), "DONE", before + "passed");
            case NOT_PASSED -> new GlanceStep(step.name(), "FAILED", before + "failed");
            case SKIPPED -> new GlanceStep(step.name(), "SKIPPED", before + "skipped");
        };
    }

    // ---- who they are, for and against ----

    /** "5 years · Java Developer, Acme · Pune" */
    private static String background(ResumeInsight r, PortalProfile p) {
        Integer months = r == null ? null : r.experienceMonths();
        String years = p != null && p.experienceYears() != null && p.experienceYears() > 0 ? years(p.experienceYears()) : months != null && months > 0 ? years(months / 12.0) : null;
        String role = Stream.of(p == null ? null : p.currentRole(), r == null ? null : r.currentRole()).filter(StringUtils::hasText)
                .map(s -> s.replaceFirst("(?i)^not stated\\s*,?\\s*", "")).filter(StringUtils::hasText).findFirst().orElse(null);
        String place = Stream.of(p == null ? null : p.location(), r == null ? null : r.location()).filter(StringUtils::hasText).findFirst().orElse(null);
        String line = Stream.of(years, role, place).filter(StringUtils::hasText).map(String::strip).collect(Collectors.joining(" · "));
        return line.isEmpty() ? null : shorter(line);
    }

    private static String years(double years) {
        double half = Math.round(years * 2) / 2.0;
        return half < 1 ? "Under 1 year" : (half == Math.rint(half) ? String.valueOf((int) half) : String.valueOf(half)) + (half == 1 ? " year" : " years");
    }

    /** What the résumé shows for this opening; without one, what the job portal's profile or the AI interview shows. */
    private List<String> fits(Application a, Data d, ResumeInsight r, PortalProfile p) {
        List<String> resume = r == null ? List.of() : lines(r.strengths(), 2);
        if (!resume.isEmpty()) {
            return resume;
        }
        if (p != null && StringUtils.hasText(p.summary())) {
            return lines(List.of(p.summary()), 1);
        }
        AssessmentInvite ai = OpeningDashboardService.ai(d, a);
        InterviewReviews.Stored s = OpeningDashboardService.taken(ai) ? reviews.read(ai) : null;
        return s == null || s.review() == null ? List.of() : lines(s.review().strengths(), 2);
    }

    /** The scores that are below what we ask for, how long it takes, other offers, and the first thing the résumé doesn't show. */
    private static List<String> risks(Application a, Data d, ResumeInsight r, Summary code, Integer days, String otherOffers) {
        List<String> all = new ArrayList<>();
        AssessmentInvite ai = OpeningDashboardService.ai(d, a);
        if (OpeningDashboardService.taken(ai) && ai.getAiScore() != null && ai.getAiScore() < HiringProcess.AI_PASS) {
            all.add("AI interview below " + HiringProcess.AI_PASS);
        }
        if (percent(code) != null && percent(code) < HiringProcess.CODE_PASS) {
            all.add("Code below " + HiringProcess.CODE_PASS);
        }
        if (StringUtils.hasText(otherOffers)) {
            all.addAll(lines(List.of("Other offers: " + otherOffers), 1));
        }
        if (days != null && days >= LONG_WAIT) {
            all.add("Can't join within two months");
        }
        if (r != null) {
            lines(r.gaps(), 1).stream().map(g -> NOT_ON_RESUME.matcher(g).replaceAll("").replaceAll("[\\s:,.]+$", "")).filter(StringUtils::hasText)
                    .forEach(g -> all.add("Not on the résumé: " + g));
        }
        return List.copyOf(all.subList(0, Math.min(RISKS, all.size())));
    }

    /** "1 month of notice, about 31 Jan", "At once", or what they said. today: the day it is counted from. */
    static String joins(String starts, LocalDate today) {
        if (starts == null) {
            return null;
        }
        String said = starts.replaceFirst("^(?:Notice period|Can start): ", "").strip();
        Matcher months = MONTHS.matcher(said);
        Matcher days = DAYS.matcher(said);
        if (AT_ONCE.matcher(said).matches()) {
            return "At once";
        }
        if (SERVING.matcher(said).matches()) {
            return "Serving notice, ask for the last working day";
        }
        if (months.matches()) {
            int n = Integer.parseInt(months.group(1));
            return n == 0 ? "At once" : n + (n == 1 ? " month" : " months") + " of notice, about " + DAY.format(today.plusMonths(n));
        }
        if (days.matches() && days.group(2).isBlank()) {
            int n = Integer.parseInt(days.group(1));
            return n == 0 ? "At once" : n + " days of notice, about " + DAY.format(today.plusDays(n));
        }
        return said.matches("(?i)\\d+ days or less") ? "Within " + said.replaceFirst("(?i) days or less", " days") : StringUtils.capitalize(said);
    }

    /** How many days it takes them to join, as far as {@link #joins} says so; null: not known. Who serves notice is out within a month or so. */
    static Integer days(String joins, LocalDate today) {
        if (joins == null || joins.equals("At once")) {
            return joins == null ? null : 0;
        }
        Matcher notice = NOTICE.matcher(joins);
        if (notice.find()) {
            return Integer.parseInt(notice.group(1)) * switch (notice.group(2)) {
                case "month" -> 30;
                case "week" -> 7;
                default -> 1;
            };
        }
        if (joins.startsWith("Serving notice")) {
            return 30;
        }
        try {
            return (int) Math.max(0, ChronoUnit.DAYS.between(today, LocalDate.parse(joins, DATE)));
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    // ---- small things ----

    private static List<String> lines(List<String> all, int most) {
        return all == null ? List.of() : all.stream().filter(StringUtils::hasText).map(s -> PayWords.leaveOut(s).replace(PayWords.LEFT_OUT, "").replaceAll("\\s+", " ").strip())
                .filter(StringUtils::hasText).limit(most).map(AtAGlance::shorter).map(s -> s.replaceAll("\\.$", "")).toList();
    }

    private static String shorter(String s) {
        int end = s.length() <= LINE ? -1 : s.lastIndexOf(' ', LINE);
        return s.length() <= LINE ? s : s.substring(0, end < 0 ? LINE : end).replaceAll("[\\s,;:(]+$", "") + "…";
    }

    private static String day(Instant at) {
        return DAY.format(at.atZone(DayProgressService.INDIA));
    }
}
