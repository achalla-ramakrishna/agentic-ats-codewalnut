package com.codewalnut.ats.service;

import com.codewalnut.ats.domain.JobOpening;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * An opening's must-haves and nice-to-haves (AINT-39), what AI interview reviewers judge answers against. Taken from
 * the opening's own lists when set, else read from the description's "Must have" and "Good / nice to have" sections.
 */
public final class JobRequirements {

    private JobRequirements() {}

    public record Split(List<String> mustHaves, List<String> niceToHaves, boolean fromDescription) {}

    private static final Pattern NICE = Pattern.compile(
            "(nice|good|great)[ -]?to[ -]?have|preferred|bonus|desirable|optional|plus points?|would be a plus");
    private static final Pattern MUST = Pattern.compile(
            "must[ -]?haves?|required|requirements|essential|mandatory|you('ll| will)? need|what we('re| are)? looking for|"
                    + "qualifications|skills|ideal candidate");
    private static final Pattern BULLET = Pattern.compile("^\\s*([-*•·]|\\d+[.)])\\s+");

    public static Split of(JobOpening job) {
        List<String> must = lines(job.getMustHaves());
        List<String> nice = lines(job.getNiceToHaves());
        if (!must.isEmpty() || !nice.isEmpty()) {
            return new Split(must, nice, false);
        }
        Split read = fromDescription(job.getDescription());
        return new Split(read.mustHaves(), read.niceToHaves(), true);
    }

    /** One requirement per non-empty line, without bullets. */
    public static List<String> lines(String text) {
        List<String> out = new ArrayList<>();
        if (text == null) {
            return out;
        }
        for (String line : text.split("\\R")) {
            String clean = clean(line);
            if (!clean.isEmpty()) {
                out.add(clean);
            }
        }
        return out;
    }

    /** The bullets under the description's must-have and nice-to-have headings. */
    public static Split fromDescription(String description) {
        List<String> must = new ArrayList<>();
        List<String> nice = new ArrayList<>();
        if (description == null || description.isBlank()) {
            return new Split(must, nice, true);
        }
        List<String> section = null;
        boolean bulleted = false;
        for (String raw : description.split("\\R")) {
            if (raw.isBlank()) {
                continue;
            }
            boolean bullet = BULLET.matcher(raw).find();
            String text = clean(raw);
            String h = text.toLowerCase(Locale.ROOT);
            boolean named = NICE.matcher(h).find() || MUST.matcher(h).find();
            // A marked heading (# , **, or ending with ":") starts a section; a short line naming one does too.
            // A bullet ending in ":" ("* Ideal Candidate:") is a heading too.
            boolean colon = raw.strip().endsWith(":") || raw.strip().endsWith(":**");
            if (text.length() <= 60 && ((!bullet && (strongHeading(raw) || named && text.split("\\s+").length <= 6)) || (bullet && colon))) {
                section = NICE.matcher(h).find() ? nice : MUST.matcher(h).find() ? must : null;
                bulleted = false;
                continue;
            }
            if (section != null && !bullet && bulleted) {
                section = null; // a plain line after a bulleted list ends the section ("Location: Bangalore")
            }
            if (section != null && !text.isEmpty()) {
                section.add(text);
                bulleted |= bullet;
            }
        }
        return new Split(must, nice, true);
    }

    private static boolean strongHeading(String raw) {
        String r = raw.strip();
        return r.startsWith("#") || r.startsWith("**") || r.endsWith(":") || r.endsWith(":**");
    }

    private static String clean(String line) {
        String s = BULLET.matcher(line).replaceFirst("");
        s = s.replaceAll("\\*\\*|__|^#+\\s*", "").replaceAll("\\[edit[^]]*]", "").strip();
        if (s.endsWith(":")) {
            s = s.substring(0, s.length() - 1).strip();
        }
        return s;
    }
}
