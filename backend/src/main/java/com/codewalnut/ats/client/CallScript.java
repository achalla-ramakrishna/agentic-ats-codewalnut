package com.codewalnut.ats.client;

import com.codewalnut.ats.client.InterviewAgent.CallExchange;
import com.codewalnut.ats.client.InterviewAgent.CallTurn;
import java.util.List;

/**
 * The built-in plan for a 15-minute AI call (AINT-29): the questions asked when no AI is set up, and the fallback
 * when the AI can't answer in time, so a call never stalls. Same order as the AI follows.
 */
public final class CallScript {

    private CallScript() {}

    private record Step(String phase, String question) {}

    private static final List<Step> PLAN = List.of(
            new Step("EXPERIENCE", "What does your current team build, and what are you personally responsible for?"),
            new Step("PROJECTS", "Tell me about a recent project you're proud of. What problem did it solve, and which part did you build yourself?"),
            new Step("PROJECTS", "What was the hardest problem in that project, and how did you solve it?"),
            new Step("TECHNICAL", "Suppose a page or an API you built has become slow. How would you find the cause, and how would you fix it?"),
            new Step("SOFT_SKILLS", "Why are you interested in this role, and what would you like to be doing in two years?"),
            new Step("READINESS", "What is your notice period, and how soon could you join?"),
            new Step("READINESS", "What are your current and expected salary?"),
            new Step("READINESS", "Where are you based, and are you comfortable with the role's location and working from the office when needed?"),
            new Step("SOFT_SKILLS", "Last one: do you have any questions for us? I'll pass them on to the team."));

    /** The first question: a greeting and the introduction. Always the same, so the call starts at once. */
    public static String opening(String firstName, String jobTitle) {
        String name = firstName == null || firstName.isBlank() ? "" : " " + firstName;
        return "Hi" + name + ", thanks for joining. I'm CodeWalnut's AI interviewer, and this is a short 15-minute call about the "
                + jobTitle + " role. Answer in your own words, as you would with a person. To start, please introduce yourself: "
                + "your current role, and how many years you've worked with the main technologies on your résumé.";
    }

    /** What the AI says when the call ends. */
    public static final String CLOSING = "Thank you, that's everything for today. The team will review your answers and get back to you soon. All the best!";

    /** The next scripted question after the answers so far (the opening is turn 1), or done when the plan is covered. */
    public static CallTurn next(List<CallExchange> history) {
        int asked = Math.max(0, history.size() - 1); // without the opening
        if (asked >= PLAN.size()) {
            return new CallTurn("SOFT_SKILLS", CLOSING, true);
        }
        Step s = PLAN.get(asked);
        return new CallTurn(s.phase(), s.question(), false);
    }
}
