package com.codewalnut.ats.dto;

import com.codewalnut.ats.domain.OfferStatus;
import com.codewalnut.ats.dto.FeedbackDtos.HrFacts;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** OFR-10…OFR-15: offers. Pay is only in {@link OfferView}, which only those allowed to see it can open (OFR-14). */
public final class OfferDtos {

    private OfferDtos() {}

    /** In rupees, per year. */
    private static final long MOST = 1_000_000_000L;

    public record OfferRequest(
            @NotBlank @Size(max = 200) String jobTitle,
            @NotNull @Min(1) @Max(MOST) Long fixedPay,
            @Min(0) @Max(MOST) Long variablePay,
            @Min(0) @Max(MOST) Long joiningBonus,
            @NotNull LocalDate joiningDate,
            @NotNull LocalDate replyBy,
            @Size(max = 2000) String noteForFinance) {}

    /** seen: the submittedAt of the offer on the approver's screen, so nobody approves figures they haven't seen. */
    public record ApproveRequest(@NotNull Instant seen) {}

    public record ReasonRequest(@NotBlank @Size(max = 2000) String reason) {}

    /** email: send it from the sender's Gmail; otherwise it was sent another way, e.g. as a signed letter. */
    public record SendOfferRequest(boolean email) {}

    public record AnswerRequest(boolean accepted, @Size(max = 2000) String note) {}

    /** The HR round was accepted and there is no offer yet. */
    public record OfferToMake(UUID applicationId, String candidateName, String openingTitle, UUID hrInterviewId, HrFacts hr) {}

    /** No pay in lists. waitingOn: HR, Finance, Candidate, or null when nobody has to act. */
    public record OfferRow(UUID id, UUID applicationId, String candidateName, String openingTitle, OfferStatus status, String statusLabel,
            String waitingOn, LocalDate joiningDate, LocalDate replyBy, boolean overdue, boolean canDecide, Instant updatedAt) {}

    public record OfferView(OfferRow offer, String clientName, String jobTitle, long fixedPay, long variablePay, long joiningBonus,
            String noteForFinance, String madeBy, Instant submittedAt, String decidedBy, Instant decidedAt, String decisionNote,
            String sentBy, Instant sentAt, Instant answeredAt, String answerNote,
            /** What HR wrote down in the HR round. */
            HrFacts hr,
            boolean canEdit, boolean canSend, boolean canAnswer, boolean canWithdraw,
            /** You made it, so someone else in Finance approves it. */
            boolean ownOffer,
            String emailSubject, String emailBody,
            /** What happened to the email that goes with the last step; null otherwise. */
            String notice) {}

    public record OfferList(List<OfferToMake> toMake, List<OfferRow> offers, boolean canMake) {}
}
