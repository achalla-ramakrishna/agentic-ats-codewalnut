package com.codewalnut.ats.service;

import java.util.ArrayList;
import java.util.List;
import java.util.function.UnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The Markdown an answer of Ask AI is written in, as HTML for a PDF: the same few forms as the page's Markdown component. */
final class MarkdownHtml {

    private static final Pattern BULLET = Pattern.compile("^\\s*[-*•]\\s+");
    private static final Pattern NUMBER = Pattern.compile("^\\s*\\d+[.)]\\s+");
    private static final Pattern HEADING = Pattern.compile("^#{1,4}\\s+");
    private static final Pattern ROW = Pattern.compile("^\\s*\\|.*\\|\\s*$");
    private static final Pattern RULE = Pattern.compile("^\\s*\\|[\\s:|-]+\\|\\s*$");
    private static final Pattern TOKEN = Pattern.compile("\\[([^\\]]+)\\]\\(([^)\\s]+)\\)|\\*\\*([^*]+)\\*\\*|`([^`]+)`|(?<!\\w)_([^_]+)_(?!\\w)");

    private MarkdownHtml() {}

    /** esc: makes text safe for the PDF; base: the app's address, for links into it. */
    static String of(String text, UnaryOperator<String> esc, String base) {
        StringBuilder h = new StringBuilder();
        String[] lines = text.replace("\r", "").split("\n");
        int i = 0;
        while (i < lines.length) {
            String line = lines[i];
            if (line.isBlank()) {
                i++;
            } else if (HEADING.matcher(line).find()) {
                h.append("<h2>").append(inline(HEADING.matcher(line).replaceFirst(""), esc, base)).append("</h2>");
                i++;
            } else if (ROW.matcher(line).matches() && i + 1 < lines.length && RULE.matcher(lines[i + 1]).matches()) {
                h.append("<table class=\"grid\"><tr>");
                cells(line).forEach(c -> h.append("<th>").append(inline(c, esc, base)).append("</th>"));
                h.append("</tr>");
                i += 2;
                while (i < lines.length && ROW.matcher(lines[i]).matches()) {
                    h.append("<tr>");
                    cells(lines[i++]).forEach(c -> h.append("<td>").append(inline(c, esc, base)).append("</td>"));
                    h.append("</tr>");
                }
                h.append("</table>");
            } else if (BULLET.matcher(line).find() || NUMBER.matcher(line).find()) {
                boolean ordered = !BULLET.matcher(line).find();
                Pattern item = ordered ? NUMBER : BULLET;
                h.append(ordered ? "<ol>" : "<ul>");
                while (i < lines.length && item.matcher(lines[i]).find()) {
                    StringBuilder said = new StringBuilder(item.matcher(lines[i++]).replaceFirst(""));
                    while (i < lines.length && lines[i].matches("\\s{2,}\\S.*") && !BULLET.matcher(lines[i]).find() && !NUMBER.matcher(lines[i]).find()) {
                        said.append(' ').append(lines[i++].strip());
                    }
                    h.append("<li>").append(inline(said.toString(), esc, base)).append("</li>");
                }
                h.append(ordered ? "</ol>" : "</ul>");
            } else {
                List<String> paragraph = new ArrayList<>();
                do {
                    paragraph.add(inline(lines[i++], esc, base));
                } while (i < lines.length && !lines[i].isBlank() && !HEADING.matcher(lines[i]).find() && !BULLET.matcher(lines[i]).find()
                        && !NUMBER.matcher(lines[i]).find() && !ROW.matcher(lines[i]).matches());
                h.append("<p>").append(String.join("<br/>", paragraph)).append("</p>");
            }
        }
        return h.toString();
    }

    private static List<String> cells(String row) {
        return java.util.Arrays.stream(row.strip().replaceAll("^\\||\\|$", "").split("\\|", -1)).map(String::strip).toList();
    }

    private static String inline(String text, UnaryOperator<String> esc, String base) {
        StringBuilder h = new StringBuilder();
        Matcher m = TOKEN.matcher(text);
        int from = 0;
        while (m.find()) {
            h.append(esc.apply(text.substring(from, m.start())));
            from = m.end();
            if (m.group(1) != null) {
                String to = m.group(2).matches("/(?!/).*") ? base.replaceAll("/$", "") + m.group(2) : m.group(2).startsWith("https://") ? m.group(2) : null;
                h.append(to == null ? esc.apply(m.group(1)) : "<a href=\"" + esc.apply(to) + "\">" + esc.apply(m.group(1)) + "</a>");
            } else if (m.group(3) != null) {
                h.append("<b>").append(esc.apply(m.group(3))).append("</b>");
            } else {
                h.append(esc.apply(m.group(4) != null ? m.group(4) : m.group(5)));
            }
        }
        return h.append(esc.apply(text.substring(from))).toString();
    }
}
