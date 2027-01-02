package com.codewalnut.ats.dto;

import com.codewalnut.ats.domain.Stage;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.util.StringUtils;

/** PIPE-55, PIPE-62…PIPE-64: finding candidates, what is happening with each, and the same as a PDF or for a colleague. */
public final class CandidateSearchDtos {

    private CandidateSearchDtos() {}

    /** ACTIVE: in the process, so not out, on hold or joined. */
    public enum Status {
        ACTIVE("In the process"),
        ON_HOLD("Talent pool"),
        REJECTED("Rejected"),
        ANY("Everyone");

        private final String label;

        Status(String label) {
            this.label = label;
        }

        public String getLabel() {
            return label;
        }

        public boolean has(Stage stage) {
            Stage s = stage.current();
            return switch (this) {
                case ACTIVE -> !stage.isExit() && s != Stage.JOINED;
                case ON_HOLD -> s == Stage.ON_HOLD;
                case REJECTED -> s == Stage.REJECTED;
                case ANY -> true;
            };
        }
    }

    /** Who has to act next. NOBODY: an interview day that is still to come, or nothing left to do. */
    public enum Turn { US, CANDIDATE, NOBODY }

    /** step: CALL … OFFER (INT-56). minScore: of the coding assignment, out of 100. quietDays: nobody was in touch for that many days. */
    public record Search(String q, UUID jobId, String step, Turn waitingOn, Status status, Integer minScore, Integer quietDays) {

        public Search {
            q = StringUtils.hasText(q) ? q.strip() : null;
            step = StringUtils.hasText(step) ? step : null;
            status = status == null ? Status.ACTIVE : status;
        }

        /** These need every candidate's steps, not only those of the page that is shown. */
        public boolean needsSteps() {
            return step != null || waitingOn != null || minScore != null || quietDays != null;
        }
    }

    /**
     * happening: one plain line. waitingOn: in words; turn: the same for the filter. score of scoreOf points: the AI's score of the
     * coding assignment, for those who may see it. lastContact: null when nobody has been in touch yet.
     */
    public record Found(UUID applicationId, String name, String email, String phone, UUID jobId, String jobTitle, String clientName, String stage,
            String step, String happening, String waitingOn, Turn turn, Integer score, Integer scoreOf, Instant lastContact, Instant addedAt,
            Instant lastActivity) {}

    /** others: with a name typed, how many more match it but are left out by the filters. */
    public record CandidateList(List<Found> rows, int total, int page, int pages, int others) {}

    public enum ViewKind { LIST, CANDIDATE, ANSWER }

    /** What is downloaded or shared: the list as searched, one candidate, or an answer of Ask AI (from your own chat, or shared with you). */
    public record View(@NotNull ViewKind kind, Search search, UUID applicationId, UUID conversationId, UUID sharedAnswerId) {}

    public record ShareRequest(@NotNull View view, @NotEmpty @Size(max = 20) List<@NotNull @Email String> to) {}

    public record Colleague(String email, String name) {}

    /** mailConnected: whether your Gmail is connected, as the email goes from it. */
    public record Colleagues(List<Colleague> people, boolean mailConnected) {}

    public record ShareResult(List<String> sent, List<String> notSent) {}

    public record SharedAnswerView(UUID id, String question, String answer, String sharedBy, Instant sharedAt) {}
}
