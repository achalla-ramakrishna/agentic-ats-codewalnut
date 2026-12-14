package com.codewalnut.ats.client;

import com.codewalnut.ats.client.InterviewAgent.CallExchange;
import com.codewalnut.ats.client.InterviewAgent.CallTurn;
import com.codewalnut.ats.client.InterviewAgent.Job;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The built-in plan for a 15-minute AI call (AINT-29): the questions asked when no AI is set up, and the fallback
 * when the AI can't answer in time, so a call never stalls. Same order as the AI follows.
 *
 * <p>The plan fits the opening (AINT-30): freshers and interns are asked about their studies, college projects and
 * availability instead of their current job, notice period and salary; Java full-stack openings get technical
 * questions on Java, Spring Boot, the front end and SQL.
 */
public final class CallScript {

    private CallScript() {}

    private record Step(String phase, String question) {}

    /** Who the call is for, from the opening's title and description. */
    public record Profile(boolean fresher, boolean javaFullStack) {

        public static Profile of(Job job) {
            String title = job == null || job.title() == null ? "" : job.title().toLowerCase(Locale.ROOT);
            String text = title + "\n" + (job == null || job.description() == null ? "" : job.description().toLowerCase(Locale.ROOT));
            boolean fresher = title.matches("(?s).*\\b(intern|interns|internship|fresher|freshers|trainee|graduate|campus)\\b.*");
            boolean java = text.matches("(?s).*\\bjava\\b.*");
            boolean fullStack = text.matches("(?s).*\\bfull[ -]?stack\\b.*")
                    || (text.matches("(?s).*\\bspring\\b.*") && text.matches("(?s).*\\b(react|angular|front[ -]?end)\\b.*"));
            return new Profile(fresher, java && fullStack);
        }
    }

    private static final List<Step> EXPERIENCED_START = List.of(
            new Step("EXPERIENCE", "What does your current team build, and what are you personally responsible for?"),
            new Step("PROJECTS", "Tell me about a recent project you're proud of. What problem did it solve, and which part did you build yourself?"),
            new Step("PROJECTS", "What was the hardest problem in that project, and how did you solve it?"));

    private static final List<Step> FRESHER_START = List.of(
            new Step("EXPERIENCE", "Tell me about your studies: which programme you're in, when you graduate, and which subject you enjoyed most."),
            new Step("PROJECTS", "Tell me about a college or personal project you built. What did it do, and which part did you build yourself?"),
            new Step("PROJECTS", "What was the hardest bug or problem in that project, and how did you fix it?"));

    private static final List<Step> GENERAL_TECH = List.of(
            new Step("TECHNICAL", "Suppose a page or an API you built has become slow. How would you find the cause, and how would you fix it?"));

    private static final List<Step> FRESHER_TECH = List.of(
            new Step("TECHNICAL", "How does the front end of one of your projects talk to its back end? Walk me through what happens when a user submits a form."),
            new Step("TECHNICAL", "Suppose a page you built has become slow. How would you find the cause, and how would you fix it?"));

    private static final List<Step> JAVA_FULL_STACK_TECH = List.of(
            new Step("TECHNICAL", "In a Spring Boot service you built, how does a request travel from the controller to the database, and how do you handle validation and errors?"),
            new Step("TECHNICAL", "On the front end, how do you manage state and API calls in React or Angular, and how do you keep the page fast?"),
            new Step("TECHNICAL", "A screen that lists orders has become slow as the data grew. How would you find whether the problem is in the UI, the API or the SQL, and fix it?"));

    private static final List<Step> JAVA_FULL_STACK_FRESHER_TECH = List.of(
            new Step("TECHNICAL", "In Java, what's the difference between an interface and an abstract class, and where did you use one in your project?"),
            new Step("TECHNICAL", "Walk me through what happens when a user submits a form in your project: from the click in the browser, to the Java back end, to the database."),
            new Step("TECHNICAL", "How would you design the tables for students and the courses they enrol in, and how would you list the students in one course with SQL?"));

    private static final List<Step> EXPERIENCED_END = List.of(
            new Step("SOFT_SKILLS", "Why are you interested in this role, and what would you like to be doing in two years?"),
            new Step("READINESS", "What is your notice period, and how soon could you join?"),
            new Step("READINESS", "What are your current and expected salary?"),
            new Step("READINESS", "Where are you based, and are you comfortable with the role's location and working from the office when needed?"),
            new Step("SOFT_SKILLS", "Last one: do you have any questions for us? I'll pass them on to the team."));

    private static final List<Step> FRESHER_END = List.of(
            new Step("SOFT_SKILLS", "How do you use AI tools like ChatGPT or Copilot when you code, and how do you check that what they give you is right?"),
            new Step("SOFT_SKILLS", "Why are you interested in this role, and what would you like to learn in your first year?"),
            new Step("READINESS", "When do you finish your course, and from when could you work with us full time?"),
            new Step("READINESS", "Are you comfortable with the role's location, working from the office, and the stipend or salary in the job description?"),
            new Step("SOFT_SKILLS", "Last one: do you have any questions for us? I'll pass them on to the team."));

    static List<Step> plan(Profile p) {
        List<Step> steps = new ArrayList<>(p.fresher() ? FRESHER_START : EXPERIENCED_START);
        steps.addAll(p.javaFullStack() ? (p.fresher() ? JAVA_FULL_STACK_FRESHER_TECH : JAVA_FULL_STACK_TECH)
                : (p.fresher() ? FRESHER_TECH : GENERAL_TECH));
        steps.addAll(p.fresher() ? FRESHER_END : EXPERIENCED_END);
        return steps;
    }

    /** The questions of the fixed plan for an opening, in order (without the opening and the goodbye). */
    public static List<String> questions(Job job) {
        return plan(Profile.of(job)).stream().map(Step::question).toList();
    }

    /** Extra instructions for the AI for this opening, or "" when the general plan fits. */
    public static String guidance(Job job) {
        Profile p = Profile.of(job);
        StringBuilder g = new StringBuilder();
        if (p.fresher()) {
            g.append("The candidate is a student or fresh graduate. Don't ask about a current job, team, notice period or current "
                    + "salary. Ask about their studies, a college or personal project and their own part in it, how they use AI "
                    + "tools when coding, when they finish their course and can join full time, and whether the location, office "
                    + "work and the stipend or salary in the job description suit them. Keep technical questions at a "
                    + "fresher's level.\n");
        }
        if (p.javaFullStack()) {
            g.append("This is a Java full-stack role: ask two or three technical questions across core Java, Spring Boot "
                    + "(REST, validation, error handling, JPA), the front end (React or Angular: state, API calls, performance) "
                    + "and SQL (joins, indexes), ideally about something the candidate built.\n");
        }
        return g.toString();
    }

    /** The first question: a greeting and the introduction. Always the same, so the call starts at once. */
    public static String opening(String firstName, Job job) {
        String name = firstName == null || firstName.isBlank() ? "" : " " + firstName;
        String title = job == null || job.title() == null ? "this" : "the " + job.title();
        String ask = Profile.of(job).fresher()
                ? "what you're studying, and the technologies you enjoy working with most."
                : "your current role, and how many years you've worked with the main technologies on your résumé.";
        return "Hi" + name + ", thanks for joining. I'm CodeWalnut's AI interviewer, and this is a short 15-minute coffee chat about "
                + title + " role. Answer in your own words, as you would with a person. To start, please introduce yourself: " + ask;
    }

    /** What the AI says when the call ends. */
    public static final String CLOSING = "Thank you, that's everything for today. The team will review your answers and get back to you soon. All the best!";

    /** The next scripted question after the answers so far (the opening is turn 1), or done when the plan is covered. */
    public static CallTurn next(Job job, List<CallExchange> history) {
        List<Step> plan = plan(Profile.of(job));
        int asked = Math.max(0, history.size() - 1); // without the opening
        if (asked >= plan.size()) {
            return new CallTurn("SOFT_SKILLS", CLOSING, true);
        }
        Step s = plan.get(asked);
        return new CallTurn(s.phase(), s.question(), false);
    }
}
