package com.codewalnut.ats.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Collection;
import java.util.Comparator;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** ASMT-52: a take-home coding assignment sent to one candidate. */
@Entity
@Table(name = "take_home")
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class TakeHome extends CompanyOwned {

    public static final String SENT = "SENT";
    public static final String OPENED = "OPENED";
    public static final String SUBMITTED = "SUBMITTED";
    public static final String REVIEWED = "REVIEWED";
    public static final String CANCELLED = "CANCELLED";

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "application_id", nullable = false)
    private UUID applicationId;

    @Column(nullable = false, length = 64)
    private String token;

    @Column(nullable = false, length = 30)
    private String template;

    @Column(name = "repo_url", nullable = false, length = 500)
    private String repoUrl;

    @Column(nullable = false, length = 100)
    private String revision;

    @Column(name = "effort_hours", nullable = false)
    private int effortHours;

    @Column(name = "due_at", nullable = false)
    private Instant dueAt;

    @Column(name = "reviewer_email", length = 254)
    private String reviewerEmail;

    @Column(name = "reviewer_github", length = 200)
    private String reviewerGithub;

    @Column(nullable = false, length = 20)
    private String status;

    @Column(name = "sent_by", nullable = false, length = 254)
    private String sentBy;

    @Column(name = "sent_at", nullable = false)
    private Instant sentAt;

    @Column(name = "opened_at")
    private Instant openedAt;

    @Column(name = "submitted_at")
    private Instant submittedAt;

    @Column(name = "pr_url", length = 500)
    private String prUrl;

    @Column(name = "candidate_notes", columnDefinition = "TEXT")
    private String candidateNotes;

    @Column(name = "scores_json", columnDefinition = "TEXT")
    private String scoresJson;

    @Column(name = "review_notes", columnDefinition = "TEXT")
    private String reviewNotes;

    /** ASMT-55: the review's written part (TakeHomeDtos.ReviewDetail); reviewNotes is the same in one text. */
    @Column(name = "review_detail_json", columnDefinition = "MEDIUMTEXT")
    private String reviewDetailJson;

    /** ASMT-55: a review its reviewer hasn't finished (TakeHomeDtos.ReviewRequest); nobody else sees it. */
    @Column(name = "review_draft_json", columnDefinition = "MEDIUMTEXT")
    private String reviewDraftJson;

    @Column(length = 20)
    private String verdict;

    @Column(name = "reviewed_by", length = 254)
    private String reviewedBy;

    @Column(name = "reviewed_at")
    private Instant reviewedAt;

    /** ASMT-56: sent outside the app, from someone's own mailbox, and recorded here later. */
    @Column(nullable = false)
    private boolean outside;

    /** Recorded from someone's mailbox, and nothing came back: good to know, but it doesn't hold the candidate at this step. */
    public boolean isUnanswered() {
        return outside && submittedAt == null;
    }

    /** The one that counts for a candidate: work that waits for its review first, then the latest sent. Null: none. */
    public static TakeHome current(Collection<TakeHome> all) {
        return all.stream().filter(h -> !CANCELLED.equals(h.getStatus()) && !h.isUnanswered())
                .max(Comparator.comparing((TakeHome h) -> SUBMITTED.equals(h.getStatus())).thenComparing(TakeHome::getSentAt)).orElse(null);
    }

    /** What the link in prUrl opens: some people sent their repository by email instead of a pull request. */
    public String workLabel() {
        return prUrl == null || prUrl.matches(".*/pull/\\d+/?") ? "Pull request" : "Repository";
    }

    /** The reviewer's decision in the same words interviewers use; null while there is none. */
    public String verdictLabel() {
        return verdict == null ? null : switch (verdict) {
            case "HIRE" -> "Accepted";
            case "MAYBE" -> "Maybe";
            default -> "Rejected";
        };
    }
}
