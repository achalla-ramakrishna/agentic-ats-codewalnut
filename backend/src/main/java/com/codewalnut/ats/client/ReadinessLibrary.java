package com.codewalnut.ats.client;

import com.codewalnut.ats.client.OnboardingWorkAssistant.PlanBrief;
import com.codewalnut.ats.client.OnboardingWorkAssistant.PlannedTask;
import com.codewalnut.ats.client.OnboardingWorkAssistant.TypeOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * A readiness plan without AI (ONB-28): CodeWalnut's standard steps, a ramp-up task for each part of the tech stack
 * (front end, back end, database, ...), and the client's culture, people, domain, architecture and site. The AI
 * does the same with knowledge of the client's business; this keeps a useful plan when there is no AI.
 */
public final class ReadinessLibrary {

    public static final List<String> AREAS = List.of("MENTOR", "AGENTIC", "PR", "STACK", "CULTURE", "STAKEHOLDERS",
            "DOMAIN", "ARCHITECTURE", "CLIENT_SITE");

    private record Tech(String area, String name, Pattern pattern, List<String> learn) {}

    private static Tech tech(String area, String name, String regex, String... learn) {
        return new Tech(area, name, Pattern.compile(regex, Pattern.CASE_INSENSITIVE), List.of(learn));
    }

    /** What to learn per technology, grouped by what it does in the system. */
    private static final List<Tech> TECHS = List.of(
            tech("Front end", "React", "\\breact(\\.?js)?\\b",
                    "React components, props and hooks", "How the project manages state",
                    "Routing and calling the APIs", "Testing screens with React Testing Library"),
            tech("Front end", "Angular", "\\bangular\\b",
                    "Angular components, modules and services", "RxJS and how the project handles state",
                    "Testing components"),
            tech("Front end", "Vue", "\\bvue(\\.?js)?\\b",
                    "Vue components and the composition API", "State with Pinia or Vuex", "Testing components"),
            tech("Front end", "Next.js", "\\bnext\\.?js\\b",
                    "Pages, layouts and server components", "Data fetching and caching"),
            tech("Front end", "TypeScript", "\\btypescript\\b|\\bts\\b", "TypeScript types the project relies on"),
            tech("Back end", "Spring Boot", "\\bspring ?boot\\b|\\bspring\\b",
                    "Spring Boot controllers, services and repositories", "Dependency injection and configuration",
                    "Security and validation", "Testing with JUnit and MockMvc"),
            tech("Back end", "Java", "\\bjava\\b(?!\\s*script)", "Modern Java: records, streams and the project's style"),
            tech("Back end", "Kotlin", "\\bkotlin\\b", "Kotlin idioms used in the project"),
            tech("Back end", "Node.js", "\\bnode(\\.?js)?\\b|\\bexpress\\b|\\bnest\\.?js\\b",
                    "The Node.js service layout and middleware", "Async code and error handling",
                    "Testing services"),
            tech("Back end", "Python", "\\bpython\\b|\\bdjango\\b|\\bfastapi\\b|\\bflask\\b",
                    "The Python service layout and framework", "Testing with pytest"),
            tech("Back end", ".NET", "\\.net\\b|\\bc#|\\bdotnet\\b", "The .NET solution layout", "Testing with xUnit"),
            tech("Back end", "Go", "\\bgolang\\b|\\bgo\\b(?= |,|$)", "Go packages, errors and concurrency"),
            tech("Back end", "GraphQL", "\\bgraphql\\b", "The GraphQL schema and resolvers"),
            tech("Database", "MongoDB", "\\bmongo ?(db)?\\b",
                    "MongoDB documents and collections in the project", "Queries, indexes and aggregation",
                    "How the data model maps to the code"),
            tech("Database", "MySQL", "\\bmysql\\b", "The MySQL schema and migrations", "Writing efficient queries"),
            tech("Database", "PostgreSQL", "\\bpostgres(ql)?\\b", "The PostgreSQL schema and migrations",
                    "Writing efficient queries"),
            tech("Database", "Oracle", "\\boracle\\b", "The Oracle schema and stored procedures"),
            tech("Database", "Redis", "\\bredis\\b", "What is cached in Redis and why"),
            tech("Database", "Elasticsearch", "\\belastic ?search\\b", "How search indexes are built and queried"),
            tech("Messaging", "Kafka", "\\bkafka\\b", "Kafka topics, producers and consumers in the project",
                    "How events flow between services"),
            tech("Messaging", "RabbitMQ", "\\brabbit ?mq\\b", "The queues and who reads them"),
            tech("Cloud and DevOps", "AWS", "\\baws\\b|\\bamazon web services\\b",
                    "The AWS services the project uses", "Environments and how to get access"),
            tech("Cloud and DevOps", "Azure", "\\bazure\\b", "The Azure services the project uses"),
            tech("Cloud and DevOps", "Google Cloud", "\\bgcp\\b|\\bgoogle cloud\\b",
                    "The Google Cloud services the project uses"),
            tech("Cloud and DevOps", "Docker", "\\bdocker\\b", "Running the services with Docker"),
            tech("Cloud and DevOps", "Kubernetes", "\\bkubernetes\\b|\\bk8s\\b",
                    "How the services are deployed on Kubernetes", "Reading logs and pod status"),
            tech("Cloud and DevOps", "Terraform", "\\bterraform\\b", "How infrastructure is defined in Terraform"));

    private static final List<String> AREA_ORDER = List.of("Front end", "Back end", "Database", "Messaging",
            "Cloud and DevOps");

    /** ONB-36: learning is planned as sessions of the Induction program task, not as separate steps. */
    public static final String INDUCTION = "Induction program";

    /** The standard session a planned one stands in for: "Front end: React" replaces "Tech stack training". */
    public static String replaces(String title) {
        return title != null && title.matches("^(Front end|Back end|Database|Messaging|Cloud and DevOps): .+")
                ? "Tech stack training" : null;
    }

    private ReadinessLibrary() {}

    public static List<PlannedTask> plan(PlanBrief brief, List<TypeOption> types, List<String> knowledge) {
        Set<String> focus = brief.focus() == null || brief.focus().isEmpty() ? Set.copyOf(AREAS)
                : Set.copyOf(brief.focus().stream().map(f -> f.toUpperCase(Locale.ROOT)).toList());
        String training = typeId(types, "TRAINING");
        String team = typeId(types, "TEAM");
        String client = blank(brief.client()) ? "the client" : brief.client().strip();
        String project = blank(brief.project()) ? "the project" : brief.project().strip();
        List<PlannedTask> plan = new ArrayList<>();

        if (focus.contains("MENTOR")) {
            plan.add(new PlannedTask("Your mentor", "Assign a CodeWalnut mentor",
                    "A senior engineer who knows " + client + " guides the new hire before and after Day 1.",
                    team, false, -10, "A mentor is named and the introduction call is booked",
                    List.of("Choose a mentor who has worked with " + client, "Share the new hire's profile",
                            "Book an introduction call before Day 1")));
            plan.add(new PlannedTask("Your mentor", "Meet your mentor",
                    "Your mentor has been where you are going. Ask them anything.", team, true, -7, null,
                    List.of("Have the introduction call", "Agree how and when you will check in",
                            "Ask what surprised them most at " + client)));
        }
        if (focus.contains("AGENTIC")) {
            plan.add(new PlannedTask(INDUCTION, "Agentic engineering",
                    "How CodeWalnut builds software with coding agents.", training, true, -5, null,
                    List.of("Install Claude Code and sign in with your CodeWalnut seat",
                            "Read how CLAUDE.md and AGENTS.md guide an agent in a repo",
                            "Use plan mode to plan a small change before writing code",
                            "Review agent output: run the tests, read every line, own the result",
                            "Finish the practice exercise and show it to your mentor")));
        }
        if (focus.contains("PR")) {
            plan.add(new PlannedTask(INDUCTION, "Great pull requests",
                    "Pull requests reviewers at " + client + " can merge quickly.", training, true, -4, null,
                    List.of("Read the PR standards: small, one purpose, tests included",
                            "Write commits as Conventional Commits",
                            "Write a description: why, what changed, how it was tested",
                            "Learn " + client + "'s review and branching rules",
                            "Raise a practice PR and respond to review")));
        }
        if (focus.contains("STACK")) {
            plan.addAll(stack(brief.techStack(), project, training));
        }
        if (focus.contains("CULTURE") || focus.contains("STAKEHOLDERS")) {
            List<String> items = new ArrayList<>();
            if (focus.contains("CULTURE")) {
                items.addAll(List.of("Working hours, time zones and meeting etiquette",
                        "Delivery process: sprints, ceremonies, the ticket workflow and definition of done",
                        "Code review, branching and release rules", "Security and compliance rules to follow"));
            }
            if (focus.contains("STAKEHOLDERS")) {
                items.addAll(List.of("Stakeholder map: sponsor, product owner, tech lead, QA and DevOps",
                        "Who to go to for what"));
            }
            plan.add(new PlannedTask(INDUCTION, "Client induction",
                    "How " + client + " works and who is who on " + project + ", so you fit in from Day 1.", training,
                    true, -3, null, items));
        }
        if (focus.contains("DOMAIN")) {
            List<String> items = new ArrayList<>(List.of("Learn the glossary of " + client + "'s domain terms",
                    "Walk through the main business journeys of " + project,
                    "Explain the domain back to your mentor in 10 minutes"));
            for (String k : knowledge) {
                if (items.size() < 7) {
                    items.add(items.size() - 1, "Read: " + k);
                }
            }
            plan.add(new PlannedTask(INDUCTION, "Domain training",
                    "The business behind " + project + ": the words used, the main journeys and why it matters.",
                    training, true, -2, null, items));
        }
        if (focus.contains("ARCHITECTURE")) {
            plan.add(new PlannedTask(INDUCTION, "Project architecture",
                    "How " + project + " is built: services, data and integrations.", training, true, -1, null,
                    List.of("Read the system context and container diagrams",
                            "Trace one request end to end through the services",
                            "Know where the data lives and who owns it", "List the integrations and environments")));
            plan.add(new PlannedTask("Day 1", "Set up and run " + project,
                    "Get the code running and pick up your first ticket.", training, true, 2, null,
                    List.of("Clone the repositories and run the project locally", "Run the tests",
                            "Read the open tickets with your mentor", "Pick a first small ticket")));
        }
        if (focus.contains("CLIENT_SITE")) {
            String where = blank(brief.clientSite()) ? "" : " " + brief.clientSite().strip();
            plan.add(new PlannedTask("Day 1", "Day 1 at " + client + ": where to go",
                    ("Where to report on Day 1, who meets you, and how you get the " + client
                            + " laptop and ID card." + where).strip(), team, true, 0, null,
                    List.of("Note the office address and reporting time", "Know who meets you at reception",
                            "Collect the " + client + " laptop", "Collect your " + client + " ID card",
                            "Sign in to the " + client + " accounts")));
        }
        return plan;
    }

    /** One ramp-up task per part of the stack the brief names, e.g. "Front end: React". */
    static List<PlannedTask> stack(String techStack, String project, String training) {
        String text = techStack == null ? "" : techStack.replace('\n', ' ');
        Map<String, List<Tech>> byArea = new LinkedHashMap<>();
        for (Tech t : TECHS) {
            if (t.pattern().matcher(text).find()) {
                byArea.computeIfAbsent(t.area(), a -> new ArrayList<>()).add(t);
            }
        }
        // "Java" is covered by Spring Boot, TypeScript by the front-end framework.
        byArea.computeIfPresent("Back end", (a, list) -> list.size() > 1
                ? new ArrayList<>(list.stream().filter(t -> !t.name().equals("Java")).toList()) : list);
        List<PlannedTask> tasks = new ArrayList<>();
        int offset = -4;
        for (String area : AREA_ORDER) {
            List<Tech> list = byArea.get(area);
            if (list == null || list.isEmpty()) {
                continue;
            }
            List<String> items = new ArrayList<>();
            list.forEach(t -> items.addAll(t.learn()));
            items.add("Read the " + area.toLowerCase(Locale.ROOT) + " code of " + project + " with your mentor");
            String names = String.join(", ", list.stream().map(Tech::name).toList());
            tasks.add(new PlannedTask(INDUCTION, area + ": " + names,
                    "Ramp up on " + names + " at the depth you need for your first tickets.", training, true,
                    Math.min(-1, offset++), null, items.size() > 8 ? items.subList(0, 8) : items));
        }
        if (tasks.isEmpty()) {
            tasks.add(new PlannedTask(INDUCTION, "Tech stack training",
                    "The technologies " + project + " uses, at the depth you need for your first tickets.", training,
                    true, -3, null,
                    List.of("Front end: the framework, state and how the UI is tested",
                            "Back end: the framework, the API style and how services are tested",
                            "Database: the data model and how data is read and written",
                            "Build, CI and deployment: how code reaches production")));
        }
        return tasks;
    }

    private static String typeId(List<TypeOption> types, String kind) {
        return types.stream().filter(t -> kind.equals(t.kind())).map(TypeOption::id).findFirst().orElse(null);
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }
}
