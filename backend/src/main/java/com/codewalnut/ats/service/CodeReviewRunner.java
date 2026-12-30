package com.codewalnut.ats.service;

import com.codewalnut.ats.client.CalendarException;
import com.codewalnut.ats.client.CodeReviewer;
import com.codewalnut.ats.client.SubmittedCode;
import com.codewalnut.ats.client.SubmittedCode.CodeFile;
import com.codewalnut.ats.client.SubmittedCode.Submission;
import com.codewalnut.ats.domain.CodeReview;
import com.codewalnut.ats.security.CompanyScope;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/** ASMT-58: reads the code and asks the AI, two at a time; one review takes some minutes. What a restart interrupted starts again. */
@Slf4j
@Service
public class CodeReviewRunner {

    private record Starter(List<CodeFile> files, Instant read) {}

    private final CodeReviewService reviews;
    private final SubmittedCode code;
    private final CodeReviewer reviewer;
    private final CompanyScope companyScope;
    private final ExecutorService executor;
    /** Our own repositories hardly change: read again after an hour. */
    private final Map<String, Starter> starters = new ConcurrentHashMap<>();

    public CodeReviewRunner(CodeReviewService reviews, SubmittedCode code, CodeReviewer reviewer, CompanyScope companyScope,
            @Value("${ats.code-review.async:true}") boolean async) {
        this.reviews = reviews;
        this.code = code;
        this.reviewer = reviewer;
        this.companyScope = companyScope;
        this.executor = async ? Executors.newFixedThreadPool(2, r -> {
            Thread t = new Thread(r, "code-reviewer");
            t.setDaemon(true);
            return t;
        }) : null;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onRequested(CodeReviewRequested event) {
        submit(event.reviewId());
    }

    @EventListener(ApplicationReadyEvent.class)
    public void resume() {
        if (executor != null) {
            reviews.unfinished().forEach(this::submit);
        }
    }

    private void submit(UUID reviewId) {
        Runnable work = () -> companyScope.runAsOwnerOf(CodeReview.class, reviewId, () -> review(reviewId));
        if (executor == null) {
            work.run();
        } else {
            executor.submit(work);
        }
    }

    /** Never throws. */
    void review(UUID reviewId) {
        try {
            CodeReviewService.Job job = reviews.job(reviewId);
            if (job == null) {
                return;
            }
            List<CodeFile> starter = starter(job.starterUrl(), job.revision());
            Submission submission = code.read(job.workUrl(), starter);
            CodeReviewer.Work work = new CodeReviewer.Work(job.template(), job.note(), job.hours(), starter, submission);
            CodeReviewer.Result result = reviewer.review(work);
            reviews.finished(reviewId, job, submission, result, check(reviewId, work, result.sheet()));
        } catch (SubmittedCode.NotReadable | CalendarException e) {
            log.info("Code review {} didn't finish: {}", reviewId, e.getMessage());
            reviews.failed(reviewId, e.getMessage(), e instanceof SubmittedCode.NoAccess);
        } catch (RuntimeException e) {
            log.error("Code review {} failed", reviewId, e);
            reviews.failed(reviewId, "Something went wrong while reviewing this code. Try again.", false);
        }
    }

    /** ASMT-59: the independent check. Null when it couldn't be done: the sheet is still worth having, and says so. */
    private CodeReviewer.Checked check(UUID reviewId, CodeReviewer.Work work, CodeReviewer.Sheet sheet) {
        try {
            return reviewer.check(work, sheet);
        } catch (CalendarException e) {
            log.info("Code review {} wasn't checked: {}", reviewId, e.getMessage());
            return null;
        } catch (RuntimeException e) {
            log.error("The check of code review {} failed", reviewId, e);
            return null;
        }
    }

    private List<CodeFile> starter(String repoUrl, String revision) {
        return starters.compute(repoUrl + " " + revision, (key, had) -> had != null && had.read().isAfter(Instant.now().minusSeconds(3600)) ? had
                : new Starter(code.starter(repoUrl, revision), Instant.now())).files();
    }
}
