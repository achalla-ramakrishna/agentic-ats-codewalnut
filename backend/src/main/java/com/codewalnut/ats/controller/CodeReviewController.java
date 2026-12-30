package com.codewalnut.ats.controller;

import com.codewalnut.ats.dto.CodeReviewDtos.RunRequest;
import com.codewalnut.ats.dto.CodeReviewDtos.Scorecard;
import com.codewalnut.ats.dto.CodeReviewDtos.StartedAll;
import com.codewalnut.ats.dto.CodeReviewDtos.Summary;
import com.codewalnut.ats.dto.CodeReviewDtos.TestsRunRequest;
import com.codewalnut.ats.security.CurrentUserService;
import com.codewalnut.ats.service.CodeReviewSheets;
import com.codewalnut.ats.service.CodeReviewService;
import jakarta.validation.Valid;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** ASMT-58: the AI reads the code handed in for an assignment; its score sheet opens in the browser or is downloaded. */
@RestController
@RequiredArgsConstructor
public class CodeReviewController {

    private final CodeReviewService reviews;
    private final CodeReviewSheets sheets;
    private final CurrentUserService currentUserService;

    @PostMapping("/api/v1/take-homes/{id}/code-review")
    public Summary run(@PathVariable UUID id, @Valid @RequestBody RunRequest request) {
        return reviews.run(currentUserService.require(), id, request.note());
    }

    /** Everyone whose work waits for a review and has no sheet yet. */
    @PostMapping("/api/v1/take-homes/code-reviews")
    public StartedAll runAll() {
        return reviews.runAll(currentUserService.require());
    }

    @GetMapping("/api/v1/take-homes/{id}/score-sheet.pdf")
    public ResponseEntity<byte[]> sheet(@PathVariable UUID id, @RequestParam(defaultValue = "false") boolean download) {
        return file(sheets.ofAssignment(currentUserService.require(), id), download);
    }

    /** ASMT-59: where the review of this assignment stands, with every finished sheet. */
    @GetMapping("/api/v1/take-homes/{id}/scorecard")
    public Scorecard scorecard(@PathVariable UUID id) {
        return reviews.scorecard(currentUserService.require(), id);
    }

    /** ASMT-59: one version of the sheet; this address keeps opening it when the work is reviewed again. */
    @GetMapping("/api/v1/code-reviews/{id}/score-sheet.pdf")
    public ResponseEntity<byte[]> version(@PathVariable UUID id, @RequestParam(defaultValue = "false") boolean download) {
        return file(sheets.ofVersion(currentUserService.require(), id), download);
    }

    @PostMapping("/api/v1/code-reviews/{id}/tests-run")
    public Scorecard testsRun(@PathVariable UUID id, @Valid @RequestBody TestsRunRequest request) {
        return reviews.testsRun(currentUserService.require(), id, request);
    }

    /** INT-46: the same sheet for the people on an interview with this candidate. */
    @GetMapping("/api/v1/interviews/{id}/score-sheet.pdf")
    public ResponseEntity<byte[]> forInterview(@PathVariable UUID id, @RequestParam(defaultValue = "false") boolean download) {
        return file(sheets.ofInterview(currentUserService.require(), id), download);
    }

    private static ResponseEntity<byte[]> file(CodeReviewSheets.Pdf pdf, boolean download) {
        ContentDisposition how = (download ? ContentDisposition.attachment() : ContentDisposition.inline()).filename(pdf.name(), StandardCharsets.UTF_8).build();
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, how.toString())
                .header("X-Content-Type-Options", "nosniff")
                .body(pdf.bytes());
    }
}
