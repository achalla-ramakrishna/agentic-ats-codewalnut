package com.codewalnut.ats.controller;

import com.codewalnut.ats.dto.PacketMoveDtos.CollectRequest;
import com.codewalnut.ats.dto.PacketMoveDtos.FinishRequest;
import com.codewalnut.ats.dto.PacketMoveDtos.MoveCode;
import com.codewalnut.ats.dto.PacketMoveDtos.MovedTasks;
import com.codewalnut.ats.dto.PacketMoveDtos.PacketFile;
import com.codewalnut.ats.security.CurrentUserService;
import com.codewalnut.ats.service.PacketMoveService;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * ONB-48: moving packets to Onboarding Grove. Under {@code /public} the other app calls with the one-time code, without a
 * sign-in; the code is what gives access (see SecurityConfig).
 */
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class PacketMoveController {

    private final PacketMoveService moves;
    private final CurrentUserService currentUserService;

    @PostMapping("/onboarding/packets/{id}/move")
    public ResponseEntity<MoveCode> start(@PathVariable UUID id) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(moves.start(currentUserService.require(), id));
    }

    @DeleteMapping("/onboarding/packets/{id}/move")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void reopen(@PathVariable UUID id) {
        moves.reopen(currentUserService.require(), id);
    }

    @GetMapping("/onboarding/moved-tasks")
    public MovedTasks movedTasks() {
        return moves.movedTasks(currentUserService.require());
    }

    @PostMapping("/public/packet-moves/collect")
    public ResponseEntity<PacketFile> collect(@Valid @RequestBody CollectRequest request) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(moves.collect(request.code()));
    }

    @PostMapping("/public/packet-moves/finish")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void finish(@Valid @RequestBody FinishRequest request) {
        moves.finish(request);
    }
}
