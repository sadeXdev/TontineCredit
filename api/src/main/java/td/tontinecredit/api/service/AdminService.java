package td.tontinecredit.api.service;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import td.tontinecredit.api.dto.response.AdminProfileResponse;
import td.tontinecredit.api.dto.response.AuditLogEntryResponse;
import td.tontinecredit.api.dto.response.PagedResponse;
import td.tontinecredit.api.dto.response.PendingGroupResponse;
import td.tontinecredit.api.entity.Admin;
import td.tontinecredit.api.entity.AdminAuditLog;
import td.tontinecredit.api.entity.Member;
import td.tontinecredit.api.entity.PlatformSetting;
import td.tontinecredit.api.entity.TontineGroup;
import td.tontinecredit.api.exception.ApiException;
import td.tontinecredit.api.repository.AdminAuditLogRepository;
import td.tontinecredit.api.repository.AdminRepository;
import td.tontinecredit.api.repository.GroupMembershipRepository;
import td.tontinecredit.api.repository.MemberRepository;
import td.tontinecredit.api.repository.PlatformSettingRepository;
import td.tontinecredit.api.repository.TontineGroupRepository;

@Service
@RequiredArgsConstructor
public class AdminService {

    private static final int MAX_PAGE_SIZE = 100;
    private static final String VERIFICATION_TOGGLE = "admin_group_verification_enabled";

    private final AdminRepository adminRepository;
    private final AdminAuditLogRepository auditLogRepository;
    private final TontineGroupRepository groupRepository;
    private final GroupMembershipRepository membershipRepository;
    private final MemberRepository memberRepository;
    private final PlatformSettingRepository settingRepository;
    private final AuditService auditService;

    public AdminProfileResponse getProfile(UUID adminId) {
        Admin a = adminRepository.findById(adminId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND,
                        "ADMIN_NOT_FOUND", "Administrateur introuvable"));
        return new AdminProfileResponse(a.getId(), a.getFullName(), a.getEmail(), a.getRole());
    }

    public PagedResponse<AuditLogEntryResponse> getAuditLog(int page, int size) {
        int safePage = Math.max(page, 1);
        int safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);

        Page<AdminAuditLog> result = auditLogRepository
                .findAllByOrderByPerformedAtDesc(PageRequest.of(safePage - 1, safeSize));

        return new PagedResponse<>(
                result.getContent().stream().map(this::toResponse).toList(),
                safePage, safeSize, result.getTotalPages(), result.getTotalElements());
    }

    // ---------------------------------------------------------------
    // Queue of groups waiting for an admin decision (oldest first)
    // ---------------------------------------------------------------
    @Transactional(readOnly = true)
    public PagedResponse<PendingGroupResponse> listPendingGroups(int page, int size) {
        int safePage = Math.max(page, 1);
        int safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);

        Page<TontineGroup> result = groupRepository
                .findByStatusAndVouchingTypeIsNullOrderByCreatedAtAsc(
                        "pending", PageRequest.of(safePage - 1, safeSize));

        Map<UUID, String> managerNames = memberRepository
                .findAllById(result.getContent().stream().map(TontineGroup::getManagerId).distinct().toList())
                .stream().collect(Collectors.toMap(Member::getId, Member::getFullName));

        var data = result.getContent().stream()
                .map(g -> new PendingGroupResponse(
                        g.getId(), g.getName(),
                        managerNames.getOrDefault(g.getManagerId(), ""),
                        g.getContributionAmount(), g.getFrequency(), g.getMaxMembers(),
                        membershipRepository.countByGroupIdAndStatus(g.getId(), "accepted"),
                        g.getTreasurerId() != null && g.getSecretaryId() != null,
                        g.getCreatedAt()))
                .toList();

        return new PagedResponse<>(data, safePage, safeSize,
                result.getTotalPages(), result.getTotalElements());
    }

    // ---------------------------------------------------------------
    // Approve a group (admin-verified vouching path)
    // ---------------------------------------------------------------
    @Transactional
    public void approveGroup(UUID adminId, UUID groupId, String note) {

        // The toggle can be switched off after launch: no code change needed
        String enabled = settingRepository.findById(VERIFICATION_TOGGLE)
                .map(PlatformSetting::getValue).orElse("false");
        if (!"true".equals(enabled)) {
            throw new ApiException(HttpStatus.CONFLICT, "ADMIN_VERIFICATION_DISABLED",
                    "La vérification des groupes par les administrateurs est désactivée.");
        }

        TontineGroup g = groupRepository.findByIdForUpdate(groupId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND,
                        "GROUP_NOT_FOUND", "Groupe introuvable"));

        if (!"pending".equals(g.getStatus())) {
            throw new ApiException(HttpStatus.CONFLICT, "GROUP_NOT_PENDING",
                    "Ce groupe n'est plus en attente.");
        }
        if (g.getVouchingType() != null) {
            throw new ApiException(HttpStatus.CONFLICT, "ALREADY_APPROVED",
                    "Ce groupe a déjà été approuvé.");
        }

        g.setVouchingType("admin_verified");
        g.setVerifiedBy(adminId);
        g.setVerifiedAt(LocalDateTime.now());
        groupRepository.save(g);

        auditService.record(adminId, "APPROVED_GROUP", "GROUP", groupId, note.trim());
    }

    private AuditLogEntryResponse toResponse(AdminAuditLog e) {
        return new AuditLogEntryResponse(e.getId(), e.getAdminId(), e.getAction(),
                e.getTargetType(), e.getTargetId(), e.getDetail(),
                e.getIpAddress(), e.getPerformedAt());
    }
}