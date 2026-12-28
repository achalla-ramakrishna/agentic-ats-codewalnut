package com.codewalnut.ats.service;

import com.codewalnut.ats.domain.AppUser;
import com.codewalnut.ats.domain.Application;
import com.codewalnut.ats.domain.AuditAction;
import com.codewalnut.ats.domain.TakeHome;
import com.codewalnut.ats.repository.ApplicationRepository;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** ASMT-58: a finished score sheet as a file, for whoever may see this candidate's coding work. Opening one is audited. */
@Service
@RequiredArgsConstructor
public class CodeReviewSheets {

    public record Pdf(String name, byte[] bytes) {}

    private final CodeReviewService reviews;
    private final InterviewPackService packs;
    private final ApplicationRepository applicationRepository;
    private final ScoreSheetRenderer renderer;
    private final AuditService auditService;

    @Transactional(readOnly = true)
    public Pdf ofAssignment(AppUser actor, UUID takeHomeId) {
        return pdf(actor, reviews.sheet(actor, takeHomeId));
    }

    @Transactional(readOnly = true)
    public Pdf ofVersion(AppUser actor, UUID reviewId) {
        return pdf(actor, reviews.version(actor, reviewId));
    }

    @Transactional(readOnly = true)
    public Pdf ofInterview(AppUser actor, UUID interviewId) {
        return pdf(actor, reviews.finished(packs.codingWork(actor, interviewId)));
    }

    /** INT-57: to go with an email to the interviewers; the sending itself is audited. The caller knows that the sheet is finished. */
    Pdf toSend(TakeHome work) {
        return draw(reviews.finished(work));
    }

    private Pdf pdf(AppUser actor, CodeReviewService.Finished f) {
        auditService.record(actor, AuditAction.DOCUMENT_DOWNLOADED, "Application", f.takeHome().getApplicationId(), Map.of("kind", "SCORE_SHEET", "takeHomeId", f.takeHome().getId(),
                "version", f.version()));
        return draw(f);
    }

    private Pdf draw(CodeReviewService.Finished f) {
        Application a = applicationRepository.findById(f.takeHome().getApplicationId()).orElseThrow(() -> new NotFoundException("Candidate not found"));
        String name = a.getCandidate().getName();
        return new Pdf("CodeWalnut_" + name.strip().replaceAll("[^\\p{L}\\p{N}]+", "_") + "_" + f.sheet().assignment().split(":")[0] + "_Scorecard"
                + (f.version() > 1 ? "_v" + f.version() : "") + ".pdf",
                renderer.pdf(f.sheet(), new ScoreSheetRenderer.About(name, a.getJob().getTitle(), f.at(), f.version(), f.testsRun())));
    }
}
