package com.codewalnut.ats.dto;

import com.codewalnut.ats.domain.OnboardingApprovalLevel;
import com.codewalnut.ats.domain.OnboardingCategory;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** ONB-48: what one packet takes along to Onboarding Grove. Never logged: it holds the new hire's details. */
public final class PacketMoveDtos {

    private PacketMoveDtos() {}

    /** Given once to the admin who asked for it. link: opens the packet in Onboarding Grove, null when its address isn't known. */
    public record MoveCode(String code, Instant expiresAt, String link) {}

    public record CollectRequest(@NotBlank @Size(max = 100) String code) {}

    /**
     * appUrl: the address of the app the packet now lives in. fingerprint: of the packet that arrived, so that a
     * change made here in the meantime isn't lost.
     */
    public record FinishRequest(@NotBlank @Size(max = 100) String code, @NotBlank @Size(max = 200) String appUrl,
            @NotBlank @Size(max = 64) String fingerprint) {}

    /** packet, tasks and sessions are the stored records with their field names; ids stay the same. */
    public record PacketFile(int version, String fingerprint, JsonNode packet, List<JsonNode> tasks,
            List<JsonNode> sessions, List<StoredFile> documents, List<StoredFile> files, List<Person> people,
            List<TaskType> types) {}

    /** kind: only for the new hire's own documents. */
    public record StoredFile(UUID id, String kind, String fileName, String contentType, long sizeBytes, byte[] data,
            String uploadedBy, Instant uploadedAt) {}

    /** Someone the packet mentions. roles: only their onboarding roles. */
    public record Person(UUID id, String email, String name, List<String> roles, boolean active) {}

    public record TaskType(UUID id, String name, OnboardingCategory kind, OnboardingApprovalLevel approvalLevel,
            UUID approverId, UUID backupApproverId) {}

    /** My tasks: how many of my open tasks moved, and where they are now; link is null when none did. */
    public record MovedTasks(int count, String link) {}
}
