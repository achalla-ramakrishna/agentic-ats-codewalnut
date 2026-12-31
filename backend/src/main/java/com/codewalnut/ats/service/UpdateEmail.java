package com.codewalnut.ats.service;

import com.codewalnut.ats.dto.DailyUpdateDtos.UpdateRow;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.util.StringUtils;
import org.springframework.web.util.HtmlUtils;

/** PIPE-68: a daily update as an email: a table with colours, and the same as plain text. Everything somebody typed is escaped. */
record UpdateEmail(String to, String from, String intro, List<UpdateRow> rows, String closing) {

    private static final String CELL = "border:1px solid #d0d7de;padding:8px 10px;vertical-align:top;text-align:left;";
    /** Background and text for each colour; dark enough on light to read. */
    private static final Map<String, String> TONES = Map.of("WORK", "background:#e6f0ff;color:#1b3d70;", "GOOD", "background:#e2f4e6;color:#14532d;",
            "DATE", "background:#f1e8fd;color:#4c1d95;", "WAIT", "background:#fff0de;color:#7c3a00;", "STOP", "background:#fde5e5;color:#8a1616;",
            "PLAIN", "color:#1f2933;");
    private static final Map<String, String> DOTS = Map.of("WORK", "🔵 ", "GOOD", "🟢 ", "DATE", "🟣 ", "WAIT", "🟠 ", "STOP", "🔴 ", "PLAIN", "");
    private static final String LEGEND = "🔵 Under way · 🟢 Work received or step passed · 🟣 Interview booked · 🟠 Needs action or on hold · 🔴 Not passed or rejected";
    private static final Map<String, String> HEADS = new LinkedHashMap<>();

    static {
        HEADS.put("No.", "5%");
        HEADS.put("Candidate", "20%");
        HEADS.put("Status", "19%");
        HEADS.put("What next", "28%");
        HEADS.put("Notes", "28%");
    }

    String html() {
        StringBuilder b = new StringBuilder("<div style=\"font-family:Arial,Helvetica,sans-serif;font-size:14px;line-height:1.5;color:#1f2933;\">")
                .append("<p>Hi ").append(safe(to)).append(",</p>").append(paragraph(intro));
        if (!rows.isEmpty()) {
            b.append("<p style=\"font-size:13px;color:#3e4c59;\">").append(LEGEND).append("</p>")
                    .append("<table style=\"border-collapse:collapse;width:100%;font-size:14px;\"><tr style=\"background:#1a3a55;color:#ffffff;\">");
            HEADS.forEach((head, width) -> b.append("<th style=\"").append(CELL).append("width:").append(width).append(";\">").append(head).append("</th>"));
            b.append("</tr>");
            int n = 0;
            for (UpdateRow r : rows) {
                String tone = UpdateWords.tone(r.status());
                b.append("<tr><td style=\"").append(CELL).append("\">").append(++n).append("</td><td style=\"").append(CELL).append("\"><strong style=\"font-size:16px;\">")
                        .append(safe(r.name())).append("</strong>").append(small(r.phone())).append(small(r.jobTitle())).append("</td><td style=\"").append(CELL)
                        .append(TONES.get(tone)).append("\"><strong>").append(DOTS.get(tone)).append(safe(r.status())).append("</strong></td><td style=\"").append(CELL)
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
