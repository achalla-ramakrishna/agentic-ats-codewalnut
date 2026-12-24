package com.codewalnut.ats.service;

import com.codewalnut.ats.dto.AiInterviewDtos.AreaView;
import com.codewalnut.ats.dto.AiInterviewDtos.InterviewReview;
import com.codewalnut.ats.dto.AiInterviewDtos.PhaseView;
import com.codewalnut.ats.dto.AssessmentDtos.AnswerReview;
import com.codewalnut.ats.dto.AssessmentDtos.InviteDetail;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * INT-08, INT-49: interviewers never see a candidate's salary. AI interviews ask about it, so for them the "joining"
 * questions, any other answer that speaks of pay, and every sentence of a review that does, are left out before
 * anything leaves the server.
 */
final class SalaryMentions {

    private static final Pattern PAY = Pattern.compile("\\b(salary|salaries|ctc|compensation|remuneration|stipend|lpa|lakhs?|lacs?|per annum"
            + "|take[- ]home pay|(current|expected|salary|pay) (package|pay))\\b|₹", Pattern.CASE_INSENSITIVE);
    /** Notice period, salary and location: follow-ups there may give the number without the word. */
    private static final String JOINING = "READINESS";

    private SalaryMentions() {}

    static boolean in(String text) {
        return text != null && PAY.matcher(text).find();
    }

    /** The text without the sentences that speak of pay; null when nothing is left. */
    static String strip(String text) {
        if (!in(text)) {
            return text;
        }
        String kept = Stream.of(text.split("(?<=[.!?;])\\s+|(?<=\\n)")).filter(s -> !in(s)).collect(Collectors.joining(" ")).strip();
        return kept.isEmpty() ? null : kept;
    }

    static List<String> strip(List<String> texts) {
        return texts == null ? List.of() : texts.stream().map(SalaryMentions::strip).filter(t -> t != null && !t.isBlank()).toList();
    }

    static InviteDetail strip(InviteDetail d) {
        return new InviteDetail(d.invite(), d.answers().stream().filter(a -> !aboutPay(a)).toList(), d.sections(), d.activity(), strip(d.review()));
    }

    private static boolean aboutPay(AnswerReview a) {
        return JOINING.equalsIgnoreCase(a.section()) || in(a.prompt()) || a.given().stream().anyMatch(SalaryMentions::in)
                || (a.transcript() != null && in(a.transcript().original()));
    }

    private static InterviewReview strip(InterviewReview r) {
        if (r == null) {
            return null;
        }
        return new InterviewReview(r.status(), r.usesAi(), r.aiScore(), r.markedPercent(),
                r.areas().stream().map(a -> new AreaView(a.area(), a.label(), a.weight(), a.rating(), orEmpty(a.reason()), orEmpty(a.evidence()))).toList(),
                r.phases().stream().map(p -> new PhaseView(p.phase(), p.label(), p.rating(), orEmpty(p.note()))).toList(),
                strip(r.summary()), strip(r.strengths()), strip(r.toCheck()), strip(r.noticePeriod()), null, r.reviewedAt());
    }

    private static String orEmpty(String text) {
        String kept = strip(text);
        return kept == null ? "" : kept;
    }
}
