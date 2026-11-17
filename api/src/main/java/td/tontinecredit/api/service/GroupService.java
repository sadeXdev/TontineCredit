package td.tontinecredit.api.service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import td.tontinecredit.api.dto.request.CreateGroupRequest;
import td.tontinecredit.api.dto.response.GroupResponse;
import td.tontinecredit.api.dto.response.InvitationResponse;
import td.tontinecredit.api.entity.GroupMembership;
import td.tontinecredit.api.entity.Member;
import td.tontinecredit.api.entity.TontineGroup;
import td.tontinecredit.api.exception.ApiException;
import td.tontinecredit.api.repository.GroupMembershipRepository;
import td.tontinecredit.api.repository.MemberRepository;
import td.tontinecredit.api.repository.TontineGroupRepository;
import td.tontinecredit.api.util.FieldCryptoService;
import java.util.Map;
import java.util.stream.Collectors;
import td.tontinecredit.api.dto.request.AssignRolesRequest;
import td.tontinecredit.api.dto.response.GroupMemberResponse;

@Service
@RequiredArgsConstructor
public class GroupService {

    private static final int MAX_PENDING_GROUPS_PER_MEMBER = 3;

    private final TontineGroupRepository groupRepository;
    private final GroupMembershipRepository membershipRepository;
    private final MemberRepository memberRepository;
    private final FieldCryptoService crypto;
    private final SmsService sms;

    // ---------------------------------------------------------------
    // Create a group (the creator becomes manager and first member)
    // ---------------------------------------------------------------
    @Transactional
    public GroupResponse createGroup(UUID creatorId, CreateGroupRequest req) {

        long pending = groupRepository.countByCreatedByAndStatus(creatorId, "pending");
        if (pending >= MAX_PENDING_GROUPS_PER_MEMBER) {
            throw new ApiException(HttpStatus.CONFLICT, "TOO_MANY_PENDING_GROUPS",
                    "Vous avez déjà 3 groupes en attente d'activation.");
        }

        TontineGroup g = new TontineGroup();
        g.setName(req.name().trim());
        g.setCreatedBy(creatorId);
        g.setManagerId(creatorId);
        g.setContributionAmount(req.contributionAmount());
        g.setFrequency(req.frequency());
        g.setMaxMembers(req.maxMembers());
        g.setWhatsappLink(req.whatsappLink());
        groupRepository.save(g);

        GroupMembership m = new GroupMembership();
        m.setGroupId(g.getId());
        m.setMemberId(creatorId);
        m.setStatus("accepted");
        m.setInvitationAcceptedAt(LocalDateTime.now());
        membershipRepository.save(m);

        return toResponse(g);
    }

    // ---------------------------------------------------------------
    // The manager invites someone by phone number
    // ---------------------------------------------------------------
    @Transactional
    public void invite(UUID callerId, UUID groupId, String phoneNumber) {

        TontineGroup g = groupRepository.findByIdForUpdate(groupId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND,
                        "GROUP_NOT_FOUND", "Groupe introuvable"));

        if (!g.getManagerId().equals(callerId)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "NOT_GROUP_MANAGER",
                    "Seul le manager du groupe peut inviter des membres.");
        }
        if (!"pending".equals(g.getStatus())) {
            throw new ApiException(HttpStatus.CONFLICT, "GROUP_NOT_PENDING",
                    "Ce groupe n'accepte plus d'invitations.");
        }

        long seatsTaken = membershipRepository
                .countByGroupIdAndStatusIn(groupId, List.of("invited", "accepted"));
        if (seatsTaken >= g.getMaxMembers()) {
            throw new ApiException(HttpStatus.CONFLICT, "GROUP_FULL",
                    "Le groupe a atteint son nombre maximum de membres.");
        }

        String phone = phoneNumber.trim();
        Member invitee = memberRepository.findByPhoneHash(crypto.hash(phone)).orElse(null);

        // Unknown number, yourself, or already invited/member: do nothing, say nothing.
        // The caller always gets the same answer (no leak about who is registered).
        if (invitee == null
                || invitee.getId().equals(callerId)
                || membershipRepository.existsByGroupIdAndMemberId(groupId, invitee.getId())) {
            return;
        }

        GroupMembership m = new GroupMembership();
        m.setGroupId(groupId);
        m.setMemberId(invitee.getId());
        m.setStatus("invited");
        membershipRepository.save(m);

        String managerName = memberRepository.findById(callerId)
                .map(Member::getFullName).orElse("Un membre");
        sms.send(phone, "TontineCredit : " + managerName + " vous invite à rejoindre le groupe « "
                + g.getName() + " ». Ouvrez l'application pour accepter ou refuser.");
    }

    // ---------------------------------------------------------------
    // My pending invitations
    // ---------------------------------------------------------------
    @Transactional(readOnly = true)
    public List<InvitationResponse> listInvitations(UUID memberId) {
        return membershipRepository.findByMemberIdAndStatus(memberId, "invited").stream()
                .map(m -> {
                    TontineGroup g = groupRepository.findById(m.getGroupId()).orElse(null);
                    if (g == null || !"pending".equals(g.getStatus())) {
                        return null;
                    }
                    String managerName = memberRepository.findById(g.getManagerId())
                            .map(Member::getFullName).orElse("");
                    return new InvitationResponse(g.getId(), g.getName(),
                            g.getContributionAmount(), g.getFrequency(), g.getMaxMembers(),
                            managerName, m.getInvitationSentAt());
                })
                .filter(r -> r != null)
                .toList();
    }

    // ---------------------------------------------------------------
    // Accept or decline an invitation
    // ---------------------------------------------------------------
    @Transactional
    public void respondToInvitation(UUID memberId, UUID groupId, boolean accept) {

        TontineGroup g = groupRepository.findByIdForUpdate(groupId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND,
                        "INVITATION_NOT_FOUND", "Invitation introuvable"));

        GroupMembership m = membershipRepository.findByGroupIdAndMemberId(groupId, memberId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND,
                        "INVITATION_NOT_FOUND", "Invitation introuvable"));

        if (!"invited".equals(m.getStatus())) {
            throw new ApiException(HttpStatus.CONFLICT, "INVITATION_ALREADY_ANSWERED",
                    "Vous avez déjà répondu à cette invitation.");
        }
        if (!"pending".equals(g.getStatus())) {
            throw new ApiException(HttpStatus.CONFLICT, "GROUP_NOT_PENDING",
                    "Ce groupe n'accepte plus de nouveaux membres.");
        }

        if (accept) {
            m.setStatus("accepted");
            m.setInvitationAcceptedAt(LocalDateTime.now());
        } else {
            m.setStatus("declined");
        }
        membershipRepository.save(m);
    }

        // ---------------------------------------------------------------
    // The manager picks the treasurer and/or the secretary
    // ---------------------------------------------------------------
    @Transactional
    public GroupResponse assignRoles(UUID callerId, UUID groupId, AssignRolesRequest req) {

        TontineGroup g = groupRepository.findByIdForUpdate(groupId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND,
                        "GROUP_NOT_FOUND", "Groupe introuvable"));

        if (!g.getManagerId().equals(callerId)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "NOT_GROUP_MANAGER",
                    "Seul le manager du groupe peut attribuer les rôles.");
        }
        if (!"pending".equals(g.getStatus())) {
            throw new ApiException(HttpStatus.CONFLICT, "GROUP_NOT_PENDING",
                    "Les rôles ne peuvent plus être modifiés ainsi après l'activation.");
        }
        if (req.treasurerId() == null && req.secretaryId() == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "NO_CHANGES",
                    "Indiquez au moins un trésorier ou un secrétaire.");
        }

        // The roles as they would be after this change
        UUID newTreasurer = req.treasurerId() != null ? req.treasurerId() : g.getTreasurerId();
        UUID newSecretary = req.secretaryId() != null ? req.secretaryId() : g.getSecretaryId();

        // Each role must go to a different person, and never to the manager
        if (newTreasurer != null && newTreasurer.equals(g.getManagerId())) {
            throw new ApiException(HttpStatus.CONFLICT, "ROLE_CONFLICT",
                    "Le manager ne peut pas être trésorier.");
        }
        if (newSecretary != null && newSecretary.equals(g.getManagerId())) {
            throw new ApiException(HttpStatus.CONFLICT, "ROLE_CONFLICT",
                    "Le manager ne peut pas être secrétaire.");
        }
        if (newTreasurer != null && newTreasurer.equals(newSecretary)) {
            throw new ApiException(HttpStatus.CONFLICT, "ROLE_CONFLICT",
                    "Le trésorier et le secrétaire doivent être deux personnes différentes.");
        }

        // The person must have accepted an invitation to THIS group
        requireAcceptedMember(groupId, req.treasurerId());
        requireAcceptedMember(groupId, req.secretaryId());

        g.setTreasurerId(newTreasurer);
        g.setSecretaryId(newSecretary);
        groupRepository.save(g);
        return toResponse(g);
    }

    // ---------------------------------------------------------------
    // Members of a group (visible to its accepted members only)
    // ---------------------------------------------------------------
    @Transactional(readOnly = true)
    public List<GroupMemberResponse> listMembers(UUID callerId, UUID groupId) {

        TontineGroup g = groupRepository.findById(groupId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND,
                        "GROUP_NOT_FOUND", "Groupe introuvable"));

        // Outsiders get "not found", so they cannot even tell the group exists
        GroupMembership mine = membershipRepository
                .findByGroupIdAndMemberId(groupId, callerId).orElse(null);
        if (mine == null || !"accepted".equals(mine.getStatus())) {
            throw new ApiException(HttpStatus.NOT_FOUND, "GROUP_NOT_FOUND", "Groupe introuvable");
        }

        boolean isManager = g.getManagerId().equals(callerId);
        List<String> statuses = isManager ? List.of("invited", "accepted") : List.of("accepted");
        List<GroupMembership> rows = membershipRepository.findByGroupIdAndStatusIn(groupId, statuses);

        Map<UUID, Member> members = memberRepository
                .findAllById(rows.stream().map(GroupMembership::getMemberId).toList())
                .stream().collect(Collectors.toMap(Member::getId, m -> m));

        return rows.stream()
                .map(r -> new GroupMemberResponse(r.getMemberId(),
                        members.get(r.getMemberId()).getFullName(),
                        r.getStatus(), roleOf(g, r.getMemberId())))
                .toList();
    }

    private void requireAcceptedMember(UUID groupId, UUID memberId) {
        if (memberId == null) {
            return;
        }
        boolean ok = membershipRepository.findByGroupIdAndMemberId(groupId, memberId)
                .map(m -> "accepted".equals(m.getStatus()))
                .orElse(false);
        if (!ok) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "NOT_AN_ACCEPTED_MEMBER",
                    "Cette personne n'est pas un membre accepté du groupe.");
        }
    }

    private String roleOf(TontineGroup g, UUID memberId) {
        if (memberId.equals(g.getManagerId())) return "manager";
        if (memberId.equals(g.getTreasurerId())) return "treasurer";
        if (memberId.equals(g.getSecretaryId())) return "secretary";
        return "member";
    }

    private GroupResponse toResponse(TontineGroup g) {
        return new GroupResponse(g.getId(), g.getName(), g.getContributionAmount(),
                g.getFrequency(), g.getMaxMembers(), g.getStatus(),
                g.getManagerId(), g.getTreasurerId(), g.getSecretaryId(),
                g.getWhatsappLink(), g.getCreatedAt());
    }
}