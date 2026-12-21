package com.codewalnut.ats.client;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

/**
 * AINT-41: Google Cloud Speech-to-Text v1 with an API key ({@code GOOGLE_SPEECH_API_KEY}): long-running recognition
 * of one answer (up to a few minutes, sent inline), polled until done. Phrase hints carry technical terms.
 */
@Slf4j
public class GoogleSpeechClient implements SpeechToText {

    public static final String BASE_URL = "https://speech.googleapis.com/v1";
    private static final Duration WAIT = Duration.ofMinutes(4);

    private final RestClient rest;
    private final String apiKey;
    private final String language;
    private final String model;

    public GoogleSpeechClient(RestClient rest, String apiKey, String language, String model) {
        this.rest = rest;
        this.apiKey = apiKey;
        this.language = language;
        this.model = model;
    }

    @Override
    public boolean enabled() {
        return true;
    }

    @Override
    public String transcribe(byte[] oggOpus, List<String> phrases) {
        return transcribeWithConfidence(oggOpus, phrases).text();
    }

    @Override
    public Result transcribeWithConfidence(byte[] oggOpus, List<String> phrases) {
        try {
            return run(oggOpus, phrases);
        } catch (RestClientResponseException e) {
            if (e.getStatusCode().value() == 400 && !phrases.isEmpty()) {
                // Some models refuse phrase hints; try once without them.
                log.warn("Speech-to-Text refused the request ({}); trying without phrase hints", e.getResponseBodyAsString());
                try {
                    return run(oggOpus, List.of());
                } catch (RestClientResponseException again) {
                    throw failure(again);
                }
            }
            throw failure(e);
        }
    }

    @SuppressWarnings("unchecked")
    private Result run(byte[] audio, List<String> phrases) {
        Map<String, Object> config = new LinkedHashMap<>();
        config.put("encoding", "OGG_OPUS");
        config.put("sampleRateHertz", 48000); // Ogg Opus always decodes at 48 kHz
        config.put("audioChannelCount", 1);
        config.put("languageCode", language);
        config.put("model", model);
        config.put("enableAutomaticPunctuation", true);
        if (!phrases.isEmpty()) {
            config.put("speechContexts", List.of(Map.of("phrases", phrases, "boost", 10)));
        }
        Map<String, Object> op = rest.post().uri("/speech:longrunningrecognize?key={k}", apiKey)
                .body(Map.of("config", config, "audio", Map.of("content", Base64.getEncoder().encodeToString(audio))))
                .retrieve().body(Map.class);
        String name = op == null ? null : (String) op.get("name");
        if (name == null) {
            throw new CalendarException("Speech-to-Text didn't start the transcription.");
        }
        long deadline = System.nanoTime() + WAIT.toNanos();
        long pause = 1500;
        while (!Boolean.TRUE.equals(op.get("done"))) {
            if (System.nanoTime() > deadline) {
                throw new CalendarException("Speech-to-Text took too long.");
            }
            try {
                Thread.sleep(pause);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new CalendarException("Interrupted while transcribing.");
            }
            pause = Math.min(5000, pause + 1000);
            op = rest.get().uri("/operations/{n}?key={k}", name, apiKey).retrieve().body(Map.class);
            if (op == null) {
                throw new CalendarException("Speech-to-Text returned an empty answer.");
            }
        }
        if (op.get("error") instanceof Map<?, ?> err) {
            throw new CalendarException("Speech-to-Text couldn't transcribe it: " + err.get("message"));
        }
        Map<String, Object> response = (Map<String, Object>) op.getOrDefault("response", Map.of());
        List<String> parts = new ArrayList<>();
        double weighted = 0;
        int weight = 0;
        for (Object r : (List<Object>) response.getOrDefault("results", List.of())) {
            List<Object> alts = (List<Object>) ((Map<String, Object>) r).getOrDefault("alternatives", List.of());
            if (!alts.isEmpty()) {
                Map<String, Object> best = (Map<String, Object>) alts.get(0);
                Object t = best.get("transcript");
                if (t instanceof String s && !s.isBlank()) {
                    parts.add(s.strip());
                    if (best.get("confidence") instanceof Number c) {
                        weighted += c.doubleValue() * s.length();
                        weight += s.length();
                    }
                }
            }
        }
        // AINT-42: confidence weighted by how much each piece says.
        return new Result(String.join(" ", parts), weight == 0 ? null : weighted / weight);
    }

    private static CalendarException failure(RestClientResponseException e) {
        int status = e.getStatusCode().value();
        log.warn("Speech-to-Text failed with HTTP {}: {}", status, e.getResponseBodyAsString());
        if (status == 403) {
            return new CalendarException("Speech-to-Text refused the API key: check the Cloud Speech-to-Text API is turned on and billing is set up.");
        }
        if (status == 400) {
            return new CalendarException("Speech-to-Text couldn't read this recording.");
        }
        return new CalendarException("Speech-to-Text is unavailable right now.");
    }
}
