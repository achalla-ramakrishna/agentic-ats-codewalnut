package com.codewalnut.ats.service;

import com.codewalnut.ats.domain.AppUser;
import com.codewalnut.ats.domain.Application;
import com.codewalnut.ats.domain.Interview;
import com.codewalnut.ats.domain.InterviewStatus;
import com.codewalnut.ats.domain.InterviewerSkill;
import com.codewalnut.ats.domain.JobOpening;
import com.codewalnut.ats.dto.InterviewerDtos.Interviewer;
import com.codewalnut.ats.repository.ApplicationRepository;
import com.codewalnut.ats.repository.CandidateInsightRepository;
import com.codewalnut.ats.repository.InterviewRepository;
import com.codewalnut.ats.repository.InterviewerSkillRepository;
import com.codewalnut.ats.repository.JobOpeningRepository;
import com.codewalnut.ats.security.AccessPolicy;
import com.codewalnut.ats.security.Capability;
import com.codewalnut.ats.security.Members;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/**
 * PIPE-44: interviewers are skill-specific. Each interviewer lists the skills they interview for; an opening (and a
 * candidate's résumé) is matched against them, so only suitable interviewers are suggested or picked, least busy first.
 */
@Service
@RequiredArgsConstructor
public class InterviewerService {

    private final InterviewerSkillRepository skillRepository;
    private final InterviewRepository interviewRepository;
    private final JobOpeningRepository jobRepository;
    private final ApplicationRepository applicationRepository;
    private final CandidateInsightRepository insightRepository;
    private final Members members;
    private final AccessPolicy accessPolicy;
    private final ObjectMapper objectMapper;

    /** Everyone who can interview, with their skills; with an opening (and candidate), matching ones first. */
    @Transactional(readOnly = true)
    public List<Interviewer> list(AppUser actor, UUID jobId, UUID applicationId) {
        accessPolicy.require(actor, Capability.VIEW_INTERVIEWS);
        String need = needed(jobId, applicationId);
        Map<String, Integer> load = upcoming();
        Map<String, List<String>> skills = skills();
        List<Interviewer> out = new ArrayList<>();
        for (AppUser u : members.activeUsers()) {
            if (!u.isActive() || !accessPolicy.has(u, Capability.VIEW_INTERVIEWS)) {
                continue;
            }
            String email = u.getEmail().toLowerCase(Locale.ROOT);
            List<String> mine = skills.getOrDefault(email, List.of());
            out.add(new Interviewer(u.getName() == null || u.getName().isBlank() ? u.getEmail() : u.getName(), u.getEmail(), mine,
                    need == null ? List.of() : matches(mine, need), load.getOrDefault(email, 0)));
        }
        out.sort(Comparator.comparing((Interviewer i) -> -i.matches().size()).thenComparingInt(Interviewer::upcoming)
                .thenComparing(Interviewer::name, String.CASE_INSENSITIVE_ORDER));
        return out;
    }

    @Transactional
    public List<String> setSkills(AppUser actor, String email, List<String> skills) {
        boolean self = actor.getEmail().equalsIgnoreCase(email);
        if (!self && !accessPolicy.has(actor, Capability.MANAGE_JOBS)) {
            throw new AccessDeniedException("Only the hiring team, or the interviewer themselves, can change interview skills");
        }
        members.activeUsers().stream().filter(u -> u.getEmail().equalsIgnoreCase(email)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("email: not a team member"));
        List<String> clean = new ArrayList<>(new LinkedHashSet<>((skills == null ? List.<String>of() : skills).stream()
                .filter(StringUtils::hasText).map(String::strip).toList()));
        InterviewerSkill row = skillRepository.findByEmailIgnoreCase(email).orElse(null);
        if (clean.isEmpty()) {
            if (row != null) {
                skillRepository.delete(row);
            }
            return List.of();
        }
        if (row == null) {
            row = InterviewerSkill.builder().email(email.toLowerCase(Locale.ROOT)).build();
        }
        row.setSkills(String.join(",", clean));
        row.setUpdatedBy(actor.getEmail());
        row.setUpdatedAt(Instant.now());
        skillRepository.save(row);
        return clean;
    }

    /**
     * Picks {@code count} interviewers from the pool for this candidate: those whose skills match the opening and the
     * candidate, least busy first; if none match, the least busy of the pool (so an interview is never left unstaffed).
     */
    @Transactional(readOnly = true)
    public List<String> pick(List<String> pool, UUID jobId, UUID applicationId, int count) {
        if (pool.isEmpty()) {
            return List.of();
        }
        String need = needed(jobId, applicationId);
        Map<String, Integer> load = upcoming();
        Map<String, List<String>> skills = skills();
        List<String> sorted = new ArrayList<>(pool);
        sorted.sort(Comparator.comparing((String e) -> -(need == null ? 0 : matches(skills.getOrDefault(e.toLowerCase(Locale.ROOT), List.of()), need).size()))
                .thenComparingInt(e -> load.getOrDefault(e.toLowerCase(Locale.ROOT), 0)).thenComparing(e -> e));
        List<String> matching = sorted.stream()
                .filter(e -> need != null && !matches(skills.getOrDefault(e.toLowerCase(Locale.ROOT), List.of()), need).isEmpty()).toList();
        List<String> from = matching.isEmpty() ? sorted : matching;
        return from.subList(0, Math.min(Math.max(1, count), from.size()));
    }

    /** PIPE-47: adds a skill to an interviewer's list (from the Autopilot's Skill → Interviewer table). */
    @Transactional
    public void addSkill(AppUser actor, String email, String skill) {
        if (!StringUtils.hasText(email) || !StringUtils.hasText(skill)) {
            return;
        }
        List<String> mine = new ArrayList<>(skills().getOrDefault(email.toLowerCase(Locale.ROOT), List.of()));
        if (mine.stream().noneMatch(x -> x.equalsIgnoreCase(skill.strip()))) {
            mine.add(skill.strip());
            setSkills(actor, email, mine);
        }
    }

    /** PIPE-47: what this candidate's interview needs, as text to match skills against. */
    @Transactional(readOnly = true)
    public String neededText(UUID jobId, UUID applicationId) {
        String n = needed(jobId, applicationId);
        return n == null ? "" : n;
    }

    /** PIPE-47: the {@code count} least busy of these (fewest interviews booked ahead). */
    @Transactional(readOnly = true)
    public List<String> leastBusy(List<String> emails, int count) {
        Map<String, Integer> load = upcoming();
        return emails.stream().distinct()
                .sorted(Comparator.comparingInt((String e) -> load.getOrDefault(e.toLowerCase(Locale.ROOT), 0)).thenComparing(e -> e))
                .limit(Math.max(1, count)).toList();
    }

    /** The skills from {@code skills} that appear in the text (whole words, case-insensitive). */
    public static List<String> matches(List<String> skills, String text) {
        String t = " " + text.toLowerCase(Locale.ROOT) + " ";
        List<String> out = new ArrayList<>();
        for (String s : skills) {
            String k = s.toLowerCase(Locale.ROOT).strip();
            if (!k.isEmpty() && Pattern.compile("(?<![a-z0-9])" + Pattern.quote(k) + "(?![a-z0-9])").matcher(t).find()) {
                out.add(s);
            }
        }
        return out;
    }

    /** What the interview needs: the opening's title, must-haves and description, plus the candidate's résumé skills. */
    private String needed(UUID jobId, UUID applicationId) {
        StringBuilder b = new StringBuilder();
        JobOpening job = jobId == null ? null : jobRepository.findById(jobId).orElse(null);
        if (applicationId != null) {
            Application app = applicationRepository.findById(applicationId).orElse(null);
            if (app != null) {
                job = app.getJob();
                insightRepository.findByApplicationId(applicationId).ifPresent(i -> {
                    try {
                        JsonNode skills = i.getData() == null ? null : objectMapper.readTree(i.getData()).get("skills");
                        if (skills != null && skills.isArray()) {
                            skills.forEach(n -> b.append(' ').append(n.asText()));
                        }
                    } catch (Exception ignored) {
                        // no résumé skills
                    }
                });
            }
        }
        if (job == null) {
            return b.isEmpty() ? null : b.toString();
        }
        b.append(' ').append(job.getTitle()).append(' ').append(job.getDescription() == null ? "" : job.getDescription());
        com.codewalnut.ats.service.JobRequirements.Split req = com.codewalnut.ats.service.JobRequirements.of(job);
        req.mustHaves().forEach(m -> b.append(' ').append(m));
        return b.toString();
    }

    private Map<String, List<String>> skills() {
        Map<String, List<String>> out = new HashMap<>();
        for (InterviewerSkill s : skillRepository.findAll()) {
            out.put(s.getEmail().toLowerCase(Locale.ROOT), Arrays.stream(s.getSkills().split(",")).map(String::strip).filter(x -> !x.isEmpty()).toList());
        }
        return out;
    }

    private Map<String, Integer> upcoming() {
        Map<String, Integer> load = new HashMap<>();
        for (Interview i : interviewRepository.findByStatusAndEndAtAfterOrderByStartAtAsc(InterviewStatus.SCHEDULED, Instant.now())) {
            if (i.getInterviewerEmails() == null) {
                continue;
            }
            for (String e : i.getInterviewerEmails().split(",")) {
                if (!e.isBlank()) {
                    load.merge(e.strip().toLowerCase(Locale.ROOT), 1, Integer::sum);
                }
            }
        }
        return load;
    }

}
