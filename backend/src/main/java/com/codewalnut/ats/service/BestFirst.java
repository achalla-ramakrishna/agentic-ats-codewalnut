package com.codewalnut.ats.service;

import com.codewalnut.ats.client.ResumeInsight;
import com.codewalnut.ats.domain.JobOpening;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.util.StringUtils;

/**
 * PIPE-75: who comes first of all candidates: how well the résumé fits the opening counts most, then good projects, then how soon they
 * can join. What isn't known counts nothing, so a résumé and an answer about joining move somebody up. It orders people, it decides nothing.
 */
final class BestFirst {

    private static final int MATCH = 60;
    private static final int PROJECTS = 25;
    private static final int JOINS = 15;
    /** Projects that show this many of the opening's technologies count fully. */
    private static final int ENOUGH = 6;
    private static final int GOOD = 50;
    private static final int NAMED = 2;
    private static final int NAME = 60;

    /** What an opening and a project can have in common, with the ways people write it. */
    private static final Map<String, Pattern> TECHNOLOGIES = new LinkedHashMap<>();

    static {
        String[][] all = {{"Spring Boot", "spring\\s?boot"}, {"React", "react(?:\\.?js)?"}, {"Kafka", "kafka"}, {"MongoDB", "mongo(?:\\s?db)?"},
                {"Microservices", "micro[\\s-]?services?"}, {"AWS", "aws|amazon web services"}, {"Java", "java"}, {"TypeScript", "typescript"},
                {"Angular", "angular(?:\\.?js)?"}, {"Node.js", "node(?:\\.?js)"}, {"Python", "python"}, {"Go", "golang"}, {"C#", "c#|\\.net"},
                {"AI", "ai|llms?|gen\\s?ai|openai|langchain|rag"}, {"Kubernetes", "kubernetes|k8s|eks|aks|gke"}, {"Docker", "docker"},
                {"Azure", "azure"}, {"Google Cloud", "gcp|google cloud"}, {"RabbitMQ", "rabbit\\s?mq"}, {"PostgreSQL", "postgres(?:ql)?"},
                {"MySQL", "mysql"}, {"Oracle", "oracle"}, {"Redis", "redis"}, {"GraphQL", "graphql"}, {"REST APIs", "rest(?:ful)?(?:\\s?apis?)?"},
                {"Hibernate", "hibernate|jpa"}, {"JUnit", "junit|mockito"}, {"CI/CD", "ci\\s?/\\s?cd|jenkins|github actions"}, {"Android", "android"},
                {"iOS", "ios|swift"}, {"Flutter", "flutter"}};
        for (String[] t : all) {
            TECHNOLOGIES.put(t[0], Pattern.compile("(?i)(?<![\\w.])(?:" + t[1] + ")(?![\\w#+])"));
        }
    }

    private BestFirst() {}

    /** Of 100. match and projects: percent; days: until they can join; null: not known. */
    static int points(Integer match, Integer projects, Integer days) {
        int joins = days == null || days > 60 ? 0 : days <= 15 ? 100 : days <= 30 ? 70 : 35;
        return Math.round(((match == null ? 0 : match) * MATCH + (projects == null ? 0 : projects) * PROJECTS + joins * JOINS) / 100f);
    }

    /** percent: how much of what the opening works with their projects show, null: the opening names nothing to compare; text: for the list. */
    record Projects(Integer percent, String text) {}

    private record Work(String name, Set<String> shows) {}

    /** Null without a résumé. A résumé that lists no projects shows them in the jobs it describes. */
    static Projects projects(JobOpening job, ResumeInsight resume) {
        if (resume == null) {
            return null;
        }
        Set<String> asked = in(Stream.of(job.getTitle(), job.getMustHaves(), job.getNiceToHaves(), job.getDescription()));
        List<Work> work = new ArrayList<>();
        if (resume.projects() != null) {
            resume.projects().stream().filter(p -> StringUtils.hasText(p.name())).forEach(p -> work.add(new Work(p.name(), in(Stream.of(p.name(), p.summary())))));
        }
        if (work.isEmpty() && resume.experience() != null) {
            resume.experience().stream().filter(e -> StringUtils.hasText(e.organisation()))
                    .forEach(e -> work.add(new Work("work at " + e.organisation().strip(), in(Stream.of(e.role(), e.summary())))));
        }
        work.forEach(w -> w.shows().retainAll(asked));
        if (asked.isEmpty()) {
            return new Projects(null, work.isEmpty() ? "No projects on the résumé" : "Projects: " + names(work));
        }
        List<Work> best = work.stream().filter(w -> !w.shows().isEmpty()).sorted(Comparator.comparingInt((Work w) -> w.shows().size()).reversed()).toList();
        if (best.isEmpty()) {
            return new Projects(0, "No project on the résumé uses what this opening works with");
        }
        Set<String> shown = best.stream().flatMap(w -> w.shows().stream()).collect(Collectors.toCollection(LinkedHashSet::new));
        int percent = Math.min(100, Math.round(100f * shown.size() / Math.min(ENOUGH, asked.size())));
        Set<String> named = best.stream().limit(NAMED).flatMap(w -> w.shows().stream()).collect(Collectors.toSet());
        return new Projects(percent, (percent >= GOOD ? "Good projects: " : "Projects: ") + names(best) + " ("
                + TECHNOLOGIES.keySet().stream().filter(named::contains).limit(5).collect(Collectors.joining(", ")) + ")");
    }

    /** INT-61: how many of the technologies the opening works with the job portal's profile names. */
    static int names(JobOpening job, com.codewalnut.ats.dto.TrackerDtos.PortalProfile portal) {
        if (portal == null) {
            return 0;
        }
        Set<String> asked = in(Stream.of(job.getTitle(), job.getMustHaves(), job.getNiceToHaves(), job.getDescription()));
        asked.retainAll(in(Stream.concat(Stream.of(portal.currentRole(), portal.headline()), portal.skills() == null ? Stream.empty() : portal.skills().stream())));
        return asked.size();
    }

    private static String names(List<Work> work) {
        return work.stream().map(w -> w.name().strip()).distinct().limit(NAMED).map(n -> n.length() > NAME ? n.substring(0, NAME).strip() + "…" : n).collect(Collectors.joining(", "));
    }

    private static Set<String> in(Stream<String> texts) {
        String text = texts.filter(StringUtils::hasText).collect(Collectors.joining("\n"));
        return TECHNOLOGIES.entrySet().stream().filter(t -> t.getValue().matcher(text).find()).map(Map.Entry::getKey).collect(Collectors.toCollection(LinkedHashSet::new));
    }
}
