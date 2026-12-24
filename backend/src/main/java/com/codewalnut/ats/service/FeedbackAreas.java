package com.codewalnut.ats.service;

import com.codewalnut.ats.domain.InterviewRound;
import com.codewalnut.ats.domain.JobOpening;
import com.codewalnut.ats.dto.FeedbackDtos.Competency;
import com.codewalnut.ats.dto.FeedbackDtos.Need;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.util.StringUtils;

/**
 * INT-44: what the feedback form asks an interviewer to rate, taken from the opening rather than a generic list: the
 * must-haves the team typed on the opening, else the skills its job description names (each with the line that asks for
 * it), plus the experience it asks for. Rule-based, no AI. The general areas are only used when the opening says
 * nothing about skills, and the form then says so.
 */
final class FeedbackAreas {

    private static final int MAX_SKILLS = 8;
    private static final int MAX_NICE = 4;
    private static final Pattern YEARS = Pattern.compile("\\d{1,2}\\s*\\+?\\s*((-|–|to)\\s*\\d{1,2}\\s*\\+?\\s*)?(years?|yrs?)\\b", Pattern.CASE_INSENSITIVE);

    private static final Competency PROBLEM_SOLVING =
            new Competency("Problem solving", "Breaks the problem down, asks good questions, weighs options and edge cases.");
    private static final Competency COMMUNICATION = new Competency("Communication", "Explains clearly, listens, adjusts to questions.");
    private static final Competency OWNERSHIP =
            new Competency("Ownership and attitude", "Takes responsibility, learns from mistakes, works well with others.");

    /** Used only when the opening names no skills. */
    static final List<Competency> GENERAL = List.of(PROBLEM_SOLVING,
            new Competency("Technical depth", "Knows the role's core tools well: explains how and why, not just what."),
            new Competency("Coding / hands-on", "Writes correct, readable code and tests it without prompting."),
            COMMUNICATION, OWNERSHIP,
            new Competency("Role fit", "Experience and level match what the role needs."));

    /** INT-50: what the detailed form asks about the coding assignment, when there was one. */
    static final List<Competency> CODING = List.of(
            new Competency("Explains their own code", "Can walk through any part of it and say why it is that way."),
            new Competency("Code quality and design", "Readable, sensibly structured, no more than the task needed."),
            new Competency("Tests and edge cases", "Knows what is tested, what isn't, and what could break."));

    /** from: where the areas came from, in words for the form. */
    record Areas(List<Competency> areas, String from) {}

    private FeedbackAreas() {}

    static Areas of(JobOpening job, InterviewRound round) {
        if (round == InterviewRound.HR) {
            return new Areas(hr(job), "The HR round looks at the person, against what this opening asks for.");
        }
        JobRequirements.Split typed = JobRequirements.of(job);
        if (!typed.fromDescription() && !typed.mustHaves().isEmpty()) {
            List<Competency> areas = new ArrayList<>();
            for (String line : typed.mustHaves().stream().distinct().limit(MAX_SKILLS).toList()) {
                String name = shorten(line, 90);
                if (areas.stream().noneMatch(a -> a.name().equalsIgnoreCase(name))) {
                    areas.add(new Competency(name, name.equals(line) ? "A must-have for this opening." : line, Need.MUST));
                }
            }
            for (String line : typed.niceToHaves().stream().distinct().limit(MAX_NICE).toList()) {
                String name = shorten(line, 90);
                if (areas.stream().noneMatch(a -> a.name().equalsIgnoreCase(name))) {
                    areas.add(new Competency(name, name.equals(line) ? "Nice to have for this opening." : line, Need.NICE));
                }
            }
            return new Areas(withCommon(areas, job.getDescription()), "From this opening's must-haves.");
        }
        return technical(job.getTitle(), job.getDescription());
    }

    /** The skills the job description names, must-haves first. */
    static Areas technical(String title, String description) {
        List<Competency> skills = InterviewKitService.skills(title, description).stream().limit(MAX_SKILLS).map(s -> {
            String line = InterviewKitService.lineAbout(s.name(), description);
            return new Competency(s.name(), line == null ? "Hands-on depth in " + s.name() + ", as this opening needs."
                    : "The JD asks for: " + shorten(line, 200), s.mustHave() ? Need.MUST : Need.NICE);
        }).toList();
        boolean described = StringUtils.hasText(description);
        if (skills.isEmpty()) {
            return new Areas(GENERAL, described
                    ? "No skills could be read from this opening's job description, so these are general areas. Add its must-haves under "
                            + "the opening's Settings and this form will follow them."
                    : "This opening has no job description, so these are general areas. Add one and this form will follow it.");
        }
        return new Areas(withCommon(skills, description), described ? "From this opening's job description."
                : "This opening has no job description, so these come from its title.");
    }

    private static List<Competency> withCommon(List<Competency> specific, String description) {
        List<Competency> all = new ArrayList<>(specific);
        String years = yearsLine(description);
        for (Competency c : years == null ? List.of(PROBLEM_SOLVING, COMMUNICATION)
                : List.of(new Competency("Experience", "The JD asks for: " + years), PROBLEM_SOLVING, COMMUNICATION)) {
            if (all.stream().noneMatch(a -> a.name().equalsIgnoreCase(c.name()))) {
                all.add(c);
            }
        }
        return List.copyOf(all);
    }

    private static List<Competency> hr(JobOpening job) {
        List<Competency> all = new ArrayList<>(List.of(COMMUNICATION,
                new Competency("Motivation for this role", "Knows what " + shorten(job.getTitle(), 80) + " involves and why they want it here."),
                OWNERSHIP));
        String years = yearsLine(job.getDescription());
        if (years != null) {
            all.add(new Competency("Experience", "The JD asks for: " + years));
        }
        List<String> where = new ArrayList<>();
        if (StringUtils.hasText(job.getLocation())) {
            where.add(job.getLocation().strip());
        }
        if (job.getWorkMode() != null) {
            where.add(job.getWorkMode().name().toLowerCase(java.util.Locale.ROOT).replace('_', ' '));
        }
        all.add(new Competency("Location and work mode", where.isEmpty() ? "Can work where and how this opening needs."
                : "This opening is: " + String.join(", ", where) + "."));
        all.add(new Competency("Notice period and joining", "Can join when the team needs them."));
        return List.copyOf(all);
    }

    /** The line that says how many years are asked for, or null. */
    private static String yearsLine(String description) {
        if (description == null) {
            return null;
        }
        for (String raw : description.split("\\R")) {
            Matcher m = YEARS.matcher(raw);
            if (m.find()) {
                String line = String.join(" ", JobRequirements.lines(raw));
                // A long paragraph: just the years.
                return line.length() <= 160 ? line : m.group().strip();
            }
        }
        return null;
    }

    static String shorten(String s, int max) {
        String t = s == null ? "" : s.strip();
        if (t.length() <= max) {
            return t;
        }
        int cut = t.lastIndexOf(' ', max - 1);
        return t.substring(0, cut > max / 2 ? cut : max - 1).strip().replaceAll("[,;:.]+$", "") + "…";
    }
}
