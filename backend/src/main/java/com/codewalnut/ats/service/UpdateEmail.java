package com.codewalnut.ats.service;

import com.codewalnut.ats.dto.DailyUpdateDtos.UpdateRow;
import java.util.List;
import java.util.Map;
import org.springframework.util.StringUtils;
import org.springframework.web.util.HtmlUtils;

/** PIPE-68: a daily update as an email: a table with colours, and the same as plain text. Everything somebody typed is escaped. */
record UpdateEmail(String to, String from, String intro, List<UpdateRow> rows, String closing) {

    private static final String CELL = "border:1px solid #d0d7de;padding:8px 10px;vertical-align:top;text-align:left;";
    /** Background and text for each colour; dark enough on light to read. */
    private static final Map<String, String> TONES = Map.of("GOOD", "background:#d9f2e0;color:#0b4f26;", "WAIT", "background:#fff0c7;color:#5c4000;",
            "STOP", "background:#fbdcdc;color:#7a1414;", "DATE", "background:#dbe9ff;color:#123a75;", "PLAIN", "background:#eef1f4;color:#26313c;");

    String html() {
        StringBuilder b = new StringBuilder("<div style=\"font-family:Arial,Helvetica,sans-serif;font-size:14px;line-height:1.5;color:#1f2933;\">")
                .append("<p>Hi ").append(safe(to)).append(",</p>").append(paragraph(intro));
        if (!rows.isEmpty()) {
            b.append("<table style=\"border-collapse:collapse;width:100%;font-size:14px;\"><tr style=\"background:#26313c;color:#ffffff;\">");
            for (String head : List.of("No.", "Candidate", "Status", "What next", "Notes")) {
                b.append("<th style=\"").append(CELL).append("\">").append(head).append("</th>");
            }
            b.append("</tr>");
            int n = 0;
            for (UpdateRow r : rows) {
                b.append("<tr><td style=\"").append(CELL).append("\">").append(++n).append("</td><td style=\"").append(CELL).append("\"><strong style=\"font-size:16px;\">")
                        .append(safe(r.name())).append("</strong>").append(small(r.phone())).append(small(r.jobTitle())).append("</td><td style=\"").append(CELL)
                        .append(TONES.get(UpdateWords.tone(r.status()))).append("\"><strong>").append(safe(r.status())).append("</strong></td><td style=\"").append(CELL)
                        .append("\">").append(safe(r.next())).append("</td><td style=\"").append(CELL).append("\">").append(safe(r.notes())).append("</td></tr>");
            }
            b.append("</table>");
        }
        return b.append(paragraph(closing)).append("<p>Regards,<br>").append(safe(from)).append("</p></div>").toString();
    }

    String text() {
        StringBuilder b = new StringBuilder("Hi ").append(to).append(",\n\n");
        if (StringUtils.hasText(intro)) {
            b.append(intro).append("\n\n");
        }
        int n = 0;
        for (UpdateRow r : rows) {
            b.append(++n).append(". ").append(r.name()).append(StringUtils.hasText(r.phone()) ? " (" + r.phone() + ")" : "").append('\n');
            line(b, "Status", r.status());
            line(b, "What next", r.next());
            line(b, "Notes", r.notes());
            b.append('\n');
        }
        if (StringUtils.hasText(closing)) {
            b.append(closing).append("\n\n");
        }
        return b.append("Regards,\n").append(from).append('\n').toString();
    }

    private static void line(StringBuilder b, String what, String text) {
        if (StringUtils.hasText(text)) {
            b.append("   ").append(what).append(": ").append(text.replace("\n", "; ")).append('\n');
        }
    }

    private static String paragraph(String text) {
        return StringUtils.hasText(text) ? "<p>" + safe(text) + "</p>" : "";
    }

    private static String small(String text) {
        return StringUtils.hasText(text) ? "<br><span style=\"color:#52606d;\">" + safe(text) + "</span>" : "";
    }

    private static String safe(String text) {
        return text == null ? "" : HtmlUtils.htmlEscape(text, "UTF-8").replace("\r\n", "\n").replace("\n", "<br>");
    }
}
