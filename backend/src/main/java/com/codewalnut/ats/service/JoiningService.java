package com.codewalnut.ats.service;

import com.codewalnut.ats.client.InterviewAgent;
import com.codewalnut.ats.domain.AppUser;
import com.codewalnut.ats.domain.Application;
import com.codewalnut.ats.domain.AssessmentInvite;
import com.codewalnut.ats.domain.AuditAction;
import com.codewalnut.ats.domain.Interview;
import com.codewalnut.ats.domain.InterviewRound;
import com.codewalnut.ats.domain.InterviewStatus;
import com.codewalnut.ats.domain.JoiningFacts;
import com.codewalnut.ats.dto.FeedbackDtos.HrFacts;
import com.codewalnut.ats.dto.JoiningDtos.Fact;
import com.codewalnut.ats.dto.JoiningDtos.Joining;
import com.codewalnut.ats.dto.JoiningDtos.JoiningRequest;
import com.codewalnut.ats.dto.TrackerDtos.PortalProfile;
import com.codewalnut.ats.repository.ApplicationRepository;
import com.codewalnut.ats.repository.AssessmentInviteRepository;
import com.codewalnut.ats.repository.InterviewRepository;
import com.codewalnut.ats.repository.JoiningFactsRepository;
import com.codewalnut.ats.security.AccessPolicy;
import com.codewalnut.ats.security.Capability;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * CAND-13 "Will they join?": when they can start, their notice, their salary now and what they expect, and other offers. What the hiring
 * team wrote down counts first; a part nobody wrote down shows what the candidate said elsewhere, and where. Salaries go only to people
 * who may see pay, and reading them is audited.
 */
@Service
@RequiredArgsConstructor
public class JoiningService {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH);
    /** The AI is asked to leave out what wasn't said, and sometimes says so instead. */
    private static final Pattern NOT_SAID = Pattern.compile(
            "(?i)\\W*(?:n/?a|none|nil|unknown|not (?:said|stated|given|mentioned|specified|provided|discussed|disclosed|available|applicable|asked)\\b.*)?\\W*");

    private static final int STARTS = 120;

    private final JoiningFactsRepository facts;
    private final ApplicationRepository applications;
    private final InterviewRepository interviews;
    private final AssessmentInviteRepository invites;
    private final InterviewFeedbackService feedback;
    private final InterviewReviews reviews;
    private final AccessPolicy accessPolicy;
    private final AuditService auditService;

    /** What they said in one place. */
    private record Said(String from, Instant at, String available, String notice, String expectedPay) {}

    @Transactional
    public Joining of(AppUser actor, UUID applicationId) {
        accessPolicy.require(actor, Capability.VIEW_CANDIDATES);
        return view(actor, application(applicationId));
    }

    @Transactional
    public Joining save(AppUser actor, UUID applicationId, JoiningRequest request) {
        accessPolicy.require(actor, Capability.MANAGE_JOBS);
        accessPolicy.require(actor, Capability.VIEW_CANDIDATES);
        Application a = application(applicationId);
        UUID candidateId = a.getCandidate().getId();
        JoiningFacts f = facts.findByCandidateId(candidateId).orElseGet(() -> JoiningFacts.builder().candidateId(candidateId).build());
        f.setAvailableFrom(text(request.availableFrom()));
        f.setNoticePeriod(text(request.noticePeriod()));
        f.setCurrentPay(text(request.currentPay()));
        f.setExpectedPay(text(request.expectedPay()));
        f.setOtherOffers(text(request.otherOffers()));
        f.setGoodToKnow(text(request.goodToKnow()));
        f.setSavedBy(actor.getEmail());
        f.setSavedAt(Instant.now());
        facts.saveAndFlush(f);
        // That it was saved, not what: pay stays out of the audit log.
        auditService.record(actor, AuditAction.JOINING_FACTS_SAVED, "Candidate", candidateId, Map.of("applicationId", a.getId()));
        return view(actor, a);
    }

    /**
     * PIPE-69: when each of them can start, in a few words for the tracker: what the team wrote, else the notice period they named in
     * the AI interview, else the one in their job portal profile. Never an amount of pay.
     */
    Map<UUID, String> starts(Collection<Application> people, OpeningDashboardService.Data d) {
        Map<UUID, JoiningFacts> written = facts.findByCandidateIdIn(people.stream().map(a -> a.getCandidate().getId()).collect(Collectors.toSet())).stream()
                .collect(Collectors.toMap(JoiningFacts::getCandidateId, f -> f));
        Map<UUID, String> starts = new HashMap<>();
        for (Application a : people) {
            JoiningFacts f = written.getOrDefault(a.getCandidate().getId(), new JoiningFacts());
            List<Said> said = new ArrayList<>();
            d.invites().getOrDefault(a.getId(), List.of()).forEach(i -> aiInterview(i, said));
            profile(a, said);
            Fact notice = first(f.getNoticePeriod(), f, said, Said::notice);
            String text = f.getAvailableFrom() != null ? "Can start: " + f.getAvailableFrom() : notice != null ? "Notice period: " + notice.text() : null;
            if (text != null) {
                String line = PayWords.leaveOutAmounts(text.replaceAll("\\s+", " ")).replace(PayWords.LEFT_OUT, "").strip().replaceAll("[.\\s]+$", "");
                starts.put(a.getId(), line.length() > STARTS ? line.substring(0, STARTS).strip() + "…" : line);
            }
        }
        return starts;
    }

    private Application application(UUID id) {
        return applications.findById(id).orElseThrow(() -> new NotFoundException("Candidate not found"));
    }

    private Joining view(AppUser actor, Application a) {
        UUID candidateId = a.getCandidate().getId();
        JoiningFacts f = facts.findByCandidateId(candidateId).orElseGet(JoiningFacts::new);
        List<Said> said = said(candidateId);
        boolean pay = seesPay(actor);
        Fact current = pay ? wrote(f.getCurrentPay(), f) : null;
        Fact expected = pay ? first(f.getExpectedPay(), f, said, Said::expectedPay) : null;
        if (current != null || expected != null) {
            auditService.record(actor, AuditAction.JOINING_PAY_VIEWED, "Candidate", candidateId, Map.of("applicationId", a.getId()));
        }
        return new Joining(shown(first(f.getAvailableFrom(), f, said, Said::available), pay), shown(first(f.getNoticePeriod(), f, said, Said::notice), pay),
                current, expected, shown(wrote(f.getOtherOffers(), f), pay), shown(wrote(f.getGoodToKnow(), f), pay), pay, f.getSavedBy(), f.getSavedAt());
    }

    /** The people who hire, and those who write or approve offers. */
    private boolean seesPay(AppUser actor) {
        return accessPolicy.has(actor, Capability.MANAGE_JOBS) || accessPolicy.has(actor, Capability.MANAGE_OFFERS)
                || accessPolicy.has(actor, Capability.APPROVE_OFFERS);
    }

    /** The HR round first, then the AI interviews, latest first, then the job portal's profile. */
    private List<Said> said(UUID candidateId) {
        List<Application> all = applications.findByCandidateIdOrderByCreatedAtDesc(candidateId);
        List<Said> said = new ArrayList<>();
        interviews.findByApplicationIdIn(all.stream().map(Application::getId).toList()).stream()
                .filter(i -> i.getRound() == InterviewRound.HR && i.getStatus() != InterviewStatus.CANCELLED)
                .sorted(Comparator.comparing(Interview::getStartAt).reversed()).forEach(i -> {
                    HrFacts hr = feedback.hrFacts(i.getId());
                    if (hr != null) {
                        said.add(new Said("HR round", i.getStartAt(), hr.canJoinOn() == null ? null : DAY.format(hr.canJoinOn()), hr.noticePeriod(),
                                hr.expectedPay()));
                    }
                });
        for (AssessmentInvite i : invites.findByApplicationCandidateIdOrderBySentAtDesc(candidateId)) {
            aiInterview(i, said);
        }
        all.forEach(a -> profile(a, said));
        return said;
    }

    private void aiInterview(AssessmentInvite i, List<Said> said) {
        InterviewReviews.Stored stored = i.getStatus() == AssessmentInvite.Status.SUBMITTED ? reviews.read(i) : null;
        InterviewAgent.Review r = stored == null ? null : stored.review();
        if (r != null) {
            said.add(new Said("AI interview", i.getSubmittedAt(), null, r.noticePeriod(), r.expectedSalary()));
        }
    }

    private static void profile(Application a, List<Said> said) {
        PortalProfile p = PortalProfile.read(a.getPortalProfile());
        if (p != null) {
            said.add(new Said((p.source() == null ? "Job portal" : p.source()) + " profile", a.getCreatedAt(), null, p.noticePeriod(), null));
        }
    }

    private static Fact first(String written, JoiningFacts f, List<Said> said, Function<Said, String> part) {
        if (written != null) {
            return wrote(written, f);
        }
        return said.stream().filter(s -> part.apply(s) != null && !NOT_SAID.matcher(part.apply(s)).matches()).findFirst()
                .map(s -> new Fact(part.apply(s).strip(), s.from(), s.at())).orElse(null);
    }

    private static Fact wrote(String text, JoiningFacts f) {
        return text == null ? null : new Fact(text, null, f.getSavedAt());
    }

    private static Fact shown(Fact fact, boolean pay) {
        return fact == null || pay ? fact : new Fact(PayWords.leaveOut(fact.text()), fact.from(), fact.at());
    }

    private static String text(String s) {
        return s == null || s.isBlank() ? null : s.strip();
    }
}
