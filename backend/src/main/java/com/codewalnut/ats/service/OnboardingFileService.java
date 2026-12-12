package com.codewalnut.ats.service;

import com.codewalnut.ats.domain.AppUser;
import com.codewalnut.ats.domain.AuditAction;
import com.codewalnut.ats.domain.OnboardingFile;
import com.codewalnut.ats.dto.OnboardingDtos.FileView;
import com.codewalnut.ats.repository.OnboardingFileRepository;
import com.codewalnut.ats.security.AccessPolicy;
import com.codewalnut.ats.security.Capability;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

/**
 * Files on onboarding tasks (ONB-19): uploaded first, then referenced by a template task (a form or policy) or a
 * packet task (proof of the work). Nothing is shown to anyone until a task refers to it.
 */
@Service
@RequiredArgsConstructor
public class OnboardingFileService {

    static final long MAX_BYTES = 10L * 1024 * 1024;

    static final Map<String, String> CONTENT_TYPES = Map.of(
            "pdf", "application/pdf",
            "png", "image/png",
            "jpg", "image/jpeg",
            "jpeg", "image/jpeg",
            "webp", "image/webp",
            "docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            "txt", "text/plain",
            "csv", "text/csv");

    private final OnboardingFileRepository fileRepository;
    private final AccessPolicy accessPolicy;
    private final AuditService auditService;

    @Transactional
    public FileView upload(AppUser actor, MultipartFile file) {
        if (!accessPolicy.has(actor, Capability.MANAGE_ONBOARDING)
                && !accessPolicy.has(actor, Capability.WORK_ONBOARDING_TASKS)) {
            throw new AccessDeniedException("You can't add onboarding files");
        }
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("file: choose a file");
        }
        if (file.getSize() > MAX_BYTES) {
            throw new IllegalArgumentException("file: files can be up to 10 MB");
        }
        String name = cleanName(file.getOriginalFilename());
        String contentType = CONTENT_TYPES.get(extension(name));
        if (contentType == null) {
            throw new IllegalArgumentException("file: use a PDF, Word, Excel, text, CSV or image file");
        }
        byte[] data;
        try {
            data = file.getBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        OnboardingFile saved = fileRepository.saveAndFlush(OnboardingFile.builder()
                .fileName(name).contentType(contentType).sizeBytes(data.length).data(data)
                .uploadedBy(actor.getEmail()).build());
        auditService.record(actor, AuditAction.ONBOARDING_FILE_UPLOADED, "OnboardingFile", saved.getId(),
                Map.of("size", data.length, "type", contentType));
        return new FileView(saved.getId(), saved.getFileName(), contentType, data.length, null, displayName(actor),
                saved.getUploadedAt());
    }

    /** Refs for uploaded files, in the order given; unknown ids are refused. */
    @Transactional(readOnly = true)
    public List<OnboardingFiles.Ref> refs(Collection<UUID> ids, OnboardingFiles.Kind kind, AppUser actor,
            List<OnboardingFiles.Ref> existing) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        Map<UUID, OnboardingFiles.Ref> known = new HashMap<>();
        existing.forEach(r -> known.put(r.id(), r));
        Set<UUID> wanted = new java.util.LinkedHashSet<>(ids);
        Map<UUID, OnboardingFileRepository.Info> infos = new HashMap<>();
        fileRepository.findInfoByIdIn(wanted).forEach(i -> infos.put(i.id(), i));
        List<OnboardingFiles.Ref> result = new ArrayList<>();
        for (UUID id : wanted) {
            if (known.containsKey(id)) {
                result.add(known.get(id));
                continue;
            }
            OnboardingFileRepository.Info info = infos.get(id);
            if (info == null) {
                throw new IllegalArgumentException("fileIds: a file was not found; upload it again");
            }
            result.add(new OnboardingFiles.Ref(id, info.fileName(), info.contentType(), info.sizeBytes(), kind,
                    displayName(actor), Instant.now()));
        }
        return result;
    }

    @Transactional(readOnly = true)
    public OnboardingFile load(UUID id) {
        OnboardingFile file = fileRepository.findById(id).orElseThrow(() -> new NotFoundException("File not found"));
        file.getData();
        return file;
    }

    public static List<FileView> views(String json) {
        return OnboardingFiles.parse(json).stream()
                .map(r -> new FileView(r.id(), r.name(), r.contentType(), r.size(), r.kind().name(), r.addedBy(),
                        r.addedAt()))
                .toList();
    }

    static String displayName(AppUser user) {
        return user == null ? "New hire" : StringUtils.hasText(user.getName()) ? user.getName() : user.getEmail();
    }

    private static String cleanName(String original) {
        String name = StringUtils.hasText(original) ? StringUtils.getFilename(original.replace('\\', '/')) : null;
        name = name == null ? "file" : name.replaceAll("[\\r\\n\\t\"]", " ").strip();
        return name.length() > 200 ? name.substring(name.length() - 200) : name;
    }

    private static String extension(String name) {
        int dot = name.lastIndexOf('.');
        return dot < 0 ? "" : name.substring(dot + 1).toLowerCase(Locale.ROOT);
    }
}
