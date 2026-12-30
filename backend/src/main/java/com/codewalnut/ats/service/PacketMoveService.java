package com.codewalnut.ats.service;

import com.codewalnut.ats.config.OnboardingApp;
import com.codewalnut.ats.domain.AppUser;
import com.codewalnut.ats.domain.AuditAction;
import com.codewalnut.ats.domain.CompanyMember;
import com.codewalnut.ats.domain.InductionSession;
import com.codewalnut.ats.domain.OnboardingPacket;
import com.codewalnut.ats.domain.OnboardingPacketStatus;
import com.codewalnut.ats.domain.OnboardingTask;
import com.codewalnut.ats.domain.OnboardingTaskType;
import com.codewalnut.ats.domain.PacketMove;
import com.codewalnut.ats.domain.Role;
import com.codewalnut.ats.dto.PacketMoveDtos.FinishRequest;
import com.codewalnut.ats.dto.PacketMoveDtos.MoveCode;
import com.codewalnut.ats.dto.PacketMoveDtos.MovedTasks;
import com.codewalnut.ats.dto.PacketMoveDtos.PacketFile;
import com.codewalnut.ats.dto.PacketMoveDtos.Person;
import com.codewalnut.ats.dto.PacketMoveDtos.StoredFile;
import com.codewalnut.ats.dto.PacketMoveDtos.TaskType;
import com.codewalnut.ats.repository.AppUserRepository;
import com.codewalnut.ats.repository.CandidateDocumentRepository;
import com.codewalnut.ats.repository.CompanyMemberRepository;
import com.codewalnut.ats.repository.InductionSessionRepository;
import com.codewalnut.ats.repository.OnboardingFileRepository;
import com.codewalnut.ats.repository.OnboardingPacketRepository;
import com.codewalnut.ats.repository.OnboardingTaskRepository;
import com.codewalnut.ats.repository.OnboardingTaskTypeRepository;
import com.codewalnut.ats.repository.PacketMoveRepository;
import com.codewalnut.ats.security.AccessPolicy;
import com.codewalnut.ats.security.Capability;
import com.codewalnut.ats.security.CompanyContext;
import com.fasterxml.jackson.annotation.JsonAutoDetect.Visibility;
import com.fasterxml.jackson.annotation.PropertyAccessor;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;

/**
 * Moves an onboarding packet to Onboarding Grove, the separate app (ONB-48). An admin gets a one-time code here and
 * enters it there; that app collects the packet over HTTPS and says when it arrived. Only then the copy here is
 * locked: cancelled, so nobody works on it and nothing more is sent, with a link to where it went.
 */
@Service
public class PacketMoveService {

    static final int VERSION = 1;
    static final Duration VALID = Duration.ofMinutes(15);
    private static final Set<Role> ONBOARDING_ROLES =
            EnumSet.of(Role.ONBOARDING_COORDINATOR, Role.ONBOARDING_TASK_OWNER, Role.ONBOARDING_MENTOR);
    private static final SecureRandom RANDOM = new SecureRandom();

    /** Records as they are stored, field by field. */
    private static final ObjectMapper RECORDS = JsonMapper.builder().findAndAddModules()
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
            .visibility(PropertyAccessor.ALL, Visibility.NONE)
            .visibility(PropertyAccessor.FIELD, Visibility.ANY)
            .build();
    private static final ObjectMapper JSON = JsonMapper.builder().findAndAddModules()
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS).build();

    private final PacketMoveRepository moves;
    private final OnboardingPacketRepository packets;
    private final OnboardingTaskRepository tasks;
    private final InductionSessionRepository sessions;
    private final OnboardingFileRepository files;
    private final CandidateDocumentRepository documents;
    private final OnboardingTaskTypeRepository types;
    private final AppUserRepository users;
    private final CompanyMemberRepository members;
    private final OnboardingService onboarding;
    private final OnboardingApprovalService approvals;
    private final AccessPolicy accessPolicy;
    private final AuditService auditService;
    private final OnboardingApp onboardingApp;
    private final TransactionTemplate tx;

    public PacketMoveService(PacketMoveRepository moves, OnboardingPacketRepository packets, OnboardingTaskRepository tasks,
            InductionSessionRepository sessions, OnboardingFileRepository files, CandidateDocumentRepository documents,
            OnboardingTaskTypeRepository types, AppUserRepository users, CompanyMemberRepository members,
            OnboardingService onboarding, OnboardingApprovalService approvals, AccessPolicy accessPolicy,
            AuditService auditService, OnboardingApp onboardingApp, PlatformTransactionManager transactionManager) {
        this.moves = moves;
        this.packets = packets;
        this.tasks = tasks;
        this.sessions = sessions;
        this.files = files;
        this.documents = documents;
        this.types = types;
        this.users = users;
        this.members = members;
        this.onboarding = onboarding;
        this.approvals = approvals;
        this.accessPolicy = accessPolicy;
        this.auditService = auditService;
        this.onboardingApp = onboardingApp;
        this.tx = new TransactionTemplate(transactionManager);
    }

    // ------------------------------------------------------------------ in the ATS, by an admin

    /** A new code for this packet; an earlier unused one stops working. */
    @Transactional
    public MoveCode start(AppUser actor, UUID packetId) {
        accessPolicy.require(actor, Capability.SIGN_OFF_ONBOARDING);
        OnboardingPacket packet = packet(packetId);
        if (packet.getStatus() == OnboardingPacketStatus.CANCELLED) {
            throw new ConflictException(packet.getMovedAt() != null ? "This packet has already moved" : "This packet is cancelled");
        }
        moves.deleteAll(moves.findByPacketIdAndUsedAtIsNull(packetId));
        byte[] bytes = new byte[24];
        RANDOM.nextBytes(bytes);
        String code = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        Instant expires = Instant.now().plus(VALID);
        moves.saveAndFlush(PacketMove.builder().packetId(packetId).codeHash(hash(code)).createdById(actor.getId())
                .expiresAt(expires).build());
        auditService.record(actor, AuditAction.ONBOARDING_PACKET_MOVE_STARTED, "OnboardingPacket", packetId, Map.of());
        // After the # it stays in the browser: no server gets it in an address, so no log has it.
        return new MoveCode(code, expires, onboardingApp.url() == null ? null : onboardingApp.url() + "/onboarding#move=" + code);
    }

    /** Works on the copy here again, e.g. when the move was a mistake. The other app keeps its copy. */
    @Transactional
    public void reopen(AppUser actor, UUID packetId) {
        accessPolicy.require(actor, Capability.SIGN_OFF_ONBOARDING);
        OnboardingPacket packet = packet(packetId);
        if (packet.getMovedAt() == null) {
            throw new ConflictException("This packet hasn't moved");
        }
        packet.setMovedAt(null);
        packet.setMovedTo(null);
        packet.setStatus(packet.getCompletedAt() == null ? OnboardingPacketStatus.ACTIVE : OnboardingPacketStatus.COMPLETED);
        packets.saveAndFlush(packet);
        approvals.refreshPacketStatus(packet);
        auditService.record(actor, AuditAction.ONBOARDING_PACKET_MOVE_UNDONE, "OnboardingPacket", packetId, Map.of());
    }

    /** Points a task owner to the tasks that moved. */
    @Transactional(readOnly = true)
    public MovedTasks movedTasks(AppUser actor) {
        accessPolicy.require(actor, Capability.WORK_ONBOARDING_TASKS);
        Map<UUID, OnboardingPacket> moved = new java.util.HashMap<>();
        packets.findByMovedAtIsNotNull().forEach(p -> moved.put(p.getId(), p));
        List<OnboardingTask> mine = moved.isEmpty() ? List.of() : tasks.findByPacketIdIn(moved.keySet()).stream()
                .filter(t -> actor.getId().equals(t.getAssigneeId()) && !t.getStatus().finished()).toList();
        return mine.isEmpty() ? new MovedTasks(0, null)
                : new MovedTasks(mine.size(), moved.get(mine.get(0).getPacketId()).getMovedTo() + "/onboarding/my-tasks");
    }

    // ------------------------------------------------------------------ for the other app, with the code

    /** The whole packet. Changes nothing, so it can be looked at first and collected again while the code works. */
    public PacketFile collect(String code) {
        PacketMove move = find(code);
        return CompanyContext.runAs(move.getCompanyId(), () -> tx.execute(s -> {
            OnboardingPacket packet = packet(move.getPacketId());
            refuseIfClosed(packet);
            return file(packet);
        }));
    }

    /** The packet arrived there: locks the copy here. Refused when it changed since it was collected. */
    public void finish(FinishRequest request) {
        String appUrl = appUrl(request.appUrl());
        PacketMove found = find(request.code());
        CompanyContext.runAs(found.getCompanyId(), () -> tx.executeWithoutResult(s -> {
            PacketMove move = moves.findById(found.getId()).filter(m -> m.worksAt(Instant.now()))
                    .orElseThrow(PacketMoveService::noSuchCode);
            OnboardingPacket packet = packet(move.getPacketId());
            refuseIfClosed(packet);
            if (!file(packet).fingerprint().equals(request.fingerprint())) {
                throw new ConflictException("The packet changed in the ATS meanwhile. Bring it in again.");
            }
            Instant now = Instant.now();
            move.setUsedAt(now);
            moves.save(move);
            packet.setStatus(OnboardingPacketStatus.CANCELLED);
            packet.setMovedAt(now);
            packet.setMovedTo(appUrl);
            packets.saveAndFlush(packet);
            AppUser by = users.findById(move.getCreatedById()).orElse(null);
            auditService.record(by, AuditAction.ONBOARDING_PACKET_MOVED, "OnboardingPacket", packet.getId(), Map.of("to", appUrl));
        }));
    }

    private PacketMove find(String code) {
        return CompanyContext.runAs(CompanyContext.ROOT, () -> tx.execute(s -> moves.findByCodeHash(hash(code.trim()))))
                .filter(m -> m.worksAt(Instant.now()))
                .orElseThrow(PacketMoveService::noSuchCode);
    }

    private static NotFoundException noSuchCode() {
        return new NotFoundException("This code doesn't work (any more). Get a new one in the ATS.");
    }

    private static void refuseIfClosed(OnboardingPacket packet) {
        if (packet.getStatus() == OnboardingPacketStatus.CANCELLED) {
            throw new ConflictException("This packet is cancelled in the ATS");
        }
    }

    private OnboardingPacket packet(UUID id) {
        return packets.findById(id).orElseThrow(() -> new NotFoundException("Onboarding packet not found"));
    }

    // ------------------------------------------------------------------ what goes along

    private PacketFile file(OnboardingPacket packet) {
        List<OnboardingTask> all = tasks.findByPacketIdOrderByPositionAsc(packet.getId());
        List<InductionSession> induction = sessions.findByPacketIdOrderByPositionAsc(packet.getId());
        List<StoredFile> uploads = onboarding.documents(all).keySet().stream().sorted()
                .map(id -> documents.findById(id).orElseThrow())
                .map(d -> new StoredFile(d.getId(), d.getKind().name(), d.getFileName(), d.getContentType(),
                        d.getSizeBytes(), d.getData(), d.getUploadedBy(), d.getUploadedAt()))
                .toList();
        List<StoredFile> attached = Stream.concat(all.stream().map(OnboardingTask::getFilesJson),
                        induction.stream().map(InductionSession::getMaterialsJson))
                .flatMap(json -> OnboardingFiles.parse(json).stream()).map(OnboardingFiles.Ref::id).distinct().sorted()
                .map(files::findById).flatMap(java.util.Optional::stream)
                .map(f -> new StoredFile(f.getId(), null, f.getFileName(), f.getContentType(), f.getSizeBytes(),
                        f.getData(), f.getUploadedBy(), f.getUploadedAt()))
                .toList();
        Set<UUID> typeIds = new HashSet<>();
        all.forEach(t -> typeIds.add(t.getTypeId()));
        typeIds.remove(null);
        List<OnboardingTaskType> kinds = types.findAllById(typeIds).stream()
                .sorted(Comparator.comparing(OnboardingTaskType::getPosition).thenComparing(OnboardingTaskType::getName)).toList();
        PacketFile file = new PacketFile(VERSION, null, record(packet), records(all), records(induction), uploads, attached,
                people(packet, all, induction, kinds),
                kinds.stream().map(t -> new TaskType(t.getId(), t.getName(), t.getKind(), t.getApprovalLevel(),
                        t.getApproverId(), t.getBackupApproverId())).toList());
        return new PacketFile(file.version(), fingerprint(file), file.packet(), file.tasks(), file.sessions(),
                file.documents(), file.files(), file.people(), file.types());
    }

    private static List<JsonNode> records(Collection<?> rows) {
        return rows.stream().map(PacketMoveService::record).toList();
    }

    private static JsonNode record(Object row) {
        ObjectNode node = RECORDS.valueToTree(row);
        node.remove(List.of("companyId", "movedAt", "movedTo")); // about this app only
        return node;
    }

    private List<Person> people(OnboardingPacket packet, List<OnboardingTask> all, List<InductionSession> induction,
            List<OnboardingTaskType> kinds) {
        Set<UUID> ids = new HashSet<>();
        Stream.of(packet.getCreatedById(), packet.getMentorId(), packet.getSignedOffById(), packet.getWorkEmailSetById())
                .forEach(ids::add);
        all.forEach(t -> Stream.of(t.getAssigneeId(), t.getApproverId(), t.getCompletedById(), t.getApprovedById())
                .forEach(ids::add));
        kinds.forEach(t -> Stream.of(t.getApproverId(), t.getBackupApproverId()).forEach(ids::add));
        induction.forEach(i -> {
            Stream.of(i.getTrainerId(), i.getRemindedById(), i.getExerciseReviewedById()).forEach(ids::add);
            if (StringUtils.hasText(i.getGuestIds())) {
                Stream.of(i.getGuestIds().split(",")).map(OnboardingService::uuid).forEach(ids::add);
            }
        });
        ids.removeIf(Objects::isNull);
        return users.findAllById(ids).stream().sorted(Comparator.comparing(AppUser::getEmail)).map(u -> {
            CompanyMember member = members.findByUserId(u.getId()).orElse(null);
            List<String> roles = member == null ? List.of() : member.getRoles().stream()
                    .filter(ONBOARDING_ROLES::contains).map(Role::name).sorted().toList();
            return new Person(u.getId(), u.getEmail(), u.getName(), roles,
                    u.isActive() && member != null && member.isActive());
        }).toList();
    }

    private static String fingerprint(PacketFile file) {
        try {
            return hash(JSON.writeValueAsString(file));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Unreadable packet", e);
        }
    }

    private static String hash(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Only an app's own address, e.g. https://onboarding.example.com; people here follow it. */
    private static String appUrl(String value) {
        try {
            URI uri = URI.create(value.trim());
            boolean local = "http".equals(uri.getScheme()) && "localhost".equals(uri.getHost());
            if (uri.getHost() != null && uri.getUserInfo() == null && ("https".equals(uri.getScheme()) || local)) {
                return uri.getScheme() + "://" + uri.getAuthority();
            }
        } catch (IllegalArgumentException e) {
            // refused below
        }
        throw new IllegalArgumentException("appUrl: must be an https:// address");
    }
}
