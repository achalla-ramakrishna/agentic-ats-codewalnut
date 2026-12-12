package com.codewalnut.ats.controller;

import com.codewalnut.ats.client.CalendarException;
import com.codewalnut.ats.client.CalendarNotConnectedException;
import com.codewalnut.ats.security.UnauthenticatedException;
import com.codewalnut.ats.service.ConflictException;
import com.codewalnut.ats.service.NotFoundException;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(UnauthenticatedException.class)
    public ResponseEntity<Map<String, String>> handleUnauthenticated(UnauthenticatedException ex) {
        return error(HttpStatus.UNAUTHORIZED, ex.getMessage());
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<Map<String, String>> handleForbidden(AccessDeniedException ex) {
        return error(HttpStatus.FORBIDDEN, ex.getMessage());
    }

    @ExceptionHandler(NotFoundException.class)
    public ResponseEntity<Map<String, String>> handleNotFound(NotFoundException ex) {
        return error(HttpStatus.NOT_FOUND, ex.getMessage());
    }

    /** Another company's record (ADR-0034): the same answer as a record that doesn't exist. */
    @ExceptionHandler(com.codewalnut.ats.security.OtherCompanyException.class)
    public ResponseEntity<Map<String, String>> handleOtherCompany(com.codewalnut.ats.security.OtherCompanyException ex) {
        return error(HttpStatus.NOT_FOUND, "Not found");
    }

    @ExceptionHandler(ConflictException.class)
    public ResponseEntity<Map<String, String>> handleConflict(ConflictException ex) {
        return error(HttpStatus.CONFLICT, ex.getMessage());
    }

    /** 428: the SPA offers "Connect Google Calendar". */
    @ExceptionHandler(CalendarNotConnectedException.class)
    public ResponseEntity<Map<String, String>> handleCalendarNotConnected(CalendarNotConnectedException ex) {
        return error(HttpStatus.PRECONDITION_REQUIRED, ex.getMessage());
    }

    @ExceptionHandler(com.codewalnut.ats.client.CodeRunner.UnavailableException.class)
    public ResponseEntity<Map<String, String>> handleRunnerDown(com.codewalnut.ats.client.CodeRunner.UnavailableException ex) {
        return error(HttpStatus.SERVICE_UNAVAILABLE, "The code runner is busy or unreachable right now. Try again in a minute.");
    }

    @ExceptionHandler(CalendarException.class)
    public ResponseEntity<Map<String, String>> handleCalendar(CalendarException ex) {
        return error(HttpStatus.BAD_GATEWAY, ex.getMessage());
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, String>> handleBadRequest(IllegalArgumentException ex) {
        return error(HttpStatus.BAD_REQUEST, ex.getMessage());
    }

    @ExceptionHandler(com.codewalnut.ats.service.VideoStorage.StorageUnavailableException.class)
    public ResponseEntity<Map<String, String>> handleStorage(com.codewalnut.ats.service.VideoStorage.StorageUnavailableException ex) {
        return error(HttpStatus.SERVICE_UNAVAILABLE, ex.getMessage());
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<Map<String, String>> handleTooLarge(MaxUploadSizeExceededException ex) {
        return error(HttpStatus.BAD_REQUEST, "file: the file is too large");
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<Map<String, String>> handleUnreadable(HttpMessageNotReadableException ex) {
        return error(HttpStatus.BAD_REQUEST, "Malformed request body");
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String, String>> handleValidation(MethodArgumentNotValidException ex) {
        String message = ex.getBindingResult().getFieldErrors().stream()
                .map(err -> err.getField() + ": " + err.getDefaultMessage())
                .reduce((a, b) -> a + "; " + b)
                .orElse("Validation failed");
        return error(HttpStatus.BAD_REQUEST, message);
    }

    private static ResponseEntity<Map<String, String>> error(HttpStatus status, String message) {
        return ResponseEntity.status(status).body(Map.of("error", message));
    }
}
