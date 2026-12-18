package com.codewalnut.ats.service;

import com.codewalnut.ats.dto.OnboardingDtos.LinkInput;
import com.codewalnut.ats.dto.OnboardingDtos.LinkView;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.springframework.util.StringUtils;

/** ONB-40: links and videos on an onboarding task, kept as JSON on the task. */
final class OnboardingLinks {

    private static final ObjectMapper JSON = new ObjectMapper().findAndRegisterModules();

    private OnboardingLinks() {}

    record Stored(String label, String url, String addedBy, Instant addedAt) {}

    static List<LinkView> views(String json) {
        return parse(json).stream().map(l -> new LinkView(l.label(), l.url(), video(l.url()), l.addedBy(), l.addedAt())).toList();
    }

    /** Replaces the list; keeps who added a link (and when) for links that stay. */
    static String write(List<LinkInput> input, String actor, String previous) {
        List<Stored> before = parse(previous);
        List<Stored> out = new ArrayList<>();
        for (LinkInput in : input) {
            String url = in.url().strip();
            if (!url.matches("(?i)https?://\\S+")) {
                throw new IllegalArgumentException("links: each link must start with http:// or https://");
            }
            Stored old = before.stream().filter(b -> b.url().equals(url)).findFirst().orElse(null);
            String label = StringUtils.hasText(in.label()) ? in.label().strip() : url.replaceFirst("(?i)^https?://(www\\.)?", "");
            out.add(old != null ? new Stored(label, url, old.addedBy(), old.addedAt()) : new Stored(label, url, actor, Instant.now()));
        }
        try {
            return out.isEmpty() ? null : JSON.writeValueAsString(out);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    static List<Stored> parse(String json) {
        if (json == null || json.isBlank()) {
            return new ArrayList<>();
        }
        try {
            return new ArrayList<>(JSON.readValue(json, new TypeReference<List<Stored>>() {}));
        } catch (Exception e) {
            return new ArrayList<>();
        }
    }

    static boolean video(String url) {
        String u = url.toLowerCase(Locale.ROOT);
        return u.contains("youtube.com/") || u.contains("youtu.be/") || u.contains("loom.com/") || u.contains("vimeo.com/")
                || u.contains("fathom.video/") || u.matches(".*\\.(mp4|webm|mov)(\\?.*)?$");
    }
}
