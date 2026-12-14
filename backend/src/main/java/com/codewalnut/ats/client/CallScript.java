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

    // ---- the AI Tech Interview (AINT-33): 25 minutes, deeper technical questions ----

    private static final List<Step> TECH_JAVA_FULL_STACK = List.of(
            new Step("ARCHITECTURE", "In that project, which part was hardest to get right, and what trade-offs did you make?"),
            new Step("TECHNICAL", "How does a HashMap work inside, and what happens when two keys have the same hash code?"),
            new Step("TECHNICAL", "How would you make a piece of Java code thread-safe, and when would you use a ConcurrentHashMap or a lock instead?"),
            new Step("TECHNICAL", "How does dependency injection work in Spring Boot, and what's the difference between a component, a service and a repository?"),
            new Step("TECHNICAL", "How do you handle transactions in Spring, and what happens when a transactional method calls another method in the same class?"),
            new Step("TECHNICAL", "A query on a large orders table has become slow. How would you find out why, and what would you try to fix it?"),
            new Step("TECHNICAL", "In React or Angular, what causes a screen to re-render more than it should, and how do you prevent it?"),
            new Step("ARCHITECTURE", "How would you design a REST API for booking a seat on a flight, so that two people can never book the same seat?"),
            new Step("ARCHITECTURE", "How would you secure that API: signing in, tokens, and checking what each user is allowed to do?"),
            new Step("TECHNICAL", "Right after a deploy, production starts returning a lot of 500 errors. Walk me through your first fifteen minutes."),
            new Step("SOFT_SKILLS", "Tell me about a code review where you disagreed with someone. What happened, and how did you settle it?"));

    private static final List<Step> TECH_JAVA_FULL_STACK_FRESHER = List.of(
            new Step("ARCHITECTURE", "In that project, which part was hardest to build, and why did you build it the way you did?"),
            new Step("TECHNICAL", "What's the difference between an ArrayList and a LinkedList in Java, and when would you pick each?"),
            new Step("TECHNICAL", "What are checked and unchecked exceptions in Java? Give me an example of each."),
            new Step("TECHNICAL", "Explain polymorphism with an example from code you've written."),
            new Step("TECHNICAL", "Walk me through building one REST endpoint in Spring Boot that returns a list of students from a database."),
            new Step("TECHNICAL", "What's the difference between an inner join and a left join, and when would you need a left join?"),
            new Step("TECHNICAL", "In React, what's the difference between props and state, and what is useEffect used for?"),
            new Step("ARCHITECTURE", "How would you design a small library system: which tables would you create, and which APIs would the front end call?"),
            new Step("TECHNICAL", "Your page goes blank after you click a button. How would you find the problem?"),
            new Step("SOFT_SKILLS", "When ChatGPT or Copilot gives you code, how do you check it is correct before you use it?"));

    private static final List<Step> TECH_FRESHER = List.of(
            new Step("ARCHITECTURE", "In that project, which part was hardest to build, and why did you build it the way you did?"),
            new Step("TECHNICAL", "In JavaScript, what's the difference between double equals and triple equals, and between let, const and var?"),
            new Step("TECHNICAL", "In React, what's the difference between props and state, and what is useEffect used for?"),
            new Step("TECHNICAL", "How would you show a list from an API on a page, including while it's loading and when the call fails?"),
            new Step("TECHNICAL", "How do you make a page layout work well on both a phone and a laptop?"),
            new Step("TECHNICAL", "What happens, step by step, between typing a website address in the browser and seeing the page?"),
            new Step("TECHNICAL", "Your page goes blank after you click a button. How would you find the problem?"),
            new Step("SOFT_SKILLS", "When ChatGPT or Copilot gives you code, how do you check it is correct before you use it?"));

    private static final List<Step> TECH_GENERAL = List.of(
            new Step("ARCHITECTURE", "In that project, which part was hardest to get right, and what trade-offs did you make?"),
            new Step("TECHNICAL", "How do you make sure your code works: what do you test, and how?"),
            new Step("TECHNICAL", "A page or an API you own has become slow as the data grew. How would you find the cause and fix it?"),
            new Step("ARCHITECTURE", "How would you design an API for booking a meeting room, so that two people can never book the same slot?"),
            new Step("ARCHITECTURE", "How would you secure that API: signing in, and checking what each user is allowed to do?"),
            new Step("TECHNICAL", "Right after a release, users report errors. Walk me through your first fifteen minutes."),
            new Step("SOFT_SKILLS", "Tell me about a code review where you disagreed with someone. What happened?"));

    private static final Step TECH_LAST = new Step("SOFT_SKILLS", "That's all my questions. Do you have any questions for us? I'll pass them on to the team.");

    static List<Step> techPlan(Profile p) {
        List<Step> steps = new ArrayList<>(p.javaFullStack() ? (p.fresher() ? TECH_JAVA_FULL_STACK_FRESHER : TECH_JAVA_FULL_STACK)
                : p.fresher() ? TECH_FRESHER : TECH_GENERAL);
        steps.add(TECH_LAST);
        return steps;
    }

    /** The questions of the AI Tech Interview's fixed plan for an opening, in order (without the opening and goodbye). */
    public static List<String> techQuestions(Job job) {
        return techPlan(Profile.of(job)).stream().map(Step::question).toList();
    }

    /** The AI Tech Interview's first question: a greeting and a project to dive into. */
    public static String techOpening(String firstName, Job job) {
        String name = firstName == null || firstName.isBlank() ? "" : " " + firstName;
        String title = job == null || job.title() == null ? "this" : "the " + job.title();
        String project = Profile.of(job).fresher() ? "a college or personal project you built" : "one project you know really well";
        return "Hi" + name + ", welcome back, and well done on the coffee chat. This is a 25-minute technical interview for "
                + title + " role. Think out loud, and it's fine to take a moment before answering. To start, pick " + project
                + " and walk me through how it works: the main parts, and how they talk to each other.";
    }

    /** Extra instructions for the AI on the Tech Interview for this opening. */
    public static String techGuidance(Job job) {
        Profile p = Profile.of(job);
        StringBuilder g = new StringBuilder();
        if (p.fresher()) {
            g.append("The candidate is a student or fresh graduate: ask fresher-level questions on fundamentals and their own "
                    + "college or personal projects, and go deeper only when they answer well.\n");
        }
        if (p.javaFullStack()) {
            g.append("This is a Java full-stack role: cover core Java (collections, OOP, exceptions"
                    + (p.fresher() ? "" : ", concurrency") + "), Spring Boot (REST, dependency injection"
                    + (p.fresher() ? "" : ", transactions, JPA") + "), SQL (joins" + (p.fresher() ? "" : ", indexes, slow queries")
                    + "), the front end (React or Angular: state, effects, rendering) and one small design problem.\n");
        }
        return g.toString();
    }

    /** The next scripted question after the answers so far (the opening is turn 1), or done when the plan is covered. */
    public static CallTurn next(Job job, List<CallExchange> history) {
        return next(job, history, false);
    }

    /** tech: the AI Tech Interview's plan instead of the Coffee Chat's. */
    public static CallTurn next(Job job, List<CallExchange> history, boolean tech) {
        List<Step> plan = tech ? techPlan(Profile.of(job)) : plan(Profile.of(job));
        int asked = Math.max(0, history.size() - 1); // without the opening
        if (asked >= plan.size()) {
            return new CallTurn("SOFT_SKILLS", CLOSING, true);
        }
        Step s = plan.get(asked);
        return new CallTurn(s.phase(), s.question(), false);
    }
}
