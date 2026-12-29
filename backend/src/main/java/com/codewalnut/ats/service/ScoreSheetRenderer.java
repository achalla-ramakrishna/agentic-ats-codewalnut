package com.codewalnut.ats.service;

import com.codewalnut.ats.client.CodeReviewer.Action;
import com.codewalnut.ats.client.CodeReviewer.Proof;
import com.codewalnut.ats.client.CodeReviewer.Severity;
import com.codewalnut.ats.client.CodeReviewer.Status;
import com.codewalnut.ats.client.CodeReviewer.Talk;
import com.codewalnut.ats.client.CodeReviewer.TestEvidence;
import com.codewalnut.ats.dto.CodeReviewDtos;
import com.codewalnut.ats.dto.CodeReviewDtos.Check;
import com.codewalnut.ats.dto.CodeReviewDtos.Correction;
import com.codewalnut.ats.dto.CodeReviewDtos.Gap;
import com.codewalnut.ats.dto.CodeReviewDtos.Mark;
import com.codewalnut.ats.dto.CodeReviewDtos.MarkStatus;
import com.codewalnut.ats.dto.CodeReviewDtos.Place;
import com.codewalnut.ats.dto.CodeReviewDtos.Point;
import com.codewalnut.ats.dto.CodeReviewDtos.Score;
import com.codewalnut.ats.dto.CodeReviewDtos.ScoreSheet;
import com.codewalnut.ats.dto.CodeReviewDtos.TestsRun;
import com.openhtmltopdf.outputdevice.helper.BaseRendererBuilder.FontStyle;
import com.openhtmltopdf.pdfboxout.PdfRendererBuilder;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/** ASMT-58, ASMT-59: the score sheet as a PDF, laid out like the ones CodeWalnut's reviewers write by hand. */
@Component
public class ScoreSheetRenderer {

    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    private static final DateTimeFormatter LONG_DAY = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH);
    private static final DateTimeFormatter SHORT_DAY = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH);

    private static final byte[] REGULAR = resource("branding/LiberationSans-Regular.ttf");
    private static final byte[] BOLD = resource("branding/LiberationSans-Bold.ttf");

    /** Who the sheet is about; no contact details, as interviewers open it too. */
    public record About(String candidate, String opening, Instant reviewed, int version, TestsRun testsRun) {}

    public byte[] pdf(ScoreSheet s, About about) {
        return write(html(s, about));
    }

    /** Any page in this layout (also PIPE-63). */
    static byte[] write(String html) {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            PdfRendererBuilder builder = new PdfRendererBuilder();
            builder.useFastMode();
            builder.useFont(() -> new ByteArrayInputStream(REGULAR), "Liberation Sans", 400, FontStyle.NORMAL, true);
            builder.useFont(() -> new ByteArrayInputStream(BOLD), "Liberation Sans", 700, FontStyle.NORMAL, true);
            builder.withHtmlContent(html, null);
            builder.toStream(out);
            builder.run();
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static final String STYLE = """
            @page { size: A4; margin: 44pt 50pt 56pt 50pt; @bottom-center { content: element(footer); vertical-align: top; } }
            body { font-family: 'Liberation Sans'; font-size: 9.5pt; line-height: 1.4; color: #17324d; margin: 0; }
            h1 { font-size: 22pt; line-height: 1.15; margin: 0 0 4pt 0; }
            h2 { font-size: 14pt; color: #0b7f7f; margin: 14pt 0 5pt 0; page-break-after: avoid; }
            p { margin: 0 0 6pt 0; }
            a { color: #0b7f7f; }
            .page { page-break-before: always; }
            .sub { color: #5a6b7b; margin-bottom: 10pt; }
            .small { font-size: 8pt; color: #5a6b7b; }
            .band { width: 100%; border-collapse: collapse; background: #e8f2f3; margin-bottom: 9pt; }
            .band td { padding: 9pt 12pt; vertical-align: middle; }
            .score { font-size: 27pt; font-weight: bold; color: #0b7f7f; width: 122pt; }
            .warn { background: #fdf3e3; border-left: 3pt solid #c77700; padding: 7pt 10pt; margin: 0 0 9pt 0; }
            .grid { width: 100%; border-collapse: collapse; font-size: 8.5pt; line-height: 1.35; -fs-table-paginate: paginate; }
            .grid th { background: #17324d; color: #ffffff; text-align: left; padding: 6pt; }
            .grid td { border: 0.6pt solid #cfd8e0; padding: 6pt; vertical-align: top; }
            .grid tr { page-break-inside: avoid; }
            .even td { background: #f1f4f7; }
            .total td { font-weight: bold; }
            .area td { background: #e8f2f3; font-weight: bold; }
            .fixed { color: #8a4b00; }
            .point { margin: 0 0 5pt 0; }
            .footer { position: running(footer); border-top: 0.8pt solid #b9c5d0; padding-top: 5pt; font-size: 7.5pt; color: #5a6b7b; }
            .footer table { width: 100%; border-collapse: collapse; } .footer td { padding: 0; }
            .no::after { content: counter(page); }
            """;

    String html(ScoreSheet s, About about) {
        String day = about.reviewed() == null ? "" : LONG_DAY.format(about.reviewed().atZone(INDIA));
        String kind = s.assignment().split(":")[0];
        StringBuilder h = new StringBuilder("<!DOCTYPE html><html><head><meta charset=\"utf-8\"/><title>").append(esc(kind)).append(" score sheet</title><style>")
                .append(STYLE).append("</style></head><body><div class=\"footer\"><table><tr><td>CODEWALNUT | INTERNAL CANDIDATE REVIEW | ")
                .append(about.reviewed() == null ? "" : SHORT_DAY.format(about.reviewed().atZone(INDIA)).toUpperCase(Locale.ROOT))
                .append("</td><td style=\"text-align: right;\"><span class=\"no\"></span></td></tr></table></div>");

        h.append("<h1>").append(esc(kind)).append(" coding assessment</h1><p class=\"sub\">").append(esc(String.join(" | ",
                java.util.stream.Stream.of(about.candidate(), about.opening(), day).filter(StringUtils::hasText).toList()))).append("</p>");
        boolean full = s.most() == 100;
        h.append("<table class=\"band\"><tr><td class=\"score\">").append(full ? s.score() + "/100" : s.score() + " of " + s.most()).append("</td><td><b>")
                .append(about.testsRun() != null && about.testsRun().passed() ? "Provisional score from the source, tests run by a person" : "Provisional static score")
                .append("</b><br/>").append(esc(s.summary()))
                .append(full ? "" : "<br/><b>No full score:</b> " + (100 - s.most()) + " points weren't asked for or couldn't be judged. Don't compare it with a score out of 100.")
                .append("</td></tr></table>");
        if (!s.warnings().isEmpty()) {
            h.append("<div class=\"warn\"><b>Look at this first</b>");
            s.warnings().forEach(w -> h.append("<div>").append(point(w)).append("</div>"));
            h.append("</div>");
        }
        h.append("<p><b>Submission:</b> ").append(link("Open the work", s.workUrl())).append(" | ").append(esc(s.what())).append(" | ")
                .append(s.commits() == null ? "commits not known" : s.commits() >= 100 ? "100 or more commits" : s.commits() + (s.commits() == 1 ? " commit" : " commits"))
                .append(" | reviewed version ").append(link(s.commit().substring(0, 12), s.repoUrl() + "/tree/" + s.commit())).append("</p>");
        h.append("<p><b>Assessment scope:</b> ").append(StringUtils.hasText(s.note()) ? esc(s.note()) : esc(s.assignment()) + ", with the starter repository's own brief.")
                .append("</p>");
        h.append("<h2>Score breakdown</h2><table class=\"grid\"><tr><th style=\"width: 29%;\">Assessment area</th><th style=\"width: 11%;\">Score</th><th>Reason</th></tr>");
        int row = 0;
        for (Score x : s.scores()) {
            h.append(tr(row++)).append("<td>").append(esc(x.label())).append("</td><td>").append(x.most() == 0 ? "None" : x.points() + "/" + x.most()).append("</td><td>")
                    .append(esc(x.reason())).append("</td></tr>");
        }
        h.append("<tr class=\"total\"><td>TOTAL</td><td>").append(full ? s.score() + "/100" : s.score() + " of " + s.most())
                .append("</td><td>Provisional. A person checks it and decides.</td></tr></table>");
        h.append("<p class=\"small\" style=\"margin-top: 6pt;\"><b>Review:</b> version ").append(about.version()).append(day.isEmpty() ? "" : " of " + day)
                .append(s.standard() == null ? ". " : ", by CodeWalnut's scoring standard of " + esc(s.standard()) + ". ").append(independentCheck(s)).append("<br/><b>Evidence:</b> ")
                .append(testsRun(about.testsRun())).append(s.filesRead()).append(" files read. ")
                .append(s.checksOnGitHub() == null ? "No checks on GitHub were seen. " : "Checks on GitHub: " + esc(s.checksOnGitHub()) + ". ")
                .append("Nothing was built, run or measured by the AI.")
                .append(s.notRead().isEmpty() ? "" : " Not read: " + esc(String.join("; ", s.notRead().stream().limit(12).toList()))
                        + (s.notRead().size() > 12 ? " and " + (s.notRead().size() - 12) + " more" : "") + ".").append("</p>");
        points(h, "What was done well", s.strengths());
        if (!s.gaps().isEmpty()) {
            h.append("<h2>Gaps that matter most</h2>");
            s.gaps().forEach(g -> h.append("<div class=\"point\">&#8226; ").append(gap(g)).append("</div>"));
        }
        if (StringUtils.hasText(s.nextStep())) {
            h.append("<h2>Next step</h2><p>").append(esc(s.nextStep())).append("</p>");
        }

        int page = 1;
        if (!s.marks().isEmpty()) {
            h.append("<div class=\"page\"><h1>").append(page++).append(" | Scorecard in detail</h1><p class=\"sub\">Every point of the score, with what earned or cost it.</p>");
            marks(h, s);
            if (!s.corrections().isEmpty()) {
                h.append("<h2>What the independent check corrected on this sheet</h2>");
                for (Correction c : s.corrections()) {
                    h.append("<div class=\"point\">&#8226; <b>").append(esc(c.about().replaceAll("[.:]+$", ""))).append(":</b> ").append(esc(c.why())).append(places(c.places())).append("</div>");
                }
            }
            h.append("</div>");
        }
        h.append("<div class=\"page\"><h1>").append(page++).append(" | Functional acceptance</h1><p class=\"sub\">What the source and its tests show for each point of the specification.</p>")
                .append("<table class=\"grid\"><tr><th style=\"width: 27%;\">Criterion</th><th style=\"width: 17%;\">Status</th><th>Evidence and remaining gap</th></tr>");
        row = 0;
        for (Check c : s.checks()) {
            h.append(tr(row++)).append("<td>").append(esc(c.id() + " | " + c.label())).append("</td><td>").append(status(c.status())).append("</td><td>").append(esc(c.evidence()));
            if (StringUtils.hasText(c.gap())) {
                h.append(" <b>Gap:</b> ").append(esc(c.gap()));
            }
            h.append(places(c.places())).append("</td></tr>");
        }
        h.append("</table>");

        h.append("</div><div class=\"page\"><h1>").append(page++).append(" | Engineering quality and verification</h1><p class=\"sub\">Observations from the source: what was written, not what was proven.</p>");
        points(h, "Backend and data", s.backend());
        points(h, "Frontend", s.frontend());
        h.append("<h2>Tests and evidence</h2>");
        if (s.tests().isEmpty()) {
            h.append("<p>No tests or recorded checks were found.</p>");
        } else {
            h.append("<table class=\"grid\"><tr><th style=\"width: 27%;\">Written evidence</th><th style=\"width: 36%;\">Covers</th><th>How to improve</th></tr>");
            row = 0;
            for (TestEvidence t : s.tests()) {
                h.append(tr(row++)).append("<td>").append(esc(t.tests())).append(proof(t.proof())).append("</td><td>").append(esc(t.covers())).append("</td><td>").append(esc(t.improve())).append("</td></tr>");
            }
            h.append("</table>");
        }
        if (StringUtils.hasText(s.aiUse())) {
            h.append("<h2>Use of AI tools</h2><p>").append(esc(s.aiUse())).append("</p>");
        }

        h.append("</div><div class=\"page\"><h1>").append(page).append(" | Pairing and improvement plan</h1><p class=\"sub\">Recommended next discussion, based on the exact submitted work.</p>")
                .append("<table class=\"grid\"><tr><th style=\"width: 10%;\">Priority</th><th style=\"width: 40%;\">Action</th><th>Evidence to request</th></tr>");
        row = 0;
        for (Action a : s.plan()) {
            h.append(tr(row++)).append("<td>").append(a.priority()).append("</td><td>").append(esc(a.action())).append("</td><td>").append(esc(a.evidence())).append("</td></tr>");
        }
        h.append("</table>");
        if (!s.pairing().isEmpty()) {
            h.append("<h2>Suggested ").append(s.pairing().stream().mapToInt(Talk::minutes).sum()).append("-minute technical pairing</h2>");
            s.pairing().forEach(t -> h.append("<div class=\"point\">&#8226; <b>").append(t.minutes()).append(" min:</b> ").append(esc(t.topic())).append("</div>"));
        }
        return h.append("<h2>How to use this sheet</h2><p>The score is a starting point. Use the pairing session to check that the work is their own, to see the tests ")
                .append("run and to make a small change together. Compare scores only between people who had the same task. No final hiring decision should be made on this score alone.</p></div></body></html>").toString();
    }

    private static void marks(StringBuilder h, ScoreSheet s) {
        h.append("<table class=\"grid\"><tr><th style=\"width: 27%;\">Sub-point</th><th style=\"width: 14%;\">Points</th><th>Evidence and gap</th></tr>");
        String area = null;
        for (Mark m : s.marks()) {
            String number = m.id().split("[.]")[0];
            if (!number.equals(area)) {
                area = number;
                CodeReviewDtos.Score x = s.scores().get(Integer.parseInt(number) - 1);
                h.append("<tr class=\"area\"><td>").append(esc(number + " | " + x.label())).append("</td><td>").append(x.most() == 0 ? "None" : x.points() + "/" + x.most()).append("</td><td></td></tr>");
            }
            h.append("<tr><td>").append(esc(m.id() + " " + m.label())).append("</td><td>").append(judged(m)).append("</td><td>").append(esc(m.finding()));
            if (StringUtils.hasText(m.gap())) {
                h.append(" <b>Gap:</b> ").append(esc(m.gap()));
            }
            if (StringUtils.hasText(m.correction())) {
                h.append(" <span class=\"fixed\"><b>").append(m.was() != null && m.was() != m.points() ? "Independent check, was " + m.was() + ":" : "Independent check:").append("</b> ")
                        .append(esc(m.correction())).append("</span>");
            }
            h.append(places(m.places())).append("</td></tr>");
        }
        h.append("</table>");
    }

    private static String judged(Mark m) {
        return m.status() == MarkStatus.NOT_ASKED ? "Not asked for" : m.status() == MarkStatus.CANT_TELL ? "Can't tell" : m.points() + "/" + m.most();
    }

    private static String independentCheck(ScoreSheet s) {
        long fixed = s.corrections().size() + s.marks().stream().filter(m -> m.correction() != null).count();
        return s.standard() == null ? "" : !s.checked() ? "The independent check (Aegis) couldn't be done, so check the facts with extra care."
                : "The independent check (Aegis) compared the sheet with the code" + (fixed == 0 ? " and found nothing to correct." : " and corrected " + fixed + (fixed == 1 ? " thing." : " things."));
    }

    private static String testsRun(TestsRun t) {
        return t == null ? "" : "Tests run by " + esc(t.by()) + " on " + SHORT_DAY.format(t.at().atZone(INDIA)) + (t.passed() ? ", they passed: " : ", not all passed: ")
                + esc(t.note()) + (t.note().endsWith(".") ? " " : ". ");
    }

    private static String proof(Proof p) {
        return p == null ? "" : "<br/><span class=\"small\">" + switch (p) {
            case WRITTEN -> "Written, no run shown";
            case REPORTED -> "Reported by the candidate";
            case RUN_ON_GITHUB -> "Run by GitHub's checks";
        } + "</span>";
    }

    private static String gap(Gap g) {
        return (g.severity() == null ? "" : "<b>" + severity(g.severity()) + ":</b> ") + point(new Point(g.title(), g.text(), g.places()));
    }

    static String severity(Severity s) {
        return switch (s) {
            case HIGH -> "High";
            case MEDIUM -> "Medium";
            case LOW -> "Low";
        };
    }

    private static void points(StringBuilder h, String title, List<Point> all) {
        if (!all.isEmpty()) {
            h.append("<h2>").append(esc(title)).append("</h2>");
            all.forEach(p -> h.append("<div class=\"point\">&#8226; ").append(point(p)).append("</div>"));
        }
    }

    private static String point(Point p) {
        return "<b>" + esc(p.title() == null ? "" : p.title().replaceAll("[.:]+$", "")) + ":</b> " + esc(p.text()) + places(p.places());
    }

    private static String places(List<Place> all) {
        return all.isEmpty() ? "" : " <span class=\"small\">" + all.stream().map(p -> link(p.label(), p.url())).collect(Collectors.joining(", ")) + "</span>";
    }

    private static String tr(int row) {
        return row % 2 == 1 ? "<tr class=\"even\">" : "<tr>";
    }

    static String status(Status s) {
        return switch (s == null ? Status.CANT_TELL : s) {
            case SUPPORTED -> "Source supported";
            case PARTIAL -> "Partial";
            case MISSING -> "Missing";
            case NOT_ASKED -> "Not asked for";
            case CANT_TELL -> "Can't tell";
        };
    }

    private static String link(String label, String url) {
        return url == null || !url.startsWith("https://github.com/") && !url.startsWith("https://www.github.com/") ? esc(label)
                : "<a href=\"" + esc(url) + "\">" + esc(label) + "</a>";
    }

    /** Also drops what the font can't draw and XML doesn't allow, such as emoji and control characters. */
    static String esc(String s) {
        return s == null ? "" : s.replaceAll("[\\p{Cntrl}&&[^\\n\\t]]|[\\p{Cs}\\p{So}\\uFFFE\\uFFFF]", "").replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;");
    }

    private static byte[] resource(String path) {
        try (InputStream in = ScoreSheetRenderer.class.getClassLoader().getResourceAsStream(path)) {
            return in.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
