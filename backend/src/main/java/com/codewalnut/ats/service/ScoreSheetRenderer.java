package com.codewalnut.ats.service;

import com.codewalnut.ats.client.CodeReviewer.Action;
import com.codewalnut.ats.client.CodeReviewer.Status;
import com.codewalnut.ats.client.CodeReviewer.Talk;
import com.codewalnut.ats.client.CodeReviewer.TestEvidence;
import com.codewalnut.ats.dto.CodeReviewDtos.Check;
import com.codewalnut.ats.dto.CodeReviewDtos.Place;
import com.codewalnut.ats.dto.CodeReviewDtos.Point;
import com.codewalnut.ats.dto.CodeReviewDtos.Score;
import com.codewalnut.ats.dto.CodeReviewDtos.ScoreSheet;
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

/** ASMT-58: the score sheet as a PDF, laid out like the ones CodeWalnut's reviewers write by hand. */
@Component
public class ScoreSheetRenderer {

    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    private static final DateTimeFormatter LONG_DAY = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH);
    private static final DateTimeFormatter SHORT_DAY = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH);

    private final byte[] regular = resource("branding/LiberationSans-Regular.ttf");
    private final byte[] bold = resource("branding/LiberationSans-Bold.ttf");

    /** Who the sheet is about; no contact details, as interviewers open it too. */
    public record About(String candidate, String opening, Instant reviewed) {}

    public byte[] pdf(ScoreSheet s, About about) {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            PdfRendererBuilder builder = new PdfRendererBuilder();
            builder.useFastMode();
            builder.useFont(() -> new ByteArrayInputStream(regular), "Liberation Sans", 400, FontStyle.NORMAL, true);
            builder.useFont(() -> new ByteArrayInputStream(bold), "Liberation Sans", 700, FontStyle.NORMAL, true);
            builder.withHtmlContent(html(s, about), null);
            builder.toStream(out);
            builder.run();
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static final String STYLE = """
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
        h.append("<table class=\"band\"><tr><td class=\"score\">").append(s.score()).append("/100</td><td><b>Provisional score, prepared by AI from the source</b><br/>")
                .append(esc(s.summary())).append("</td></tr></table>");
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
            h.append(tr(row++)).append("<td>").append(esc(x.label())).append("</td><td>").append(x.points()).append('/').append(x.most()).append("</td><td>")
                    .append(esc(x.reason())).append("</td></tr>");
        }
        h.append("<tr class=\"total\"><td>TOTAL</td><td>").append(s.score()).append("/100</td><td>Provisional. A person checks it and decides.</td></tr></table>");
        h.append("<p class=\"small\" style=\"margin-top: 6pt;\"><b>Evidence:</b> ").append(s.filesRead()).append(" files read. ")
                .append(s.checksOnGitHub() == null ? "No checks on GitHub were seen. " : "Checks on GitHub: " + esc(s.checksOnGitHub()) + ". ")
                .append("Nothing was built, run or measured for this sheet.")
                .append(s.notRead().isEmpty() ? "" : " Not read: " + esc(String.join("; ", s.notRead().stream().limit(12).toList()))
                        + (s.notRead().size() > 12 ? " and " + (s.notRead().size() - 12) + " more" : "") + ".").append("</p>");

        h.append("<div class=\"page\"><h1>1 | Functional acceptance</h1><p class=\"sub\">What the source and its tests show for each point of the specification.</p>")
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
        points(h, "What was done well", s.strengths());

        h.append("</div><div class=\"page\"><h1>2 | Engineering quality and verification</h1><p class=\"sub\">Observations from the source: what was written, not what was proven.</p>");
        points(h, "Backend and data", s.backend());
        points(h, "Frontend", s.frontend());
        h.append("<h2>Tests and evidence</h2>");
        if (s.tests().isEmpty()) {
            h.append("<p>No tests or recorded checks were found.</p>");
        } else {
            h.append("<table class=\"grid\"><tr><th style=\"width: 27%;\">Written evidence</th><th style=\"width: 36%;\">Covers</th><th>How to improve</th></tr>");
            row = 0;
            for (TestEvidence t : s.tests()) {
                h.append(tr(row++)).append("<td>").append(esc(t.tests())).append("</td><td>").append(esc(t.covers())).append("</td><td>").append(esc(t.improve())).append("</td></tr>");
            }
            h.append("</table>");
        }
        if (StringUtils.hasText(s.aiUse())) {
            h.append("<h2>Use of AI tools</h2><p>").append(esc(s.aiUse())).append("</p>");
        }

        h.append("</div><div class=\"page\"><h1>3 | Pairing and improvement plan</h1><p class=\"sub\">Recommended next discussion, based on the exact submitted work.</p>")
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
                .append("run and to make a small change together. No final hiring decision should be made on this score alone.</p></div></body></html>").toString();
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
    private static String esc(String s) {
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
