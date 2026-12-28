package com.codewalnut.ats.config;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.codewalnut.ats.client.AssessmentDrafter;
import com.codewalnut.ats.client.ClaudeAssessmentDrafter;
import com.codewalnut.ats.client.ClaudeProfileRanker;
import com.codewalnut.ats.client.ClaudeResumeAnalyzer;
import com.codewalnut.ats.client.ClaudeResumeWriter;
import com.codewalnut.ats.client.DisabledResumeWriter;
import com.codewalnut.ats.client.PlainResumeWriter;
import com.codewalnut.ats.client.ResumeWriter;
import com.codewalnut.ats.client.DisabledAssessmentDrafter;
import com.codewalnut.ats.client.SampleAssessmentDrafter;
import com.codewalnut.ats.client.DisabledProfileRanker;
import com.codewalnut.ats.client.DisabledResumeAnalyzer;
import com.codewalnut.ats.client.KeywordResumeAnalyzer;
import com.codewalnut.ats.client.ProfileRanker;
import com.codewalnut.ats.client.ResumeAnalyzer;
import java.util.Optional;
import com.codewalnut.ats.client.AssistantClient;
import com.codewalnut.ats.client.CalendarClient;
import com.codewalnut.ats.client.AskClient;
import com.codewalnut.ats.client.ClaudeAskClient;
import com.codewalnut.ats.client.ClaudeAssistantClient;
import com.codewalnut.ats.client.DisabledAskClient;
import com.codewalnut.ats.client.RuleBasedAskClient;
import com.codewalnut.ats.client.DisabledAssistantClient;
import com.codewalnut.ats.client.RuleBasedAssistantClient;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import com.codewalnut.ats.client.FakeCalendarClient;
import com.codewalnut.ats.client.FakeMailClient;
import com.codewalnut.ats.client.GmailClient;
import com.codewalnut.ats.client.GoogleAccess;
import com.codewalnut.ats.client.GoogleCalendarClient;
import com.codewalnut.ats.client.MailClient;
import com.codewalnut.ats.client.FakeWhatsAppClient;
import com.codewalnut.ats.client.WhatsAppClient;
import com.codewalnut.ats.client.WhatsAppCloudClient;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizedClientRepository;
import org.springframework.web.client.RestClient;
import com.codewalnut.ats.client.CodeRunner;
import com.codewalnut.ats.client.DisabledCodeRunner;
import com.codewalnut.ats.client.FakeCodeRunner;
import com.codewalnut.ats.client.Judge0CodeRunner;
import org.springframework.core.env.Environment;

/**
 * Real Google Calendar, Gmail, WhatsApp and Claude in production; fakes in dev and demo so nothing is
 * ever sent from them.
 */
@Configuration
public class IntegrationsConfig {

    @Bean
    @Profile({"dev", "demo"})
    public FakeCalendarClient fakeCalendarClient() {
        return new FakeCalendarClient();
    }

    @Bean
    @Profile({"dev", "demo"})
    public FakeMailClient fakeMailClient() {
        return new FakeMailClient();
    }

    @Bean
    @Profile("!dev & !demo")
    public GoogleAccess googleAccess(ObjectProvider<ClientRegistrationRepository> registrations,
            OAuth2AuthorizedClientRepository authorizedClients) {
        return new GoogleAccess(registrations.getIfAvailable(), authorizedClients);
    }

    @Bean
    @Profile("!dev & !demo")
    public CalendarClient googleCalendarClient(GoogleAccess google, RestClient.Builder restClientBuilder) {
        return new GoogleCalendarClient(google, restClientBuilder.clone().baseUrl(GoogleCalendarClient.BASE_URL).build());
    }

    @Bean
    @Profile({"dev", "demo"})
    public com.codewalnut.ats.client.FakeSpeechToText fakeSpeechToText() {
        return new com.codewalnut.ats.client.FakeSpeechToText();
    }

    /** AINT-41: Google Speech-to-Text when GOOGLE_SPEECH_API_KEY is set; otherwise the browser's transcript stays. */
    @Bean
    @Profile("!dev & !demo")
    public com.codewalnut.ats.client.SpeechToText speechToText(RestClient.Builder restClientBuilder,
            @org.springframework.beans.factory.annotation.Value("${ats.speech.google-api-key:}") String key,
            @org.springframework.beans.factory.annotation.Value("${ats.speech.language:en-IN}") String language,
            @org.springframework.beans.factory.annotation.Value("${ats.speech.model:latest_long}") String model) {
        if (key == null || key.isBlank()) {
            return com.codewalnut.ats.client.SpeechToText.NONE;
        }
        return new com.codewalnut.ats.client.GoogleSpeechClient(
                restClientBuilder.clone().baseUrl(com.codewalnut.ats.client.GoogleSpeechClient.BASE_URL).build(), key.strip(), language, model);
    }

    @Bean
    @Profile({"dev", "demo"})
    public com.codewalnut.ats.client.FakeMailReader fakeMailReader() {
        return new com.codewalnut.ats.client.FakeMailReader();
    }

    /** PIPE-50: reads the Autopilot account's inbox. */
    @Bean
    @Profile("!dev & !demo")
    public com.codewalnut.ats.client.MailReader gmailReader(GoogleAccess google, RestClient.Builder restClientBuilder) {
        return new com.codewalnut.ats.client.GmailReader(google, restClientBuilder.clone().baseUrl(GmailClient.BASE_URL).build());
    }

    @Bean
    @Profile({"dev", "demo"})
    public com.codewalnut.ats.client.FakeMeetRecords fakeMeetRecords() {
        return new com.codewalnut.ats.client.FakeMeetRecords();
    }

    /** INT-55: who joined the connected account's Google Meet calls. */
    @Bean
    @Profile("!dev & !demo")
    public com.codewalnut.ats.client.MeetRecords googleMeetRecords(GoogleAccess google, RestClient.Builder restClientBuilder) {
        return new com.codewalnut.ats.client.GoogleMeetRecords(google,
                restClientBuilder.clone().baseUrl(com.codewalnut.ats.client.GoogleMeetRecords.BASE_URL).build());
    }

    @Bean
    @Profile("!dev & !demo")
    public MailClient gmailClient(GoogleAccess google, RestClient.Builder restClientBuilder) {
        return new GmailClient(google, restClientBuilder.clone().baseUrl(GmailClient.BASE_URL).build());
    }

    @Bean
    @Profile({"dev", "demo"})
    public FakeWhatsAppClient fakeWhatsAppClient() {
        return new FakeWhatsAppClient();
    }

    @Bean
    @Profile("!dev & !demo")
    public WhatsAppClient whatsAppClient(WhatsAppProperties properties, RestClient.Builder restClientBuilder) {
        return new WhatsAppCloudClient(properties, restClientBuilder.clone().baseUrl(WhatsAppCloudClient.BASE_URL).build());
    }

    @Bean
    @Profile({"dev", "demo"})
    public AssistantClient ruleBasedAssistantClient() {
        return new RuleBasedAssistantClient();
    }

    @Bean
    @Profile({"dev", "demo"})
    public ResumeWriter plainResumeWriter() {
        return new PlainResumeWriter();
    }

    /** Claude writes CodeWalnut résumés when ANTHROPIC_API_KEY is set; otherwise they're made by hand. */
    @Bean
    @Profile("!dev & !demo")
    public ResumeWriter resumeWriter(@Value("${ANTHROPIC_API_KEY:}") String apiKey,
            @Value("${ats.assistant.model:${CLAUDE_MODEL:claude-haiku-5-5}}") String model) {
        return anthropic(apiKey).<ResumeWriter>map(c -> new ClaudeResumeWriter(c, model))
                .orElseGet(DisabledResumeWriter::new);
    }

    @Bean
    @Profile({"dev", "demo"})
    public AssessmentDrafter sampleAssessmentDrafter() {
        return new SampleAssessmentDrafter();
    }

    /** Claude drafts test questions when ANTHROPIC_API_KEY is set; otherwise they're written by hand. */
    @Bean
    @Profile("!dev & !demo")
    public AssessmentDrafter assessmentDrafter(@Value("${ANTHROPIC_API_KEY:}") String apiKey,
            @Value("${ats.assistant.model:${CLAUDE_MODEL:claude-haiku-5-5}}") String model) {
        return anthropic(apiKey).<AssessmentDrafter>map(c -> new ClaudeAssessmentDrafter(c, model))
                .orElseGet(DisabledAssessmentDrafter::new);
    }

    @Bean
    @Profile({"dev", "demo"})
    public ResumeAnalyzer keywordResumeAnalyzer() {
        return new KeywordResumeAnalyzer();
    }

    @Bean
    @Profile({"dev", "demo"})
    public AskClient ruleBasedAskClient(ObjectMapper objectMapper) {
        return new RuleBasedAskClient(objectMapper);
    }

    /** Ask ATS on Claude when ANTHROPIC_API_KEY is set; otherwise it is off. */
    @Bean
    @Profile("!dev & !demo")
    public AskClient askClient(@Value("${ANTHROPIC_API_KEY:}") String apiKey,
            @Value("${ats.ai.models.ask}") String model) {
        return anthropic(apiKey).<AskClient>map(c -> new ClaudeAskClient(c, model))
                .orElseGet(DisabledAskClient::new);
    }

    /** Claude when ANTHROPIC_API_KEY is set; otherwise the assistant is off. */
    @Bean
    @Profile("!dev & !demo")
    public AssistantClient assistantClient(@Value("${ANTHROPIC_API_KEY:}") String apiKey,
            @Value("${ats.ai.models.ask}") String model) {
        return anthropic(apiKey).<AssistantClient>map(c -> new ClaudeAssistantClient(c, model))
                .orElseGet(DisabledAssistantClient::new);
    }

    /** Claude reads résumés when ANTHROPIC_API_KEY is set; otherwise résumé reading is off. */
    @Bean
    @Profile("!dev & !demo")
    public ResumeAnalyzer resumeAnalyzer(@Value("${ANTHROPIC_API_KEY:}") String apiKey,
            @Value("${ats.ai.models.resumes}") String model) {
        return anthropic(apiKey).<ResumeAnalyzer>map(c -> new ClaudeResumeAnalyzer(c, model))
                .orElseGet(DisabledResumeAnalyzer::new);
    }

    /** Job-portal profiles (Naukri) are ranked by Claude when ANTHROPIC_API_KEY is set; otherwise by rules. */
    @Bean
    public ProfileRanker profileRanker(@Value("${ANTHROPIC_API_KEY:}") String apiKey,
            @Value("${ats.ai.models.ranking}") String model, Environment environment) {
        if (environment.acceptsProfiles(org.springframework.core.env.Profiles.of("dev", "demo"))) {
            return new DisabledProfileRanker();
        }
        return anthropic(apiKey).<ProfileRanker>map(c -> new ClaudeProfileRanker(c, model))
                .orElseGet(DisabledProfileRanker::new);
    }

    /** The new-hire helper (ADR-0037): Claude when ANTHROPIC_API_KEY is set; otherwise simple patterns and article search. */
    @Bean
    public com.codewalnut.ats.client.NewHireAssistant newHireAssistant(@Value("${ANTHROPIC_API_KEY:}") String apiKey,
            @Value("${ats.ai.models.new-hire}") String model, Environment environment) {
        if (environment.acceptsProfiles(org.springframework.core.env.Profiles.of("dev", "demo"))) {
            return new com.codewalnut.ats.client.BuiltInNewHireAssistant();
        }
        return anthropic(apiKey).<com.codewalnut.ats.client.NewHireAssistant>map(
                        c -> new com.codewalnut.ats.client.ClaudeNewHireAssistant(c, model))
                .orElseGet(com.codewalnut.ats.client.BuiltInNewHireAssistant::new);
    }

    /** Onboarding work (ADR-0040): Claude checks finished tasks and drafts tasks; otherwise simple word matching. */
    @Bean
    public com.codewalnut.ats.client.OnboardingWorkAssistant onboardingWorkAssistant(
            @Value("${ANTHROPIC_API_KEY:}") String apiKey, @Value("${ats.ai.models.new-hire}") String model,
            Environment environment) {
        if (environment.acceptsProfiles(org.springframework.core.env.Profiles.of("dev", "demo"))) {
            return new com.codewalnut.ats.client.BuiltInOnboardingWorkAssistant();
        }
        return anthropic(apiKey).<com.codewalnut.ats.client.OnboardingWorkAssistant>map(
                        c -> new com.codewalnut.ats.client.ClaudeOnboardingWorkAssistant(c, model))
                .orElseGet(com.codewalnut.ats.client.BuiltInOnboardingWorkAssistant::new);
    }

    /** The AI interview agent (ADR-0030): Claude when ANTHROPIC_API_KEY is set; otherwise the built-in question set and basic review. */
    @Bean
    public com.codewalnut.ats.client.InterviewAgent interviewAgent(@Value("${ANTHROPIC_API_KEY:}") String apiKey,
            @Value("${ats.assistant.model:${CLAUDE_MODEL:claude-haiku-5-5}}") String model,
            @Value("${ats.ai.models.read-check}") String readCheckModel,
            @Value("${ats.ai.models.call}") String callModel, Environment environment) {
        if (environment.acceptsProfiles(org.springframework.core.env.Profiles.of("dev", "demo"))) {
            return new com.codewalnut.ats.client.BuiltInInterviewAgent();
        }
        return anthropic(apiKey).<com.codewalnut.ats.client.InterviewAgent>map(
                        c -> new com.codewalnut.ats.client.ClaudeInterviewAgent(c, model, readCheckModel, callModel))
                .orElseGet(com.codewalnut.ats.client.BuiltInInterviewAgent::new);
    }

    /** ASMT-58: made-up code in dev and demo, so nothing is fetched there. */
    @Bean
    public com.codewalnut.ats.client.SubmittedCode submittedCode(RestClient.Builder restClientBuilder, @Value("${ats.code-review.github-token:}") String token,
            Environment environment) {
        if (environment.acceptsProfiles(org.springframework.core.env.Profiles.of("dev", "demo"))) {
            return new com.codewalnut.ats.client.FakeSubmittedCode();
        }
        RestClient.Builder http = restClientBuilder.clone().defaultHeader("User-Agent", "code-review");
        RestClient.Builder api = http.clone().baseUrl("https://api.github.com").defaultHeader("Accept", "application/vnd.github+json");
        if (!token.isBlank()) {
            api.defaultHeader("Authorization", "Bearer " + token.strip());
        }
        return new com.codewalnut.ats.client.GitHubCode(http.clone().baseUrl("https://github.com").build(), http.clone().baseUrl("https://codeload.github.com").build(),
                api.build());
    }

    /** ASMT-58 (ADR-0054): Claude reads the code when ANTHROPIC_API_KEY is set; otherwise only people review it. */
    @Bean
    public com.codewalnut.ats.client.CodeReviewer codeReviewer(@Value("${ANTHROPIC_API_KEY:}") String apiKey, @Value("${ats.ai.models.code-review}") String model,
            Environment environment) {
        if (environment.acceptsProfiles(org.springframework.core.env.Profiles.of("dev", "demo"))) {
            return new com.codewalnut.ats.client.BuiltInCodeReviewer();
        }
        // A review of a whole repository takes minutes.
        return anthropic(apiKey, Duration.ofMinutes(20)).<com.codewalnut.ats.client.CodeReviewer>map(c -> new com.codewalnut.ats.client.ClaudeCodeReviewer(c, model))
                .orElseGet(com.codewalnut.ats.client.DisabledCodeReviewer::new);
    }

    private static Optional<AnthropicClient> anthropic(String apiKey) {
        return anthropic(apiKey, Duration.ofSeconds(120));
    }

    private static Optional<AnthropicClient> anthropic(String apiKey, Duration timeout) {
        if (apiKey == null || apiKey.isBlank()) {
            return Optional.empty();
        }
        return Optional.of(AnthropicOkHttpClient.builder()
                .apiKey(apiKey.trim())
                .timeout(timeout)
                .maxRetries(2)
                .build());
    }

    /**
     * The coding-test sandbox (ADR-0016): a self-hosted Judge0 at ATS_CODE_RUNNER_URL. Unset means
     * coding questions can be written but not run. "fake" (dev profile only; ignored otherwise) is for automated tests.
     */
    @Bean
    public CodeRunner codeRunner(@Value("${ats.coding.runner-url:}") String url, @Value("${ats.coding.runner-token:}") String token,
            @Value("${ats.coding.language-ids.java:62}") int javaId, @Value("${ats.coding.language-ids.python:71}") int pythonId,
            @Value("${ats.coding.language-ids.javascript:63}") int javascriptId, @Value("${ats.coding.language-ids.cpp:54}") int cppId,
            Environment environment, RestClient.Builder restClientBuilder) {
        if (url == null || url.isBlank()) {
            return new DisabledCodeRunner();
        }
        if (url.equals("fake")) {
            // The fake never runs outside the dev profile; anywhere else it means "not set up".
            return environment.matchesProfiles("dev") ? new FakeCodeRunner() : new DisabledCodeRunner();
        }
        RestClient.Builder http = restClientBuilder.clone().baseUrl(url.replaceAll("/+$", ""));
        if (token != null && !token.isBlank()) {
            http.defaultHeader("X-Auth-Token", token);
        }
        return new Judge0CodeRunner(http.build(), java.util.Map.of("java", javaId, "python", pythonId, "javascript", javascriptId, "cpp", cppId));
    }
}
