package com.codewalnut.ats.service;

import com.codewalnut.ats.client.BrandedResume;
import com.codewalnut.ats.domain.AppUser;
import com.codewalnut.ats.domain.Application;
import com.codewalnut.ats.domain.ApplicationEvent;
import com.codewalnut.ats.domain.ApplicationEventType;
import com.codewalnut.ats.domain.AuditAction;
import com.codewalnut.ats.domain.CandidateDocument;
import com.codewalnut.ats.domain.DocumentKind;
import com.codewalnut.ats.dto.TrackerDtos.PortalProfile;
import com.codewalnut.ats.repository.ApplicationEventRepository;
import com.codewalnut.ats.repository.ApplicationRepository;
import com.codewalnut.ats.repository.CandidateDocumentRepository;
import com.codewalnut.ats.security.AccessPolicy;
import com.codewalnut.ats.security.Capability;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/**
 * INT-62: a PDF for somebody who sent no résumé, made only from what the job portal told us. It says on every page that the ATS made
 * it, has a kind of its own, and never counts as the candidate's résumé: nobody sees it in an interview pack, and their own takes over.
 */
@Service
@RequiredArgsConstructor
public class ProfileResumeService {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH);

    private final ApplicationRepository applications;
    private final ApplicationEventRepository events;
    private final CandidateDocumentRepository documents;
    private final DocumentService documentService;
    private final BrandedResumeRenderer renderer;
    private final AccessPolicy accessPolicy;
    private final AuditService auditService;

    /** Their skills and what they do: with less there is nothing to put on a page. */
    static boolean enough(PortalProfile p) {
        return p != null && !skills(p).isEmpty() && Stream.of(p.currentRole(), p.headline(), p.experience()).anyMatch(StringUtils::hasText);
    }

    @Transactional
    public void make(AppUser actor, UUID applicationId) {
        accessPolicy.require(actor, Capability.MANAGE_JOBS);
        Application a = applications.findById(applicationId).orElseThrow(() -> new NotFoundException("Application not found"));
        UUID candidate = a.getCandidate().getId();
        if (documents.existsByCandidateIdAndKind(candidate, DocumentKind.ORIGINAL_RESUME) || documents.existsByCandidateIdAndKind(candidate, DocumentKind.GENERATED_RESUME)) {
            return;
        }
        PortalProfile p = PortalProfile.read(a.getPortalProfile());
        if (!enough(p)) {
            throw new IllegalArgumentException("the job portal's profile says too little to make a résumé from");
        }
        String source = source(p);
        CandidateDocument made = documentService.store(candidate, DocumentKind.GENERATED_RESUME, "ATS Generated - " + a.getCandidate().getName() + ".pdf",
                renderer.pdf(resume(a, p), new BrandedResumeRenderer.Options(false, List.of(),
                        "ATS Generated from the " + source + " profile. Not the candidate's own résumé.", "ATS GENERATED RÉSUMÉ / FROM THE "
                                + source.toUpperCase(Locale.ROOT) + " PROFILE")), actor.getEmail());
        a.setUpdatedAt(Instant.now());
        events.save(ApplicationEvent.builder().application(a).type(ApplicationEventType.DOC_UPLOADED).actorEmail(actor.getEmail())
                .note("ATS Generated résumé made from the " + source + " profile; the candidate hasn't sent their own").build());
        auditService.record(actor, AuditAction.DOCUMENT_UPLOADED, "Candidate", candidate,
                Map.of("kind", DocumentKind.GENERATED_RESUME, "documentId", made.getId(), "generated", true));
    }

    /** Only the portal's facts: no phone, no email, and not what the import wrote about how well they match. */
    static BrandedResume resume(Application a, PortalProfile p) {
        List<BrandedResume.Section> sections = new ArrayList<>();
        if (StringUtils.hasText(p.currentRole()) || StringUtils.hasText(p.experience())) {
            sections.add(new BrandedResume.Section("Experience", List.of(new BrandedResume.Entry(text(p.currentRole(), "Experience"), "", text(p.experience(), ""), List.of()))));
        }
        if (StringUtils.hasText(p.noticePeriod())) {
            sections.add(new BrandedResume.Section("Availability", List.of(new BrandedResume.Entry("", "", "", List.of("Notice period: " + p.noticePeriod().strip())))));
        }
        return new BrandedResume(a.getCandidate().getName(), text(p.headline(), text(p.currentRole(), "")), text(p.location(), ""), "", "",
                "Made by ATS Grove on " + LocalDate.now(AutopilotEngine.INDIA).format(DAY) + " from the details in the candidate's " + source(p)
                        + " profile. The candidate did not write or send this document.",
                List.of(new BrandedResume.SkillGroup("", skills(p))), sections);
    }

    private static List<String> skills(PortalProfile p) {
        return p.skills() == null ? List.of() : p.skills().stream().filter(StringUtils::hasText).map(String::strip).distinct().toList();
    }

    private static String source(PortalProfile p) {
        return text(p.source(), "job portal");
    }

    private static String text(String said, String otherwise) {
        return StringUtils.hasText(said) ? said.strip() : otherwise;
    }
}
