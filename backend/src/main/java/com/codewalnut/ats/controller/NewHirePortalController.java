package com.codewalnut.ats.controller;

import com.codewalnut.ats.dto.NewHireDtos.AskAnswer;
import com.codewalnut.ats.dto.NewHireDtos.AskRequest;
import com.codewalnut.ats.dto.NewHireDtos.Portal;
import com.codewalnut.ats.dto.NewHireDtos.Reading;
import com.codewalnut.ats.dto.NewHireDtos.SaveAnswersRequest;
import com.codewalnut.ats.dto.NewHireDtos.YourTask;
import com.codewalnut.ats.security.CurrentCandidateService;
import com.codewalnut.ats.service.NewHirePortalService;
import jakarta.validation.Valid;
import java.io.IOException;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** The new hire's own onboarding (ONB-11, ONB-16): signed in with the email on their packet. */
@RestController
@RequestMapping("/api/v1/portal/onboarding")
@RequiredArgsConstructor
public class NewHirePortalController {

    private final NewHirePortalService portal;
    private final CurrentCandidateService currentCandidateService;

    @GetMapping
    public Portal portal() {
        return portal.portal(currentCandidateService.require());
    }

    /** Reads an upload or a message into the task's fields; saves nothing. */
    @PostMapping("/tasks/{taskId}/read")
    public Reading read(@PathVariable UUID taskId, @RequestParam(required = false) MultipartFile file,
            @RequestParam(required = false) String text) throws IOException {
        return portal.read(currentCandidateService.require(), taskId, file, text);
    }

    @PostMapping("/tasks/{taskId}/documents")
    public YourTask upload(@PathVariable UUID taskId, @RequestParam String key, @RequestParam MultipartFile file)
            throws IOException {
        return portal.upload(currentCandidateService.require(), taskId, key, file);
    }

    @PutMapping("/tasks/{taskId}/answers")
    public YourTask answers(@PathVariable UUID taskId, @Valid @RequestBody SaveAnswersRequest request) {
        return portal.saveAnswers(currentCandidateService.require(), taskId, request);
    }

    /** Ticks one item of a checklist (ONB-27). */
    @PutMapping("/tasks/{taskId}/subtasks/{subtaskId}")
    public YourTask tick(@PathVariable UUID taskId, @PathVariable UUID subtaskId,
            @Valid @RequestBody com.codewalnut.ats.dto.OnboardingDtos.TickSubtaskRequest request) {
        return portal.tick(currentCandidateService.require(), taskId, subtaskId, request.done());
    }

    @PostMapping("/tasks/{taskId}/done")
    public YourTask done(@PathVariable UUID taskId) {
        return portal.markDone(currentCandidateService.require(), taskId);
    }

    @PostMapping("/packets/{packetId}/ask")
    public AskAnswer ask(@PathVariable UUID packetId, @Valid @RequestBody AskRequest request) {
        return portal.ask(currentCandidateService.require(), packetId, request);
    }

    // ---- Induction (ONB-29..33)

    @PostMapping("/induction/{sessionId}/quiz")
    public com.codewalnut.ats.dto.InductionDtos.QuizResult quiz(@PathVariable UUID sessionId,
            @Valid @RequestBody com.codewalnut.ats.dto.InductionDtos.TakeQuizRequest request) {
        return portal.takeQuiz(currentCandidateService.require(), sessionId, request.answers());
    }

    @PostMapping("/induction/{sessionId}/exercise")
    public com.codewalnut.ats.dto.InductionDtos.HireSession exercise(@PathVariable UUID sessionId,
            @Valid @RequestBody com.codewalnut.ats.dto.InductionDtos.SubmitExerciseRequest request) {
        return portal.submitExercise(currentCandidateService.require(), sessionId, request);
    }

    @org.springframework.web.bind.annotation.GetMapping("/induction/{sessionId}/materials/{fileId}")
    public org.springframework.http.ResponseEntity<byte[]> material(@PathVariable UUID sessionId,
            @PathVariable UUID fileId, @RequestParam(defaultValue = "false") boolean inline) {
        var f = portal.material(currentCandidateService.require(), sessionId, fileId);
        return DocumentController.file(f.getFileName(), f.getContentType(), f.getData(), inline);
    }
}
