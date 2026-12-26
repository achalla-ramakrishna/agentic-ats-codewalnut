package com.codewalnut.ats.dto;

import com.codewalnut.ats.dto.OnboardingDtos.AnswerView;
import com.codewalnut.ats.dto.OnboardingDtos.AskView;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** The new hire's own portal (ONB-11): their welcome page, their tasks, and answers to their questions. */
public final class NewHireDtos {

    private NewHireDtos() {}

    public record Contact(String name, String email) {}

    /**
     * movedTo (ONB-37): when this email no longer opens the portal, the company email(s) to sign in with instead.
     * newAddress (ONB-48): the onboarding is in Onboarding Grove now; open it there.
     */
    public record Portal(List<Welcome> packets, List<String> movedTo, String newAddress) {}

    /** One joining: what is left for the new hire, and how the team is getting ready for them. */
    public record Welcome(UUID packetId, String companyName, String firstName, String jobTitle, String clientName,
            LocalDate joiningDate, Integer daysToJoin, int percentComplete, boolean completed, Contact contact,
            UUID nextTaskId, List<YourTask> yourTasks, List<TeamTask> teamTasks, List<String> suggestedQuestions,
            com.codewalnut.ats.dto.InductionDtos.HireInduction induction) {}

    public record YourTask(UUID id, String title, String description, String categoryLabel, LocalDate dueDate,
            boolean overdue, boolean done, List<AskView> asks, List<AnswerView> answers, String whoSees,
            boolean beingChecked, String sentBackReason, String step,
            List<com.codewalnut.ats.dto.OnboardingDtos.SubtaskView> subtasks) {}

    /** A staff task, shown so the new hire knows what is being prepared; no notes. */
    public record TeamTask(String title, String categoryLabel, String owner, boolean done, String statusLabel,
            LocalDate dueDate) {}

    // ---- Reading a document or a message (nothing is saved until the new hire confirms)

    public record Proposed(String key, String label, String value) {}

    /**
     * What the AI read. documentKey is the document ask the upload looks like (null if none or unsure);
     * ai false when it was read without the AI (only simple patterns).
     */
    public record Reading(List<Proposed> values, String documentKey, String note, boolean ai) {}

    public record SaveAnswersRequest(@NotNull Map<String, @Size(max = 2000) String> values) {}

    // ---- Questions (ONB-16)

    public record Turn(boolean fromNewHire, @Size(max = 4000) String text) {}

    public record AskRequest(
            @NotBlank @Size(max = 1000) String question,
            @Size(max = 12) List<@Valid Turn> history) {}

    public record Source(String id, String title) {}

    /** confident false: the answer isn't in the handbook or the packet; handOff says who to ask. */
    public record AskAnswer(String answer, List<Source> sources, boolean confident, Contact handOff, boolean ai) {}
}
