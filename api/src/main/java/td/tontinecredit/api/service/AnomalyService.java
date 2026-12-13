package td.tontinecredit.api.service;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import td.tontinecredit.api.anomaly.AnomalyParameters;
import td.tontinecredit.api.dto.response.FlagResponse;
import td.tontinecredit.api.dto.response.PagedResponse;
import td.tontinecredit.api.entity.AnomalyFlag;
import td.tontinecredit.api.exception.ApiException;
import td.tontinecredit.api.repository.AnomalyDetectionRepository;
import td.tontinecredit.api.repository.AnomalyDetectionRepository.Hit;
import td.tontinecredit.api.repository.AnomalyFlagRepository;
import td.tontinecredit.api.repository.MemberRepository;
import td.tontinecredit.api.repository.MfiRepository;
import td.tontinecredit.api.repository.TontineGroupRepository;

@Slf4j
@Service
@RequiredArgsConstructor
public class AnomalyService {

    private static final int MAX_PAGE_SIZE = 100;
    private static final Set<String> STATUSES = Set.of("open", "dismissed", "confirmed");

    private final AnomalyDetectionRepository detection;
    private final AnomalyFlagRepository flagRepository;
    private final AnomalyFlagWriter writer;
    private final AnomalyParameters params;
    private final MemberRepository memberRepository;
    private final TontineGroupRepository groupRepository;
    private final MfiRepository mfiRepository;
    private final AuditService auditService;

    // ---------------------------------------------------------------
    // Runs the five detectors and raises a flag for each new finding
    // ---------------------------------------------------------------
    public Map<String, Integer> scan() {
        LocalDateTime now = LocalDateTime.now();
        Map<String, Integer> raised = new LinkedHashMap<>();

        raised.put("MANY_GROUPS_FAST", raiseAll("MANY_GROUPS_FAST", "member",
                detection.manyGroups(now.minusDays(params.getManyGroupsDays()),
                        params.getManyGroupsCount(), params.getManyGroupsDays())));

        raised.put("SYNCHRONIZED_GROUP", raiseAll("SYNCHRONIZED_GROUP", "group",
                detection.synchronizedGroups(params.getSyncMinMembers(), params.getSyncWindowMinutes())));

        raised.put("SHARED_DEVICE", raiseAll("SHARED_DEVICE", "member",
                detection.sharedDevices(params.getDeviceMinAccounts())));

        raised.put("TREASURER_DISPUTES", raiseAll("TREASURER_DISPUTES", "member",
                detection.treasurerDisputes(now.minusDays(params.getDisputeDays()),
                        params.getDisputeCount(), params.getDisputeDays())));

        raised.put("LOOKUP_BURST", raiseAll("LOOKUP_BURST", "mfi",
                detection.lookupBursts(now.minusMinutes(params.getBurstMinutes()),
                        params.getBurstLookups(), params.getBurstMinutes())));
        return raised;
    }

    private int raiseAll(String kind, String subjectType, List<Hit> hits) {
        int created = 0;
        for (Hit h : hits) {
            try {
                if (writer.raise(kind, subjectType, h.subjectId(), h.reason())) {
                    created++;
                }
            } catch (DataIntegrityViolationException e) {
                // Two scans raced for the same flag: the database kept only one. Fine.
                log.debug("Flag {} for {} already raised", kind, h.subjectId());
            }
        }
        return created;
    }

    // ---------------------------------------------------------------
    // The admin queue
    // ---------------------------------------------------------------
    @Transactional(readOnly = true)
    public PagedResponse<FlagResponse> list(String status, String kind, int page, int size) {
        String s = (status == null || status.isBlank()) ? "open" : status;
        if (!STATUSES.contains(s)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_STATUS", "Statut inconnu.");
        }
        int safePage = Math.max(page, 1);
        int safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        PageRequest pr = PageRequest.of(safePage - 1, safeSize);

        Page<AnomalyFlag> result = (kind == null || kind.isBlank())
                ? flagRepository.findByStatusOrderByCreatedAtAsc(s, pr)
                : flagRepository.findByStatusAndKindOrderByCreatedAtAsc(s, kind, pr);

        Map<UUID, String> labels = labelsFor(result.getContent());
        return new PagedResponse<>(
                result.getContent().stream().map(f -> toResponse(f, labels)).toList(),
                safePage, safeSize, result.getTotalPages(), result.getTotalElements());
    }

    // ---------------------------------------------------------------
    // The admin decides. Confirming marks the member or group; dismissing marks nothing.
    // ---------------------------------------------------------------
    @Transactional
    public FlagResponse review(UUID adminId, UUID flagId, boolean confirm, String note) {
        if (note == null || note.trim().length() < 5) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "NOTE_REQUIRED",
                    "Une note d'au moins 5 caractères est obligatoire.");
        }
        AnomalyFlag f = flagRepository.findByIdForUpdate(flagId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "FLAG_NOT_FOUND",
                        "Alerte introuvable"));
        if (!"open".equals(f.getStatus())) {
            throw new ApiException(HttpStatus.CONFLICT, "FLAG_ALREADY_REVIEWED",
                    "Cette alerte a déjà été examinée.");
        }

        f.setStatus(confirm ? "confirmed" : "dismissed");
        f.setReviewedBy(adminId);
        f.setReviewedAt(LocalDateTime.now());
        f.setReviewNote(note.trim());
        flagRepository.save(f);

        if (confirm) {
            markSubject(f);
        }
        auditService.record(adminId, confirm ? "FLAG_CONFIRMED" : "FLAG_DISMISSED", "FLAG", flagId,
                f.getKind() + " : " + note.trim());
        return toResponse(f, labelsFor(List.of(f)));
    }

    // Lenders have no flag column: for them, the admin's tool is "suspend"
    private void markSubject(AnomalyFlag f) {
        switch (f.getSubjectType()) {
            case "member" -> memberRepository.findById(f.getSubjectId()).ifPresent(m -> {
                m.setFlagged(true);
                memberRepository.save(m);
            });
            case "group" -> groupRepository.findById(f.getSubjectId()).ifPresent(g -> {
                g.setFlagged(true);
                groupRepository.save(g);
            });
            default -> { }
        }
    }

    private Map<UUID, String> labelsFor(List<AnomalyFlag> flags) {
        Map<UUID, String> labels = new HashMap<>();
        List<UUID> members = flags.stream().filter(f -> "member".equals(f.getSubjectType()))
                .map(AnomalyFlag::getSubjectId).distinct().toList();
        List<UUID> groups = flags.stream().filter(f -> "group".equals(f.getSubjectType()))
                .map(AnomalyFlag::getSubjectId).distinct().toList();
        List<UUID> mfis = flags.stream().filter(f -> "mfi".equals(f.getSubjectType()))
                .map(AnomalyFlag::getSubjectId).distinct().toList();
        memberRepository.findAllById(members).forEach(m -> labels.put(m.getId(), m.getFullName()));
        groupRepository.findAllById(groups).forEach(g -> labels.put(g.getId(), g.getName()));
        mfiRepository.findAllById(mfis).forEach(x -> labels.put(x.getId(), x.getInstitutionName()));
        return labels;
    }

    private FlagResponse toResponse(AnomalyFlag f, Map<UUID, String> labels) {
        return new FlagResponse(f.getId(), f.getKind(), f.getSubjectType(), f.getSubjectId(),
                labels.getOrDefault(f.getSubjectId(), "?"), f.getReason(), f.getStatus(),
                f.getCreatedAt(), f.getReviewedAt(), f.getReviewNote());
    }
}