package com.codewalnut.ats.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.codewalnut.ats.domain.Assessment;
import com.codewalnut.ats.domain.AssessmentInvite;
import com.codewalnut.ats.domain.DocumentRequest;
import com.codewalnut.ats.domain.Interview;
import com.codewalnut.ats.domain.Stage;
import com.codewalnut.ats.dto.WorkflowDtos.ClientStatus;
import com.codewalnut.ats.dto.WorkflowDtos.Contact;
import com.codewalnut.ats.dto.WorkflowDtos.InterviewStatus;
import com.codewalnut.ats.dto.WorkflowDtos.NextStep;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The suggested next steps in the workflow view (WF-04). */
class WorkflowRulesTest {

    private static final Instant NOW = Instant.parse("2026-10-06T06:00:00Z");
    private static final Contact CONTACTED = new Contact(NOW.minus(Duration.ofDays(1)), "Email", "recruiter@codewalnut.test");

    private static NextStep step(Stage stage, boolean clientOpening, AssessmentInvite invite, InterviewStatus interview,
            Interview interviewRow, ClientStatus client, List<DocumentRequest> docs, Duration inStage) {
        return WorkflowService.nextStep(stage, clientOpening, CONTACTED, false, invite, interview, interviewRow, client, docs,
                NOW.minus(inStage), NOW.minus(Duration.ofDays(10)), NOW);
    }

    private static AssessmentInvite invite(AssessmentInvite.Status status, Duration sentAgo, Integer percent) {
        return AssessmentInvite.builder().status(status).sentAt(NOW.minus(sentAgo)).percent(percent)
                .assessment(Assessment.builder().title("Java basics").passPercent(60).build()).build();
    }

    @Test
    void testsAreChasedThenReviewed() {
        assertThat(step(Stage.SOURCED, false, invite(AssessmentInvite.Status.SENT, Duration.ofHours(5), null), null, null, null,
                List.of(), Duration.ofDays(1)).code()).isEqualTo("WAIT_TEST");
        NextStep remind = step(Stage.SOURCED, false, invite(AssessmentInvite.Status.SENT, Duration.ofDays(3), null), null, null,
                null, List.of(), Duration.ofDays(3));
        assertThat(remind.code()).isEqualTo("REMIND_TEST");
        assertThat(remind.urgent()).isTrue();
        assertThat(step(Stage.SOURCED, false, invite(AssessmentInvite.Status.SUBMITTED, Duration.ofDays(1), 80), null, null, null,
                List.of(), Duration.ofDays(1)).code()).isEqualTo("REVIEW_TEST");
    }

    @Test
    void interviewsNeedFeedbackThenADecision() {
        Interview held = Interview.builder().startAt(NOW.minus(Duration.ofDays(2))).endAt(NOW.minus(Duration.ofDays(2)).plusSeconds(2700)).build();
        NextStep feedback = step(Stage.SOURCED, false, null, new InterviewStatus(null, "DONE", held.getStartAt(), 0, 2), held, null,
                List.of(), Duration.ofDays(4));
        assertThat(feedback.code()).isEqualTo("FEEDBACK");
        assertThat(feedback.urgent()).isTrue();
        assertThat(step(Stage.INTERVIEWED, false, null, new InterviewStatus(null, "DONE", held.getStartAt(), 2, 2), held, null,
                List.of(), Duration.ofDays(1)).code()).isEqualTo("DECIDE");
        assertThat(step(Stage.SELECTED_FOR_INTERVIEW, false, null, new InterviewStatus(null, "DONE", held.getStartAt(), 2, 2), held, null,
                List.of(), Duration.ofDays(1)).code()).isEqualTo("DECIDE");
        assertThat(step(Stage.SELECTED_FOR_INTERVIEW, false, null, null, null, null, List.of(), Duration.ofDays(1))).isNull();
    }

    /** INT-42: the HR round comes after a yes from every in-person-round interviewer, and never over something more pressing. */
    @Test
    void theHrRoundFollowsTheInterviewersYes() {
        java.util.UUID id = java.util.UUID.randomUUID();
        Interview inPerson = Interview.builder().id(id).round(com.codewalnut.ats.domain.InterviewRound.IN_PERSON).startAt(NOW.minus(Duration.ofDays(2))).build();
        NextStep decide = new NextStep("DECIDE", "Decide", false);
        var both = java.util.Map.of(id, java.util.Set.of("priya@codewalnut.test", "dev@codewalnut.test"));
        var yes = answer(com.codewalnut.ats.domain.InterviewFeedback.Recommendation.YES);
        var no = answer(com.codewalnut.ats.domain.InterviewFeedback.Recommendation.NO);
        var noShow = answer(null);

        NextStep hr = WorkflowService.hrRound(decide, Stage.INTERVIEWED, inPerson, null, false, java.util.Map.of(id, List.of(yes, yes)), both, NOW);
        assertThat(hr.code()).isEqualTo("HR_ROUND");
        assertThat(hr.urgent()).isTrue();
        assertThat(WorkflowService.hrRound(decide, Stage.INTERVIEWED, inPerson, null, true, java.util.Map.of(id, List.of(yes, yes)), both, NOW).code())
                .isEqualTo("HR_ROUND_ARRANGING");
        // One answer of two, a no, or a no-show: not yet.
        for (var given : List.of(List.of(yes), List.of(yes, no), List.of(yes, noShow))) {
            assertThat(WorkflowService.hrRound(decide, Stage.INTERVIEWED, inPerson, null, false, java.util.Map.of(id, given), both, NOW)).isSameAs(decide);
        }
        // HR round booked, an offer already out, no in person interview, or a candidate waiting for a reply.
        var answers = java.util.Map.of(id, List.of(yes, yes));
        Interview hrInterview = Interview.builder().id(java.util.UUID.randomUUID()).startAt(NOW).build();
        var all = java.util.Map.of(id, both.get(id), hrInterview.getId(), java.util.Set.of("hr@codewalnut.test"));
        assertThat(WorkflowService.hrRound(decide, Stage.INTERVIEWED, inPerson, hrInterview, false, answers, all, NOW)).isSameAs(decide);
        assertThat(WorkflowService.hrRound(decide, Stage.INTERVIEWED, inPerson, hrInterview, false,
                java.util.Map.of(id, List.of(yes, yes), hrInterview.getId(), List.of(yes)), all, NOW).label()).contains("HR makes the offer");
        // OFR-10: with an offer on its way there is nothing to decide, but a candidate's message still comes first.
        assertThat(WorkflowService.offerStep(decide, com.codewalnut.ats.domain.OfferStatus.WITH_FINANCE).label()).contains("Finance is approving");
        assertThat(WorkflowService.offerStep(new NextStep("REPLY", "Reply", true), com.codewalnut.ats.domain.OfferStatus.WITH_FINANCE).code()).isEqualTo("REPLY");
        assertThat(WorkflowService.offerStep(decide, null)).isSameAs(decide);
        assertThat(WorkflowService.hrRound(decide, Stage.OFFER_SENT, inPerson, null, false, answers, both, NOW)).isSameAs(decide);
        assertThat(WorkflowService.hrRound(decide, Stage.INTERVIEWED, null, null, false, answers, both, NOW)).isSameAs(decide);
        NextStep reply = new NextStep("REPLY", "Reply", true);
        assertThat(WorkflowService.hrRound(reply, Stage.INTERVIEWED, inPerson, null, false, answers, both, NOW)).isSameAs(reply);
    }

    private static com.codewalnut.ats.domain.InterviewFeedback answer(com.codewalnut.ats.domain.InterviewFeedback.Recommendation r) {
        return com.codewalnut.ats.domain.InterviewFeedback.builder().recommendation(r).submittedAt(NOW.minus(Duration.ofDays(2))).build();
    }

    @Test
    void clientOpeningsShareThenFollowUp() {
        assertThat(step(Stage.SHORTLISTED, true, null, null, null, null, List.of(), Duration.ofDays(1)).code()).isEqualTo("SHARE");
        NextStep followUp = step(Stage.SHORTLISTED, true, null, null, null,
                new ClientStatus("Blend", NOW.minus(Duration.ofDays(5)), null), List.of(), Duration.ofDays(5));
        assertThat(followUp.code()).isEqualTo("CLIENT_FOLLOW_UP");
        assertThat(followUp.urgent()).isTrue();
        assertThat(step(Stage.SHORTLISTED, false, null, null, null, null, List.of(), Duration.ofDays(1)).code()).isEqualTo("DECIDE");
    }

    @Test
    void documentsAndOffers() {
        DocumentRequest old = DocumentRequest.builder().requestedAt(NOW.minus(Duration.ofDays(5))).build();
        assertThat(step(Stage.OFFER_SENT, false, null, null, null, null, List.of(old), Duration.ofDays(5)).code()).isEqualTo("CHASE_DOCS");
        NextStep offer = step(Stage.OFFER_SENT, false, null, null, null, null, List.of(), Duration.ofDays(4));
        assertThat(offer.code()).isEqualTo("OFFER_FOLLOW_UP");
        assertThat(offer.urgent()).isTrue();
        assertThat(step(Stage.JOINED, false, null, null, null, null, List.of(), Duration.ofDays(3))).isNull();
    }
}
