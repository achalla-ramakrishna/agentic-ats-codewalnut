package com.codewalnut.ats.controller;

import com.codewalnut.ats.dto.CandidateSearchDtos.CandidateList;
import com.codewalnut.ats.dto.CandidateSearchDtos.Colleagues;
import com.codewalnut.ats.dto.CandidateSearchDtos.Search;
import com.codewalnut.ats.dto.CandidateSearchDtos.ShareRequest;
import com.codewalnut.ats.dto.CandidateSearchDtos.ShareResult;
import com.codewalnut.ats.dto.CandidateSearchDtos.SharedAnswerView;
import com.codewalnut.ats.dto.CandidateSearchDtos.Status;
import com.codewalnut.ats.dto.CandidateSearchDtos.Turn;
import com.codewalnut.ats.dto.CandidateSearchDtos.View;
import com.codewalnut.ats.security.CurrentUserService;
import com.codewalnut.ats.service.CandidateSearchService;
import com.codewalnut.ats.service.CandidateShareService;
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
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

/** PIPE-55, PIPE-62…PIPE-64: the Candidates page. */
@RestController
@RequiredArgsConstructor
public class CandidateSearchController {

    private final CandidateSearchService search;
    private final CandidateShareService sharing;
    private final CurrentUserService currentUserService;

    private static String base() {
        return ServletUriComponentsBuilder.fromCurrentContextPath().path("/").toUriString();
    }

    /** page: from 0. */
    @GetMapping("/api/v1/candidates")
    public CandidateList candidates(@RequestParam(required = false) String q, @RequestParam(required = false) UUID jobId, @RequestParam(required = false) String step,
            @RequestParam(required = false) Turn waitingOn, @RequestParam(required = false) Status status, @RequestParam(required = false) Integer minScore,
            @RequestParam(required = false) Integer quietDays, @RequestParam(defaultValue = "0") int page) {
        return search.find(currentUserService.require(), new Search(q, jobId, step, waitingOn, status, minScore, quietDays), page);
    }

    @PostMapping("/api/v1/candidates/pdf")
    public ResponseEntity<byte[]> pdf(@Valid @RequestBody View view) {
        CandidateShareService.Sheet sheet = sharing.download(currentUserService.require(), view, base());
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(sheet.fileName(), StandardCharsets.UTF_8).build().toString())
                .header("X-Content-Type-Options", "nosniff")
                .body(sheet.bytes());
    }

    @GetMapping("/api/v1/candidates/colleagues")
    public Colleagues colleagues() {
        return sharing.colleagues(currentUserService.require());
    }

    @PostMapping("/api/v1/candidates/share")
    public ShareResult share(@Valid @RequestBody ShareRequest request) {
        return sharing.share(currentUserService.require(), request, base());
    }

    @GetMapping("/api/v1/shared-answers/{id}")
    public SharedAnswerView sharedAnswer(@PathVariable UUID id) {
        return sharing.shared(currentUserService.require(), id);
    }
}
