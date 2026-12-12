package com.codewalnut.ats.service;

import com.codewalnut.ats.domain.AppUser;
import com.codewalnut.ats.domain.AuditAction;
import com.codewalnut.ats.domain.OnboardingApprovalLevel;
import com.codewalnut.ats.domain.OnboardingCategory;
import com.codewalnut.ats.domain.OnboardingTaskType;
import com.codewalnut.ats.dto.OnboardingDtos.Person;
import com.codewalnut.ats.dto.OnboardingDtos.SaveTypeRequest;
import com.codewalnut.ats.dto.OnboardingDtos.TypeView;
import com.codewalnut.ats.repository.AppUserRepository;
import com.codewalnut.ats.repository.OnboardingTaskTypeRepository;
import com.codewalnut.ats.security.AccessPolicy;
import com.codewalnut.ats.security.Capability;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * A company's onboarding task types and their approval rules (ONB-18, ADR-0040). Everyone working onboarding sees
 * them; only company admins (SIGN_OFF_ONBOARDING) change them, since they decide who approves what.
 */
@Service
@RequiredArgsConstructor
public class OnboardingTypeService {

    /** The list every company starts with: name, group, approval level. */
    private static final List<Object[]> DEFAULTS = List.of(
            new Object[] {"HR", OnboardingCategory.PAPERWORK, OnboardingApprovalLevel.AI_CHECKED},
            new Object[] {"Finance", OnboardingCategory.PAYROLL, OnboardingApprovalLevel.HUMAN},
            new Object[] {"Insurance", OnboardingCategory.INSURANCE, OnboardingApprovalLevel.AI_CHECKED},
            new Object[] {"Infra", OnboardingCategory.IT_EQUIPMENT, OnboardingApprovalLevel.AI_CHECKED},
            new Object[] {"IT access", OnboardingCategory.ACCESS, OnboardingApprovalLevel.AI_CHECKED},
            new Object[] {"Client", OnboardingCategory.CLIENT, OnboardingApprovalLevel.HUMAN},
            new Object[] {"Legal", OnboardingCategory.PAPERWORK, OnboardingApprovalLevel.HUMAN},
            new Object[] {"Team", OnboardingCategory.TEAM, OnboardingApprovalLevel.NONE},
            new Object[] {"Training", OnboardingCategory.TRAINING, OnboardingApprovalLevel.NONE},
            new Object[] {"Other", OnboardingCategory.OTHER, OnboardingApprovalLevel.NONE});

    private final OnboardingTaskTypeRepository typeRepository;
    private final AppUserRepository userRepository;
    private final AccessPolicy accessPolicy;
    private final com.codewalnut.ats.security.Members members;
    private final AuditService auditService;

    @Transactional
    public List<TypeView> list(AppUser actor) {
        if (!accessPolicy.has(actor, Capability.MANAGE_ONBOARDING)) {
            accessPolicy.require(actor, Capability.WORK_ONBOARDING_TASKS);
        }
        return views(all());
    }

    @Transactional
    public TypeView create(AppUser actor, SaveTypeRequest request) {
        accessPolicy.require(actor, Capability.SIGN_OFF_ONBOARDING);
        all();
        String name = request.name().strip();
        if (typeRepository.existsByNameIgnoreCase(name)) {
            throw new ConflictException("There is already a task type called " + name);
        }
        int position = all().stream().mapToInt(OnboardingTaskType::getPosition).max().orElse(0) + 1;
        OnboardingTaskType type = OnboardingTaskType.builder().name(name).position(position).build();
        apply(type, request);
        typeRepository.saveAndFlush(type);
        auditService.record(actor, AuditAction.ONBOARDING_TYPE_SAVED, "OnboardingTaskType", type.getId(),
                details(type));
        return views(List.of(type)).get(0);
    }

    @Transactional
    public TypeView update(AppUser actor, UUID id, SaveTypeRequest request) {
        accessPolicy.require(actor, Capability.SIGN_OFF_ONBOARDING);
        OnboardingTaskType type = find(id);
        String name = request.name().strip();
        if (!name.equalsIgnoreCase(type.getName()) && typeRepository.existsByNameIgnoreCase(name)) {
            throw new ConflictException("There is already a task type called " + name);
        }
        type.setName(name);
        apply(type, request);
        typeRepository.saveAndFlush(type);
        auditService.record(actor, AuditAction.ONBOARDING_TYPE_SAVED, "OnboardingTaskType", type.getId(),
                details(type));
        return views(List.of(type)).get(0);
    }

    private void apply(OnboardingTaskType type, SaveTypeRequest request) {
        validateApprovers(Stream.of(request.approverId(), request.backupApproverId()).filter(Objects::nonNull).toList());
        type.setKind(request.kind() == null ? OnboardingCategory.OTHER : request.kind());
        type.setApprovalLevel(request.approvalLevel() == null ? OnboardingApprovalLevel.NONE : request.approvalLevel());
        type.setApproverId(request.approverId());
        type.setBackupApproverId(request.backupApproverId());
        if (request.active() != null) {
            type.setActive(request.active());
        }
    }

    /** Approvers must be active staff of the company who work onboarding. */
    void validateApprovers(List<UUID> ids) {
        for (UUID id : ids) {
            boolean ok = members.activeUsers().stream()
                    .anyMatch(u -> u.getId().equals(id) && accessPolicy.has(u, Capability.WORK_ONBOARDING_TASKS));
            if (!ok) {
                throw new IllegalArgumentException("approver: approvers must be active staff of your company");
            }
        }
    }

    /** The company's types, creating the default list the first time. */
    @Transactional
    public List<OnboardingTaskType> all() {
        List<OnboardingTaskType> types = typeRepository.findAllByOrderByPositionAscNameAsc();
        if (types.isEmpty()) {
            seedDefaults();
            types = typeRepository.findAllByOrderByPositionAscNameAsc();
        }
        return types;
    }

    /** Gives the current company the default list (called when a company is created). */
    @Transactional
    public void seedDefaults() {
        if (!typeRepository.findAllByOrderByPositionAscNameAsc().isEmpty()) {
            return;
        }
        int position = 1;
        for (Object[] d : DEFAULTS) {
            typeRepository.save(OnboardingTaskType.builder().name((String) d[0]).kind((OnboardingCategory) d[1])
                    .approvalLevel((OnboardingApprovalLevel) d[2]).position(position++).build());
        }
        typeRepository.flush();
    }

    public Map<UUID, OnboardingTaskType> byId() {
        Map<UUID, OnboardingTaskType> map = new HashMap<>();
        all().forEach(t -> map.put(t.getId(), t));
        return map;
    }

    /** The type a task of a built-in group gets when none is chosen: the first active one of that group. */
    public OnboardingTaskType defaultFor(OnboardingCategory kind) {
        List<OnboardingTaskType> types = all();
        return types.stream().filter(t -> t.isActive() && t.getKind() == kind).findFirst()
                .or(() -> types.stream().filter(t -> t.getKind() == kind).findFirst())
                .or(() -> types.stream().filter(t -> t.getKind() == OnboardingCategory.OTHER).findFirst())
                .orElse(types.get(0));
    }

    /** The type with this id, or the default for the group when the id is null. */
    public OnboardingTaskType resolve(UUID typeId, OnboardingCategory kind) {
        if (typeId != null) {
            return find(typeId);
        }
        if (kind == null) {
            throw new IllegalArgumentException("typeId: pick a task type");
        }
        return defaultFor(kind);
    }

    public OnboardingTaskType find(UUID id) {
        return typeRepository.findById(id).orElseThrow(() -> new NotFoundException("Task type not found"));
    }

    public List<TypeView> views(List<OnboardingTaskType> types) {
        Map<UUID, AppUser> people = new HashMap<>();
        userRepository.findAllById(types.stream()
                        .flatMap(t -> Stream.of(t.getApproverId(), t.getBackupApproverId()))
                        .filter(Objects::nonNull).collect(Collectors.toSet()))
                .forEach(u -> people.put(u.getId(), u));
        return types.stream().map(t -> new TypeView(t.getId(), t.getName(), t.getKind().name(), t.getKind().label(),
                t.getApprovalLevel().name(), t.getApprovalLevel().label(), person(people.get(t.getApproverId())),
                person(people.get(t.getBackupApproverId())), t.isActive(), t.getPosition())).toList();
    }


    private static Map<String, Object> details(OnboardingTaskType type) {
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("name", type.getName());
        d.put("approvalLevel", type.getApprovalLevel().name());
        d.put("approverId", String.valueOf(type.getApproverId()));
        d.put("backupApproverId", String.valueOf(type.getBackupApproverId()));
        d.put("active", type.isActive());
        return d;
    }

    private static Person person(AppUser user) {
        return user == null ? null : new Person(user.getId(), user.getName(), user.getEmail());
    }
}
