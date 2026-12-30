package com.codewalnut.ats.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import java.util.function.Predicate;
import java.util.regex.Pattern;

/**
 * ASK-10, PIPE-63: pay stays out of what Ask AI reads and of what is downloaded or shared. Notes and emails are free text, so every
 * sentence or line that speaks about pay is left out as a whole. It looks for more than {@link SalaryMentions}, as people write
 * "20 L" or "hike" to each other: better a sentence too many than somebody's salary in a PDF.
 */
final class PayWords {

    static final String LEFT_OUT = "[pay left out]";

    private static final Pattern MORE = Pattern.compile("(?i)\\b(?:[ce]ctc|in[- ]hand|pay\\s?slips?|hike|inr|(?:fixed|variable|monthly|annual|base)\\s+pay)\\b|\\bc\\.t\\.c|"
            + "\\bp\\.a\\.|\\brs\\.?\\s?\\d|\\$\\s?\\d|\\bpay\\b[^.\\n]{0,30}\\d|\\bpackage\\s+(?:of|is|was)\\b[^.\\n]{0,20}\\d|\\d\\s?l\\b");
    /** "Expected: 20" beside a line that speaks about pay. */
    private static final Pattern FIGURE = Pattern.compile(
            "(?i)\\b(?:expected|expecting|expects|expectation|current|currently|fixed|variable|offer(?:ed)?)\\b\\W{0,4}(?:is|was|at)?\\W{0,3}\\d");
    /** A sentence, or a line. A number goes with what is before it: "Rs. 90000", "CTC approx. 12". */
    private static final Pattern PIECE = Pattern.compile("[^\\n]*?(?:[.!?;](?=\\s+(?![\\d₹$\\s]))|\\n|$)\\s*");
    private static final Pattern NUMBER = Pattern.compile("\\W*\\d[\\d.,\\s–-]*\\W*");

    private PayWords() {}

    static boolean in(String text) {
        return text != null && (SalaryMentions.in(text) || MORE.matcher(text).find());
    }

    static String leaveOut(String text) {
        return without(text, s -> in(s) || FIGURE.matcher(s).find());
    }

    /** For what the AI wrote or was asked: "pay isn't shown here" may stay, an amount may not. */
    static String leaveOutAmounts(String text) {
        return without(text, s -> in(s) && s.matches("(?s).*\\d.*"));
    }

    private static String without(String text, Predicate<String> pay) {
        if (!in(text)) {
            return text;
        }
        StringBuilder out = new StringBuilder();
        boolean just = false;
        var pieces = PIECE.matcher(text);
        while (pieces.find() && !pieces.group().isEmpty()) {
            String piece = pieces.group();
            boolean about = pay.test(piece) || just && NUMBER.matcher(piece).matches();
            if (!about) {
                out.append(piece);
            } else if (!just) {
                out.append(LEFT_OUT).append(piece.substring(piece.stripTrailing().length()));
            }
            just = about;
        }
        return out.toString().strip();
    }

    /** The same for every text in it. */
    static JsonNode leaveOut(JsonNode node) {
        if (node instanceof ObjectNode o) {
            o.properties().forEach(e -> e.setValue(leaveOut(e.getValue())));
        } else if (node instanceof ArrayNode a) {
            for (int i = 0; i < a.size(); i++) {
                a.set(i, leaveOut(a.get(i)));
            }
        } else if (node instanceof TextNode t) {
            return TextNode.valueOf(leaveOut(t.textValue()));
        }
        return node;
    }
}
