package com.codewalnut.ats.service;

import static com.codewalnut.ats.service.OpeningDashboardService.INDIA;
import static com.codewalnut.ats.service.ScoreSheetRenderer.esc;

import com.codewalnut.ats.domain.InterviewFeedback;
import com.codewalnut.ats.dto.CandidateSearchDtos.Found;
import com.codewalnut.ats.dto.CandidateSearchDtos.Search;
import com.codewalnut.ats.dto.CodeReviewDtos;
import com.codewalnut.ats.dto.CodeReviewDtos.Score;
import com.codewalnut.ats.dto.CodeReviewDtos.Summary;
import com.codewalnut.ats.dto.OpeningDashboardDtos.Journey;
import com.codewalnut.ats.dto.OpeningDashboardDtos.Step;
import com.codewalnut.ats.dto.OpeningDashboardDtos.StepNote;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/** PIPE-63: the list as searched, one candidate, or an answer of Ask AI as a PDF. Never with pay, a phone number or an email address. */
@Component
class CandidateSheets {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH);
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("d MMM yyyy, h:mm a", Locale.ENGLISH);
    /** Longer lists are cut, and say so. */
    static final int MOST_ROWS = 500;
    private static final int NOTES_A_STEP = 6;
    private static final int NOTE_LENGTH = 700;

    /** opening: the title of the opening that was chosen, null for all. */
    byte[] list(Search s, String opening, List<Found> shown, int total, String by) {
        StringBuilder h = start("Candidates", asked(s, opening) + " | " + total + (total == 1 ? " candidate" : " candidates") + " | " + stamp(by));
        if (shown.size() < total) {
            h.append("<div class=\"warn\">Only the first ").append(shown.size()).append(" are here. Add a filter to get a shorter list.</div>");
        }
        h.append("<table class=\"grid\"><tr><th style=\"width: 27%;\">Name</th><th>What is happening</th><th style=\"width: 14%;\">Waiting on</th>")
                .append("<th style=\"width: 10%;\">Coding score</th><th style=\"width: 12%;\">Last contact</th></tr>");
        int row = 0;
        for (Found f : shown) {
            h.append(row++ % 2 == 1 ? "<tr class=\"even\">" : "<tr>").append("<td><b>").append(esc(f.name())).append("</b><br/><span class=\"small\">").append(esc(f.jobTitle()))
                    .append("</span></td><td>").append(esc(f.happening())).append("</td><td>").append(esc(f.waitingOn())).append("</td><td>").append(score(f))
                    .append("</td><td>").append(ago(f.lastContact())).append("</td></tr>");
        }
        return end(h.append("</table>"));
    }

    record Said(String who, String about, String verdict, String good, String concerns, String why, Instant at) {

        static Said of(InterviewFeedback f, String round) {
            return new Said(f.getAuthorName() == null ? f.getAuthorEmail() : f.getAuthorName(), round, f.getRecommendation() == null ? null : f.getRecommendation().label(),
                    f.getStrengths(), f.getConcerns(), f.getDecisionReason(), f.getSubmittedAt());
        }
    }

    record Resume(Integer fitPercent, String headline, List<String> skills) {}

    /** resume and code: null when there is none, or the reader may not see it. */
    byte[] candidate(Found f, Journey j, List<Said> said, Resume resume, Summary code, String by) {
        StringBuilder h = start(f.name(), String.join(" | ", java.util.stream.Stream.of(f.jobTitle(), f.clientName(), stamp(by)).filter(StringUtils::hasText).toList()));
        h.append("<table class=\"band\"><tr><td><b>").append(esc(f.happening())).append("</b><br/>Waiting on: ").append(esc(f.waitingOn())).append(" | Last contact: ")
                .append(ago(f.lastContact()).toLowerCase(Locale.ENGLISH)).append(" | Added on ").append(day(f.addedAt())).append("</td></tr></table>");
        h.append("<h2>Hiring steps</h2><table class=\"grid\"><tr><th style=\"width: 27%;\">Step</th><th>How it stands</th><th style=\"width: 24%;\">Who</th>")
                .append("<th style=\"width: 15%;\">When</th></tr>");
        List<Step> steps = j.steps().stream().filter(s -> OpeningDashboardService.PLACES.contains(s.key())).toList();
        for (Step s : steps) {
            h.append("<tr><td>").append(esc(Happening.name(s.key()))).append("</td><td>").append(esc(stands(s))).append("</td><td>").append(esc(s.who())).append("</td><td>")
                    .append(s.at() == null ? "" : day(s.at())).append("</td></tr>");
        }
        h.append("</table>");
        if (code != null && code.score() != null) {
            h.append("<h2>Coding assignment: ").append(esc(CodeReviewDtos.total(code.score(), code.most()))).append("</h2><p>").append(text(code.summary()))
                    .append("</p><table class=\"grid\"><tr><th style=\"width: 34%;\">Area</th><th style=\"width: 11%;\">Score</th><th>Reason</th></tr>");
            for (Score x : code.scores()) {
                h.append("<tr><td>").append(esc(x.label())).append("</td><td>").append(x.most() == 0 ? "None" : x.points() + "/" + x.most()).append("</td><td>")
                        .append(text(x.reason())).append("</td></tr>");
            }
            h.append("</table><p class=\"small\" style=\"margin-top: 5pt;\">Scored by the AI from the code. A person decides.</p>");
        }
        if (!said.isEmpty()) {
            h.append("<h2>What interviewers and reviewers said</h2>");
            for (Said x : said) {
                h.append("<div class=\"point\"><b>").append(esc(x.about())).append(", ").append(esc(x.who())).append(x.verdict() == null ? "" : ": " + esc(x.verdict())).append("</b>")
                        .append(x.at() == null ? "" : " <span class=\"small\">" + day(x.at()) + "</span>").append(line("Good", x.good())).append(line("Concerns", x.concerns()))
                        .append(line("Why", x.why())).append("</div>");
            }
        }
        if (resume != null) {
            h.append("<h2>Résumé").append(resume.fitPercent() == null ? "" : ": " + resume.fitPercent() + "% match with the opening").append("</h2><p>").append(text(resume.headline()))
                    .append("</p>").append(resume.skills().isEmpty() ? "" : "<p><b>Skills:</b> " + text(String.join(", ", resume.skills())) + "</p>");
        }
        if (steps.stream().anyMatch(s -> !s.notes().isEmpty())) {
            h.append("<h2>Notes, calls and emails</h2>");
            for (Step s : steps) {
                for (StepNote n : s.notes().stream().limit(NOTES_A_STEP).toList()) {
                    h.append("<div class=\"point\"><b>").append(esc(Happening.name(s.key()))).append(" | ").append(esc(n.how())).append(n.in() ? " from the candidate" : "")
                            .append("</b> <span class=\"small\">").append(TIME.format(n.at().atZone(INDIA))).append(n.in() || n.who() == null ? "" : ", " + esc(n.who()))
                            .append("</span><br/>").append(text(cut(n.text()))).append("</div>");
                }
                if (s.notes().size() > NOTES_A_STEP) {
                    h.append("<p class=\"small\">").append(s.notes().size() - NOTES_A_STEP).append(" older ones under this step are in ATS Grove.</p>");
                }
            }
        }
        return end(h);
    }

    byte[] answer(String question, String answer, Instant at, String by, String base) {
        StringBuilder h = start("Ask AI", stamp(by));
        h.append("<table class=\"band\"><tr><td><b>").append(esc(PayWords.leaveOutAmounts(question))).append("</b><br/><span class=\"small\">Answered on ").append(TIME.format(at.atZone(INDIA)))
                .append("</span></td></tr></table>").append(MarkdownHtml.of(PayWords.leaveOutAmounts(answer), ScoreSheetRenderer::esc, base))
                .append("<p class=\"small\" style=\"margin-top: 8pt;\">Written by the AI from what ATS Grove knew at that moment. Check anything important before acting on it.</p>");
        return end(h);
    }

    /** The filters, in words: what a list holds and doesn't. */
    static String asked(Search s, String opening) {
        List<String> all = new ArrayList<>();
        all.add("Opening: " + (opening == null ? "all" : opening));
        if (s.q() != null) {
            all.add("Search: " + s.q());
        }
        if (s.step() != null) {
            all.add(Happening.name(s.step()));
        }
        if (s.waitingOn() != null) {
            all.add("Waiting on " + switch (s.waitingOn()) {
                case US -> "us";
                case CANDIDATE -> "the candidate";
                case NOBODY -> "nobody";
            });
        }
        all.add(s.status().getLabel());
        if (s.minScore() != null) {
            all.add("Coding score " + s.minScore() + " or more");
        }
        if (s.quietDays() != null) {
            all.add("Quiet for " + s.quietDays() + " days or more");
        }
        return String.join(" | ", all);
    }

    static String stands(Step s) {
        String mark = s.mark() == null ? null : s.mark().getLabel();
        // "Done · feedback due" is no longer true once the hiring team said how it went.
        String result = s.result() == null || mark != null && s.result().contains("feedback due") ? null : s.result();
        return mark != null ? mark + (result == null ? "" : " (" + result + ")") : result != null ? result : "SKIPPED".equals(s.state()) ? "Skipped" : "Not started";
    }

    static String ago(Instant at) {
        if (at == null) {
            return "Not yet";
        }
        long days = ChronoUnit.DAYS.between(LocalDate.ofInstant(at, INDIA), LocalDate.now(INDIA));
        return days <= 0 ? "Today" : days == 1 ? "Yesterday" : days + " days ago";
    }

    private static String score(Found f) {
        return f.score() == null ? "" : f.scoreOf() == 100 ? String.valueOf(f.score()) : f.score() + " of " + f.scoreOf();
    }

    private static String line(String label, String said) {
        return StringUtils.hasText(said) ? "<br/>" + label + ": " + text(cut(said)) : "";
    }

    private static String cut(String s) {
        return s == null || s.length() <= NOTE_LENGTH ? s : s.substring(0, NOTE_LENGTH).stripTrailing() + "…";
    }

    /** Free text: without pay, on its own lines. */
    private static String text(String s) {
        return esc(PayWords.leaveOut(s == null ? "" : s.strip())).replaceAll("\\n{2,}", "\n").replace("\n", "<br/>");
    }

    private static String day(Instant at) {
        return DAY.format(at.atZone(INDIA));
    }

    private static String stamp(String by) {
        return "Made by " + by + " on " + TIME.format(Instant.now().atZone(INDIA));
    }

    private static StringBuilder start(String title, String sub) {
        return new StringBuilder("<!DOCTYPE html><html><head><meta charset=\"utf-8\"/><title>").append(esc(title)).append("</title><style>").append(ScoreSheetRenderer.STYLE)
                .append("ul, ol { margin: 0 0 6pt 0; padding-left: 16pt; } li { margin-bottom: 3pt; } .grid { margin-bottom: 6pt; }</style></head><body>")
                .append("<div class=\"footer\"><table><tr><td>CODEWALNUT | FOR THE HIRING TEAM ONLY | ").append(day(Instant.now()).toUpperCase(Locale.ROOT))
                .append("</td><td style=\"text-align: right;\"><span class=\"no\"></span></td></tr></table></div><h1>").append(esc(title)).append("</h1><p class=\"sub\">")
                .append(esc(sub)).append("</p>");
    }

    private static byte[] end(StringBuilder h) {
        return ScoreSheetRenderer.write(h.append("</body></html>").toString());
    }
}
