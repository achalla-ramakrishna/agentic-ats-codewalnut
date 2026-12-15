package com.codewalnut.ats.bank;

import com.codewalnut.ats.client.InterviewAgent.DraftQuestion;
import java.util.ArrayList;
import java.util.List;

/**
 * Hand-written AI interview sets for the "Imagineer in Tech" internship (MTech students at the IITs; six months on-site in
 * Bengaluru, then full time). Pitched at a high bar, like a top product company's loop, and built around the JD: research
 * before building, weighing alternatives on data, idea to production, quality code written with AI agents, robust
 * systems, owning the business outcome, forward-deployed work with clients, and determinism in AI's probabilistic
 * outputs. Stack: Java, React, Python, LangGraph, LangChain; domains: aviation, ocean engineering, deep tech.
 *
 * <p>Each slot has a pool of four; set n takes the n-th from each pool, so the four sets (A–D) cover the same ground with
 * different questions. Marked answers were checked by hand; spoken questions carry what a strong answer covers.
 */
public final class ImagineerSets {

    private ImagineerSets() {}

    public static List<DraftQuestion> set(int set) {
        int i = Math.max(1, Math.min(4, set)) - 1;
        List<DraftQuestion> q = new ArrayList<>();
        q.add(video("INTRO", "In about a minute: your IIT and MTech specialisation, your thesis or main research topic, and the kind "
                + "of problems you want to spend the next few years on.", 60,
                "Crisp and specific; a clear research focus; genuine pull towards building real systems, not only papers."));
        q.add(RESEARCH.get(i));
        q.add(video("PROJECTS", "Tell us about a repository you are proud of. Why is it worth looking at, which parts are yours, and "
                + "what would you improve if you had another month?", 150,
                "Names concrete design choices and why; clear ownership; honest about weaknesses (tests, structure, scale) and a "
                        + "sensible plan. A strong signal is caring about readability, tests and how others run it."));
        q.add(ALTERNATIVES.get(i));
        for (int k = 0; k < 3; k++) {
            q.add(BLANKS.get(i * 3 + k));
        }
        for (int k = 0; k < 4; k++) {
            q.add(CHOICES.get(i * 4 + k));
        }
        q.add(CODE_READING.get(i));
        q.add(CODING.get(i));
        q.add(AI_SYSTEMS.get(i));
        q.add(SYSTEM_DESIGN.get(i));
        q.add(FORWARD_DEPLOYED.get(i));
        q.add(video("SOFT_SKILLS", "How do you use AI coding agents (Claude Code, Copilot, Cursor or similar) today? Walk us through "
                + "a recent task: how you planned it, what you let the agent do, and how you checked its code before you trusted it.", 120,
                "Plans first, gives the agent context and constraints, works in small reviewed steps; reads every diff, runs tests, "
                        + "catches a concrete wrong or insecure suggestion; can explain any line they ship. Blind pasting, or "
                        + "refusing to use agents at all, are both weak for this role."));
        q.add(GROWTH.get(i));
        q.add(video("READINESS", "Why CodeWalnut and this Imagineer role, and what would make you choose it over your other options?",
                90, "Has read about the role (research, forward-deployed, enterprise AI); specific reasons; honest about other "
                        + "offers or plans (PhD, other internships)."));
        q.add(written("Which IIT and MTech programme (specialisation) are you in, and when do you graduate?"));
        q.add(written("The internship is full time and on-site in Bengaluru for six months from January 2027, then a full-time role "
                + "for interns who do well. Can you join on-site from January 2027? Mention any constraint (thesis, exams, institute "
                + "rules, notice to another company)."));
        q.add(written("Share a link to a repository you are proud of (GitHub or similar) and, in two or three lines, say why it is "
                + "worth looking at and which parts you wrote."));
        return q;
    }

    // ---- research depth (one per set) ----

    private static final List<DraftQuestion> RESEARCH = List.of(
            video("EXPERIENCE", "Explain your MTech thesis or main research project as if to a smart engineer from another field. "
                    + "What problem does it solve, what is new about your approach, and how do you know it works?", 180,
                    "Clear problem statement and why it matters; what is genuinely theirs versus prior work; how it was evaluated "
                            + "(baselines, metrics, datasets) and honest limits. Jargon without substance, or no evaluation, is weak."),
            video("EXPERIENCE", "Pick the most technically difficult thing you have built or researched. What made it hard, which "
                    + "approaches did you try that failed, and what finally worked and why?", 180,
                    "A specific hard problem; at least one failed approach and what it taught them; a reasoned final choice backed by "
                            + "evidence; clear about their own contribution."),
            video("EXPERIENCE", "Tell us about a result in your research or project that surprised you. How did you check that it was "
                    + "real, and not a bug, data leakage or a lucky split?", 180,
                    "Treats surprises with suspicion: re-runs with different seeds or splits, checks for leakage, inspects samples, "
                            + "compares with a simple baseline; changes their conclusion if needed. Scientific honesty is the signal."),
            video("EXPERIENCE", "Describe your thesis or main project, then the most important design decision in it. What were the "
                    + "alternatives, and what data or experiment made you choose?", 180,
                    "Two or three real alternatives with trade-offs; a decision based on measurements or a small experiment, not "
                            + "taste; would they decide the same today, and why."));

    // ---- research before building: alternatives on data ----

    private static final List<DraftQuestion> ALTERNATIVES = List.of(
            video("PROJECTS", "An airline wants to predict, two hours ahead, which flights will be delayed by more than 30 minutes. "
                    + "Before writing production code, how would you research it: what success means, which baselines and "
                    + "alternatives you would try, and what experiments you would run?", 180,
                    "Starts from the business decision and cost of errors (false alarms vs misses); a simple baseline (historical "
                            + "rates, rules) before ML; features and data available two hours ahead (no leakage); time-based splits; "
                            + "precision/recall at an operating point; a plan to pilot and measure the KPI."),
            video("PROJECTS", "You have two candidate approaches for matching shipping documents to cargo records: fuzzy string rules, "
                    + "and an LLM with retrieval. How would you compare them fairly and decide which to ship?", 180,
                    "A labelled evaluation set (including hard and messy cases); the same metrics for both (accuracy, precision/recall, "
                            + "cost, latency, failure modes); error analysis; considers a hybrid (rules first, LLM for the rest); "
                            + "decides on data and on what the client values."),
            video("PROJECTS", "Before a client shares real data, you want to test your solution on synthetic data. How would you "
                    + "generate it, and what are the risks of trusting results on synthetic data?", 180,
                    "Generates from domain rules, distributions or simulators, with edge cases and noise injected on purpose; "
                            + "validates realism with domain experts or small real samples; risks: optimistic results, missing real "
                            + "quirks, bias baked in; plans to re-validate on real data early."),
            video("PROJECTS", "A client says their vessel maintenance planning is slow and asks if AI can help. List two or three very "
                    + "different solutions you might imagine, and how you would find out quickly which is worth building.", 180,
                    "Genuinely different options (better scheduling/optimisation, prediction of failures, an assistant over "
                            + "manuals, or simply fixing the data/process); cheap experiments or prototypes to test each; criteria "
                            + "tied to the client's KPI; willing to recommend the non-AI option."));

    // ---- fill in the blank (three per set) ----

    private static final List<DraftQuestion> BLANKS = List.of(
            blank("In Java, the field modifier that makes a write by one thread visible to reads in other threads, without a lock, "
                    + "is ____.", "volatile"),
            blank("An operation that has the same effect whether it runs once or many times (important for safe retries) is called "
                    + "____.", "idempotent", "idempotency", "idempotence"),
            blank("In machine learning, when information from the test data accidentally influences training, it is called data "
                    + "____.", "leakage", "leak"),
            blank("In Python, a function becomes a generator when it uses the keyword ____.", "yield"),
            blank("The HTTP status code for \"Too Many Requests\" (rate limited) is ____.", "429"),
            blank("The function that turns a model's raw scores (logits) into probabilities that sum to 1 is ____.", "softmax"),
            blank("In SQL, to keep only groups that meet a condition after GROUP BY (for example airlines with more than 100 delays), "
                    + "use ____.", "HAVING"),
            blank("In Python's asyncio, inside an async function you wait for a coroutine to finish with the keyword ____.", "await"),
            blank("A dense vector that represents the meaning of a piece of text, used for semantic search, is called an ____.",
                    "embedding", "embeddings", "text embedding", "vector embedding"),
            blank("In Java, the annotation that marks an interface with exactly one abstract method, so it can be used as a lambda, "
                    + "is @____.", "FunctionalInterface", "@FunctionalInterface"),
            blank("A Python library widely used to validate data against typed models, for example to check an LLM's JSON output, is "
                    + "____.", "pydantic", "Pydantic"),
            blank("The Git command that replays your branch's commits on top of another branch, instead of making a merge commit, is "
                    + "git ____.", "rebase"));

    // ---- multiple choice (four per set) ----

    private static final List<DraftQuestion> CHOICES = List.of(
            // Set A
            choice("A model flags 20 of 1,000 flights as likely to be delayed; 8 of those are really delayed, and 10 flights are "
                    + "really delayed in total. What are its precision and recall?",
                    List.of("Precision 0.8, recall 0.4", "Precision 0.4, recall 0.8", "Precision 0.4, recall 0.4",
                            "Precision 0.8, recall 0.8"), 1),
            choiceWithCode("What does this Python code print?", """
                    def add(x, acc=[]):
                        acc.append(x)
                        return acc

                    print(add(1))
                    print(add(2))""", List.of("[1] then [2]", "[1] then [1, 2]", "[1, 2] then [1, 2]", "A TypeError"), 1),
            choice("You call an LLM with temperature 0. Which statement is true?",
                    List.of("Every call is guaranteed to return exactly the same text",
                            "Decoding is (near) greedy, but outputs can still differ across calls, model versions or providers, so "
                                    + "you still validate them",
                            "The model can no longer hallucinate",
                            "The model is forced to answer in JSON"), 1),
            choice("A request has to go through two independent services in a row, each available 99.9% of the time. About how "
                    + "available is the request path?", List.of("99.9%", "99.8%", "99.99%", "99.0%"), 1),
            // Set B
            choice("Several threads read and write a shared java.util.HashMap. What is the simplest correct fix?",
                    List.of("Mark the map field volatile", "Use a ConcurrentHashMap (and its atomic methods such as computeIfAbsent)",
                            "Give the HashMap a larger initial capacity", "Only synchronize the reads"), 1),
            choiceWithCode("What happens when this Java code runs?", """
                    List<Integer> ids = List.of(1, 2, 3);
                    ids.add(4);
                    System.out.println(ids);""", List.of("It prints [1, 2, 3, 4]", "It throws UnsupportedOperationException",
                    "It does not compile", "It prints [1, 2, 3]"), 1),
            choice("A payment API call times out and the client retries automatically. Which property of the endpoint most "
                    + "directly prevents charging the customer twice?",
                    List.of("Idempotency, for example with an idempotency key", "Response caching", "Lower latency", "Gzip compression"), 0),
            choice("An A/B test reports p = 0.03 for the new ranking. What does that mean?",
                    List.of("There is a 3% chance the new ranking is no better",
                            "If there were no real difference, a result at least this extreme would occur about 3% of the time",
                            "The new ranking is 97% better", "97% of users preferred the new ranking"), 1),
            // Set C
            choice("For which kind of graph can Dijkstra's shortest-path algorithm give wrong answers?",
                    List.of("Graphs with negative edge weights", "Graphs with cycles", "Undirected graphs", "Graphs with over a million nodes"), 0),
            choiceWithCode("What does this Python code print?", "print(0.1 + 0.2 == 0.3)",
                    List.of("True", "False", "It raises an error", "None"), 1),
            choice("Your retrieval-augmented assistant often cites passages that don't answer the question. Which measurement looks "
                    + "at the retrieval step directly?",
                    List.of("Recall@k on a labelled set of questions and their relevant passages", "Raising the temperature",
                            "Counting tokens in the prompt", "Switching to a larger model"), 0),
            choice("During a network partition, a distributed data store has to give up one of which two properties?",
                    List.of("Consistency or availability", "Latency or throughput", "Durability or indexing", "Sharding or replication"), 0),
            // Set D
            choice("What is the amortised time to append an item to a Java ArrayList or a Python list?",
                    List.of("O(1)", "O(log n)", "O(n) every time", "O(n log n)"), 0),
            choice("A frequent query is WHERE airline = 'XY' AND dep_date BETWEEN '2027-01-01' AND '2027-01-31'. Which single index "
                    + "fits it best?", List.of("(airline, dep_date)", "(dep_date, airline)", "(dep_date) only", "No index; scan the table"), 0),
            choice("In LangGraph, what is a checkpointer used for?",
                    List.of("Saving the graph's state at each step, so a run can resume, be inspected, or pause for human approval",
                            "Making token generation faster", "Choosing which model to call", "Embedding documents for retrieval"), 0),
            choice("In React, when does an effect declared with useEffect(fn, []) run?",
                    List.of("After every render", "Once after the component first mounts (twice in development under StrictMode)",
                            "Before the first render", "Only when the component unmounts"), 1));

    // ---- code reading, out loud ----

    private static final List<DraftQuestion> CODE_READING = List.of(
            videoWithCode("TECHNICAL", "This books seats for a flight. Two requests for seat 12A arrive at the same moment on "
                    + "different threads. What can go wrong? How would you fix it inside one JVM, and when the service runs on "
                    + "several instances?", """
                    private final Set<String> booked = new HashSet<>();

                    public boolean book(String seat) {
                        if (!booked.contains(seat)) {
                            booked.add(seat);
                            return true;
                        }
                        return false;
                    }""", 150,
                    "Check-then-act race: both see the seat free and both book it; HashSet is not thread-safe either. One JVM: "
                            + "ConcurrentHashMap.newKeySet().add(seat) returns false if present (atomic), or a lock. Several "
                            + "instances: in-memory state is wrong; a unique constraint in the database, optimistic locking or a "
                            + "conditional update; idempotent retries. Mentions testing it under concurrency."),
            videoWithCode("TECHNICAL", "This runs in production on thousands of airline emails a day. What will break, and how would "
                    + "you make it dependable?", """
                    def extract_delay_minutes(email: str) -> int:
                        reply = llm.invoke(
                            f"How many minutes is the flight delayed? {email}")
                        return int(reply.content)""", 150,
                    "int() fails on prose (\"about 45 minutes\"), ranges, hours, or \"not delayed\"; no handling of missing values; "
                            + "prompt injection from email text. Fixes: structured output with a schema (e.g. Pydantic), "
                            + "validation and bounded retries, an explicit 'unknown' value, deterministic pre-parsing with regex where "
                            + "possible, timeouts, logging, and an evaluation set to measure accuracy before and after changes."),
            videoWithCode("TECHNICAL", "This fetches a fare from a pricing service. What goes wrong when the pricing service is slow or "
                    + "down, and how would you rewrite it?", """
                    public Price fetchPrice(Flight flight) {
                        while (true) {
                            try {
                                return pricingClient.get(flight);
                            } catch (IOException e) {
                                // try again
                            }
                        }
                    }""", 150,
                    "Unbounded retries with no backoff hammer a struggling service (retry storm) and hang the caller's threads; no "
                            + "timeout; the error is swallowed silently. Rewrite: timeouts, a few retries with exponential backoff and "
                            + "jitter, a circuit breaker, a fallback (cached fare or a clear error), logging and metrics; retry only "
                            + "safe or idempotent calls."),
            videoWithCode("TECHNICAL", "This caches route searches. Review it as if it were going to production: what problems do you "
                    + "see, and what would you change?", """
                    cache = {}

                    def route(origin, dest):
                        key = origin + dest
                        if key not in cache:
                            cache[key] = expensive_search(origin, dest)
                        return cache[key]""", 150,
                    "Unbounded growth (memory leak); no expiry, so stale routes when schedules change; key built by concatenation "
                            + "can collide (\"AB\"+\"C\" vs \"A\"+\"BC\"), use a tuple; not shared across processes or instances; "
                            + "concurrent misses all call expensive_search (stampede). Fixes: functools.lru_cache or a TTL cache, "
                            + "a tuple key, Redis for shared caching, single-flight on misses, metrics on hit rate."));

    // ---- coding, typed ----

    private static final List<DraftQuestion> CODING = List.of(
            writtenCode("In Python or Java: you are given a passenger's flight legs as (from, to) airport pairs in random order, "
                    + "forming one trip with no repeated airports, e.g. [(\"DEL\",\"BLR\"), (\"BOM\",\"DEL\"), (\"BLR\",\"SIN\")]. "
                    + "Return the airports in travel order (BOM, DEL, BLR, SIN). State the time complexity and the inputs you "
                    + "would reject.",
                    "Builds a map from→to and the set of destinations; the start is the origin that is never a destination; walks "
                            + "the map. O(n) time and space. Rejects or reports: no unique start, a cycle, a broken chain, duplicate "
                            + "origins. Clean names and a small test are a plus."),
            writtenCode("In Python or Java: write a class RateLimiter with allow(userId, timestampSeconds) that returns true if the "
                    + "user has made fewer than N allowed requests in the last 60 seconds (a sliding window), otherwise false. State "
                    + "the time and memory per call, and what changes if it must work across several servers.",
                    "A per-user deque/queue of timestamps: drop those older than t-60, allow if size < N then append. O(1) amortised, "
                            + "memory O(N) per user (or a token bucket for O(1) memory). Across servers: Redis (sorted set or "
                            + "INCR with expiry, ideally an atomic Lua script), clock skew. Handles first call and N = 0."),
            writtenCode("In Python or Java: given maintenance windows as (start, end) minutes, possibly overlapping and unsorted, "
                    + "return the merged windows and the total minutes an aircraft is unavailable. Example: (60,120), (100,180), "
                    + "(300,330) → (60,180), (300,330), 150 minutes. State the time complexity.",
                    "Sort by start, merge when the next start ≤ current end (decide whether touching windows merge), sum lengths. "
                            + "O(n log n) time for the sort. Handles empty input and invalid windows (end < start). A test or two."),
            writtenCode("In Python or Java: a stream of log lines arrives, each containing an error code like E1234. Return the k most "
                    + "frequent codes seen so far, where k is small and the number of distinct codes can be large. Explain the data "
                    + "structures, the cost per line and per query, and what you would do if memory were tight.",
                    "A hash map of counts plus a size-k min-heap at query time (O(m log k)), or keep counts and sort only when asked; "
                            + "parsing with a regex; per line O(1). Memory tight: Count-Min Sketch or Space-Saving / Misra-Gries "
                            + "for approximate heavy hitters, and says what accuracy is lost."));

    // ---- AI-native engineering: determinism in probabilistic systems ----

    private static final List<DraftQuestion> AI_SYSTEMS = List.of(
            video("ARCHITECTURE", "Clients value CodeWalnut for building determinism into AI's probabilistic outputs. An LLM reads "
                    + "free-text aircraft maintenance reports and must fill a fixed form that engineers rely on. How would you make "
                    + "it dependable enough for an airline?", 180,
                    "Schema-constrained output (JSON schema / tool calling), validation with clear rules and bounded retries; "
                            + "deterministic code wherever possible (regex for part numbers, lookups against a parts catalogue); "
                            + "confidence and 'unknown' instead of guessing; human review for low-confidence or safety-critical "
                            + "fields; a labelled evaluation set and regression tests on every prompt or model change; audit logs, "
                            + "versioned prompts, monitoring in production."),
            video("ARCHITECTURE", "Design an agent, with LangGraph or similar, that answers ship operators' questions using equipment "
                    + "manuals and live sensor data. Which nodes and tools would it have, where would you put guardrails and human "
                    + "approval, and how would you test it?", 180,
                    "A graph with explicit steps (classify question → retrieve manuals → query sensor API → answer with citations), "
                            + "typed state, tools with strict inputs, limits on steps and cost; refuses or escalates when unsure; "
                            + "human approval before any action that changes equipment; checkpointing; tests with recorded tool "
                            + "responses and an evaluation set of real questions; tracing to debug runs."),
            video("ARCHITECTURE", "Your retrieval-augmented assistant gives confident wrong answers about 8% of the time. How would you "
                    + "measure that properly, find where it goes wrong, and bring it down?", 180,
                    "Builds a labelled evaluation set; separates retrieval errors (recall@k, chunking, embeddings, filters) from "
                            + "generation errors (faithfulness to the passages); fixes each: hybrid search, re-ranking, better "
                            + "chunks and metadata, prompts that force citations and allow 'I don't know'; tracks the metric per "
                            + "change; adds production feedback and monitoring."),
            video("ARCHITECTURE", "When would you NOT use an LLM? Give a real example where rules, classical ML, optimisation or plain "
                    + "SQL is the better answer, and explain how you would decide for a new client problem.", 180,
                    "Examples: exact calculations, scheduling/routing (optimisation), structured lookups (SQL), high-volume "
                            + "classification with good labels (classical ML), anything needing guaranteed correctness or tight "
                            + "latency/cost. Decides on accuracy needed, cost, latency, explainability, data available; tries the "
                            + "simplest baseline first; uses an LLM where language understanding adds real value."));

    // ---- robust, expandable systems ----

    private static final List<DraftQuestion> SYSTEM_DESIGN = List.of(
            video("ARCHITECTURE", "Design a system that takes position updates from 5,000 ships every 10 seconds, alerts operators "
                    + "within a minute when a ship leaves its planned route, and keeps working when parts of it fail.", 180,
                    "Back-of-envelope load (~500 messages/s); ingestion through a queue or log (Kafka or similar) for buffering and "
                            + "replay; stateless processors partitioned by ship; route-deviation check with tolerance and "
                            + "debouncing to avoid false alarms; time-series storage; alert delivery with retries and dedupe; "
                            + "behaviour on gaps or late data; monitoring and back-pressure."),
            video("ARCHITECTURE", "A flight is cancelled and 300 passengers must be rebooked automatically onto limited seats on other "
                    + "flights. Design the backend so it is fair, never double-books a seat, and copes with partial failures.", 180,
                    "Prioritisation rules (status, connections) made explicit; seat inventory with atomic reservation (DB "
                            + "constraints, optimistic locking); a job per passenger through a queue, idempotent and retryable; "
                            + "a saga or compensation when ticketing fails after reserving; notifications; an audit trail; a "
                            + "manual override for agents; load testing."),
            video("ARCHITECTURE", "An airline's operations dashboard (React front end, Java back end) must show live gate and delay "
                    + "changes to 2,000 staff. How would you design the updates, scale it, and handle failures?", 180,
                    "Server push (WebSockets or server-sent events) fed by an event stream; a stateless fan-out tier behind a load "
                            + "balancer with sticky or pub/sub (Redis) distribution; reconnect with resume from the last event id "
                            + "and a full refresh as fallback; ordering and dedupe; efficient React rendering of frequent updates; "
                            + "auth; monitoring connection counts and lag."),
            video("ARCHITECTURE", "Design a pipeline that extracts fields from 100,000 shipping PDFs a day using an LLM, with a cost "
                    + "budget, retries, and an audit trail a regulator could inspect.", 180,
                    "Queue-based workers with concurrency limits and rate limiting; OCR/text extraction first, cheap deterministic "
                            + "parsing before the LLM, a smaller model by default and escalation for hard cases; caching by document "
                            + "hash; schema validation and a dead-letter queue; cost tracking per document; storing inputs, prompt "
                            + "and model versions and outputs for audit; sampling for human QA."));

    // ---- forward deployed: business problem to scope, trade-offs to non-technical people ----

    private static final List<DraftQuestion> FORWARD_DEPLOYED = List.of(
            video("SOFT_SKILLS", "A client's head of operations says: \"Our planners waste hours every day. Use AI to fix it.\" What "
                    + "do you do in your first two weeks, and what do you deliver at the end of them?", 150,
                    "Shadows the planners, maps the workflow and where time goes, quantifies it; agrees a measurable KPI; finds the "
                            + "smallest high-value slice; delivers a working prototype or a clear scoped proposal with options and "
                            + "trade-offs; avoids promising AI before understanding the problem."),
            video("SOFT_SKILLS", "Explain to a non-technical airline manager, without jargon, why your system needs two more weeks of "
                    + "testing before it goes live, even though the demo worked.", 150,
                    "Plain language and an analogy; ties to their risk (wrong data reaching crews, downtime, trust); says what "
                            + "exactly is being tested and what 'done' looks like; offers options (limited pilot, phased rollout); "
                            + "calm and confident, not defensive."),
            video("SOFT_SKILLS", "A client insists on a feature you believe won't move the KPI you agreed with them. How do you handle "
                    + "it?", 150,
                    "Seeks to understand the real need behind the request; brings data or a quick experiment; proposes an "
                            + "alternative or a cheap test; respects that the client decides, documents the trade-off; keeps the "
                            + "relationship strong."),
            video("SOFT_SKILLS", "How would you define and measure success for an AI tool that drafts replies to airline customer "
                    + "complaints, and how would you know when to stop iterating?", 150,
                    "Business KPIs (handling time, resolution rate, customer satisfaction, escalations) plus quality metrics "
                            + "(agent edit rate, factual errors, tone); a baseline before launch; A/B or phased rollout; guardrails "
                            + "for refunds and legal promises; stops when the target is met or the marginal gain is not worth the cost."));

    // ---- growth with an architect ----

    private static final List<DraftQuestion> GROWTH = List.of(
            video("SOFT_SKILLS", "Tell us about a review from a professor, mentor or senior engineer that changed how you work. What "
                    + "did they say, and what do you do differently now?", 120,
                    "Specific feedback; no defensiveness; a lasting change in habits (testing, design docs, writing); shows they "
                            + "will grow quickly with an architect reviewing them weekly."),
            video("SOFT_SKILLS", "Tell us about something you built that broke or failed. What was the cause, and what did you change "
                    + "so it would not happen again?", 120,
                    "Owns the failure; a real root cause, not blame; a systemic fix (tests, monitoring, process), not just a patch."),
            video("SOFT_SKILLS", "What is something hard you taught yourself recently, outside coursework? How did you learn it, and "
                    + "how did you know you really understood it?", 120,
                    "Self-driven learning; a concrete method (building something, reading source, papers); checks understanding by "
                            + "applying or teaching it."),
            video("SOFT_SKILLS", "Tell us about a disagreement on a technical approach with a teammate or advisor. How was it "
                    + "resolved, and what did you learn?", 120,
                    "Argues with evidence, listens, proposes an experiment to settle it; respects the outcome; humility with "
                            + "conviction."));

    // ---- helpers ----

    private static DraftQuestion video(String phase, String prompt, int seconds, String good) {
        return new DraftQuestion(phase, "VIDEO", prompt, "", List.of(), -1, List.of(), seconds, good);
    }

    private static DraftQuestion videoWithCode(String phase, String prompt, String code, int seconds, String good) {
        return new DraftQuestion(phase, "VIDEO", prompt, code, List.of(), -1, List.of(), seconds, good);
    }

    /** A typed code answer in the technical round; reviewed by the AI and people, not run. */
    private static DraftQuestion writtenCode(String prompt, String good) {
        return new DraftQuestion("TECHNICAL", "WRITTEN", prompt, "", List.of(), -1, List.of(), 0, good);
    }

    private static DraftQuestion written(String prompt) {
        return new DraftQuestion("READINESS", "WRITTEN", prompt, "", List.of(), -1, List.of(), 0, "");
    }

    private static DraftQuestion blank(String prompt, String... accepted) {
        return new DraftQuestion("SKILLS", "FILL_BLANK", prompt, "", List.of(), -1, List.of(accepted), 0, "");
    }

    private static DraftQuestion choice(String prompt, List<String> options, int correct) {
        return new DraftQuestion("SKILLS", "MULTIPLE_CHOICE", prompt, "", options, correct, List.of(), 0, "");
    }

    private static DraftQuestion choiceWithCode(String prompt, String code, List<String> options, int correct) {
        return new DraftQuestion("SKILLS", "MULTIPLE_CHOICE", prompt, code, options, correct, List.of(), 0, "");
    }
}
