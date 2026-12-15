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
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Set;
import td.tontinecredit.api.dto.request.SetRotationRequest;
import td.tontinecredit.api.dto.response.RotationEntryResponse;
import td.tontinecredit.api.dto.response.RotationResponse;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Objects;
import java.util.stream.IntStream;
import td.tontinecredit.api.dto.request.ActivateGroupRequest;
import td.tontinecredit.api.dto.response.CycleResponse;
import td.tontinecredit.api.entity.Cycle;
import td.tontinecredit.api.repository.CycleRepository;
import td.tontinecredit.api.entity.Contribution;
import td.tontinecredit.api.repository.ContributionRepository;

@Service
@RequiredArgsConstructor
public class GroupService {

    private static final int MAX_PENDING_GROUPS_PER_MEMBER = 3;

    private final TontineGroupRepository groupRepository;
    private final GroupMembershipRepository membershipRepository;
    private final MemberRepository memberRepository;
    private final FieldCryptoService crypto;
    private final SmsService sms;
    private final CycleRepository cycleRepository;
    private final ContributionRepository contributionRepository;
    private final PhoneInvitationService phoneInvitationService;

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

        // The daily limit counts every invitation, registered number or not
        phoneInvitationService.enforceManagerQuota(callerId);

        // Invitations waiting for a registration also take a seat
        long seatsTaken = membershipRepository
                .countByGroupIdAndStatusIn(groupId, List.of("invited", "accepted"))
                + phoneInvitationService.countWaiting(groupId);
        if (seatsTaken >= g.getMaxMembers()) {
            throw new ApiException(HttpStatus.CONFLICT, "GROUP_FULL",
                    "Le groupe a atteint son nombre maximum de membres.");
        }

        String phone = phoneNumber.trim();
        Member invitee = memberRepository.findByPhoneHash(crypto.hash(phone)).orElse(null);
        String managerName = memberRepository.findById(callerId)
                .map(Member::getFullName).orElse("Un membre");

        // Not registered yet: the invitation waits until the person registers
        if (invitee == null) {
            phoneInvitationService.inviteUnregistered(g, callerId, managerName, phone);
            return;
        }

        // These two answers reveal nothing: it is the caller's own phone, or a person the
        // manager already invited and can see in the member list. Any other number, registered
        // or not, still gets the same neutral answer.
        if (invitee.getId().equals(callerId)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "CANNOT_INVITE_YOURSELF",
                    "Vous ne pouvez pas vous inviter vous-même : vous êtes déjà le manager.");
        }
        if (membershipRepository.existsByGroupIdAndMemberId(groupId, invitee.getId())) {
            throw new ApiException(HttpStatus.CONFLICT, "ALREADY_IN_GROUP",
                    "Cette personne a déjà été invitée ou a déjà répondu à une invitation pour ce groupe.");
        }

        GroupMembership m = new GroupMembership();
        m.setGroupId(groupId);
        m.setMemberId(invitee.getId());
        m.setStatus("invited");
        membershipRepository.save(m);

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

        if (req.treasurerId() != null && memberRepository.findById(req.treasurerId())
                .map(Member::isTreasurerBanned).orElse(false)) {
            throw new ApiException(HttpStatus.CONFLICT, "TREASURER_BANNED",
                    "Cette personne ne peut plus être trésorier.");
        }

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

    // ---------------------------------------------------------------
    // The manager activates the group: checks everything, creates the cycles
    // ---------------------------------------------------------------
    @Transactional
    public GroupResponse activate(UUID callerId, UUID groupId, ActivateGroupRequest req) {

        TontineGroup g = groupRepository.findByIdForUpdate(groupId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND,
                        "GROUP_NOT_FOUND", "Groupe introuvable"));

        if (!g.getManagerId().equals(callerId)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "NOT_GROUP_MANAGER",
                    "Seul le manager du groupe peut l'activer.");
        }
        if (!"pending".equals(g.getStatus())) {
            throw new ApiException(HttpStatus.CONFLICT, "GROUP_NOT_PENDING",
                    "Ce groupe est déjà activé ou fermé.");
        }

        // 1. At least 3 accepted members
        List<GroupMembership> accepted = membershipRepository.findByGroupIdAndStatus(groupId, "accepted");
        int n = accepted.size();
        if (n < 3) {
            throw new ApiException(HttpStatus.CONFLICT, "NOT_ENOUGH_MEMBERS",
                    "Au moins 3 membres doivent avoir accepté leur invitation.");
        }

        // 2. Treasurer and secretary chosen, and still accepted members
        if (g.getTreasurerId() == null || g.getSecretaryId() == null) {
            throw new ApiException(HttpStatus.CONFLICT, "ROLES_MISSING",
                    "Le trésorier et le secrétaire doivent être désignés.");
        }
        requireAcceptedMember(groupId, g.getTreasurerId());
        requireAcceptedMember(groupId, g.getSecretaryId());

        // 3. Vouching satisfied: admin approval or an organic voucher
        boolean vouched =
                ("admin_verified".equals(g.getVouchingType()) && g.getVerifiedBy() != null)
             || ("organic".equals(g.getVouchingType()) && g.getVoucherId() != null);
        if (!vouched) {
            throw new ApiException(HttpStatus.CONFLICT, "VOUCHING_REQUIRED",
                    "Le groupe doit d'abord être approuvé par un administrateur.");
        }

        // 4. The pot order covers every accepted member: positions are exactly 1..n
        Set<Integer> positions = accepted.stream()
                .map(GroupMembership::getRotationPosition)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        boolean orderComplete = positions.size() == n
                && IntStream.rangeClosed(1, n).allMatch(positions::contains);
        if (!orderComplete) {
            throw new ApiException(HttpStatus.CONFLICT, "ROTATION_INCOMPLETE",
                    "L'ordre de passage doit couvrir tous les membres. Définissez-le à nouveau.");
        }

        // 5. First due date: today or later, within 90 days
        LocalDate today = LocalDate.now(ZoneId.of("Africa/Ndjamena"));
        LocalDate first = req.firstCycleDate();
        if (first.isBefore(today) || first.isAfter(today.plusDays(90))) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_START_DATE",
                    "La date du premier cycle doit être comprise entre aujourd'hui et 90 jours.");
        }

        // 6. One cycle per member, in pot order. Everyone pays, the beneficiary included.
        BigDecimal pot = g.getContributionAmount().multiply(BigDecimal.valueOf(n));
        List<GroupMembership> ordered = accepted.stream()
                .sorted(Comparator.comparing(GroupMembership::getRotationPosition))
                .toList();

        List<Cycle> cycles = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            Cycle c = new Cycle();
            c.setGroupId(groupId);
            c.setRoundNumber(1);
            c.setCycleNumber(i + 1);
            c.setBeneficiaryId(ordered.get(i).getMemberId());
            c.setDueDate(dueDate(first, g.getFrequency(), i));
            c.setPotAmount(pot);
            c.setStatus(i == 0 ? "active" : "upcoming");
            cycles.add(c);
        }
        cycleRepository.saveAll(cycles);

            // One contribution to pay per member per cycle
        List<Contribution> contributions = new ArrayList<>();
        for (Cycle c : cycles) {
            for (GroupMembership m : accepted) {
                Contribution k = new Contribution();
                k.setCycleId(c.getId());
                k.setMemberId(m.getMemberId());
                k.setAmount(g.getContributionAmount());
                k.setDueDate(c.getDueDate());
                contributions.add(k);
            }
        }
        contributionRepository.saveAll(contributions);

        g.setStatus("active");
        groupRepository.save(g);
        return toResponse(g);
    }

    // ---------------------------------------------------------------
    // Any accepted member can see the cycles
    // ---------------------------------------------------------------
    @Transactional(readOnly = true)
    public List<CycleResponse> listCycles(UUID callerId, UUID groupId) {

        boolean isAccepted = membershipRepository.findByGroupIdAndMemberId(groupId, callerId)
                .map(m -> "accepted".equals(m.getStatus())).orElse(false);
        if (!isAccepted) {
            throw new ApiException(HttpStatus.NOT_FOUND, "GROUP_NOT_FOUND", "Groupe introuvable");
        }

        List<Cycle> cycles = cycleRepository.findByGroupIdOrderByCycleNumberAsc(groupId);
        Map<UUID, String> names = memberRepository
                .findAllById(cycles.stream().map(Cycle::getBeneficiaryId).distinct().toList())
                .stream().collect(Collectors.toMap(Member::getId, Member::getFullName));

        return cycles.stream()
                .map(c -> new CycleResponse(c.getCycleNumber(), c.getRoundNumber(),
                        c.getBeneficiaryId(), names.getOrDefault(c.getBeneficiaryId(), ""),
                        c.getDueDate(), c.getPotAmount(), c.getStatus()))
                .toList();
    }

    private LocalDate dueDate(LocalDate first, String frequency, int index) {
        return switch (frequency) {
            case "weekly" -> first.plusWeeks(index);
            case "biweekly" -> first.plusWeeks(2L * index);
            default -> first.plusMonths(index);   // monthly: always counted from the first date
        };
    }

    // ---------------------------------------------------------------
    // The manager sets the pot order (manual list or random draw)
    // ---------------------------------------------------------------
    @Transactional
    public RotationResponse setRotation(UUID callerId, UUID groupId, SetRotationRequest req) {

        TontineGroup g = groupRepository.findByIdForUpdate(groupId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND,
                        "GROUP_NOT_FOUND", "Groupe introuvable"));

        if (!g.getManagerId().equals(callerId)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "NOT_GROUP_MANAGER",
                    "Seul le manager du groupe peut définir l'ordre de passage.");
        }
        if (!"pending".equals(g.getStatus())) {
            throw new ApiException(HttpStatus.CONFLICT, "GROUP_NOT_PENDING",
                    "L'ordre ne peut plus être défini ainsi après l'activation.");
        }

        List<GroupMembership> accepted = membershipRepository.findByGroupIdAndStatus(groupId, "accepted");
        Set<UUID> acceptedIds = accepted.stream()
                .map(GroupMembership::getMemberId).collect(Collectors.toSet());

        List<UUID> order;
        if (Boolean.TRUE.equals(req.random())) {
            order = new ArrayList<>(acceptedIds);
            Collections.shuffle(order, new SecureRandom());
        } else {
            order = req.memberIds();
            // Every accepted member exactly once, nobody else
            if (order == null
                    || order.size() != acceptedIds.size()
                    || new HashSet<>(order).size() != order.size()
                    || !acceptedIds.containsAll(order)) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_ROTATION",
                        "La liste doit contenir chaque membre accepté exactement une fois.");
            }
        }

        for (GroupMembership m : accepted) {
            m.setRotationPosition(order.indexOf(m.getMemberId()) + 1);
        }
        membershipRepository.saveAll(accepted);

        return buildRotation(g, accepted);
    }

    // ---------------------------------------------------------------
    // Any accepted member can see the order
    // ---------------------------------------------------------------
    @Transactional(readOnly = true)
    public RotationResponse getRotation(UUID callerId, UUID groupId) {

        TontineGroup g = groupRepository.findById(groupId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND,
                        "GROUP_NOT_FOUND", "Groupe introuvable"));

        // Outsiders get "not found": they cannot even tell the group exists
        boolean isAccepted = membershipRepository.findByGroupIdAndMemberId(groupId, callerId)
                .map(m -> "accepted".equals(m.getStatus())).orElse(false);
        if (!isAccepted) {
            throw new ApiException(HttpStatus.NOT_FOUND, "GROUP_NOT_FOUND", "Groupe introuvable");
        }

        List<GroupMembership> accepted = membershipRepository.findByGroupIdAndStatus(groupId, "accepted");
        return buildRotation(g, accepted);
    }

    private RotationResponse buildRotation(TontineGroup g, List<GroupMembership> accepted) {
        Map<UUID, String> names = memberRepository
                .findAllById(accepted.stream().map(GroupMembership::getMemberId).toList())
                .stream().collect(Collectors.toMap(Member::getId, Member::getFullName));

        List<RotationEntryResponse> entries = accepted.stream()
                .filter(m -> m.getRotationPosition() != null)
                .sorted(Comparator.comparing(GroupMembership::getRotationPosition))
                .map(m -> new RotationEntryResponse(m.getRotationPosition(), m.getMemberId(),
                        names.getOrDefault(m.getMemberId(), ""), roleOf(g, m.getMemberId())))
                .toList();

        boolean complete = entries.size() == accepted.size() && !accepted.isEmpty();
        return new RotationResponse(g.getStatus(), complete, entries);
    }

    private GroupResponse toResponse(TontineGroup g) {
        return new GroupResponse(g.getId(), g.getName(), g.getContributionAmount(),
                g.getFrequency(), g.getMaxMembers(), g.getStatus(),
                g.getManagerId(), g.getTreasurerId(), g.getSecretaryId(),
                g.getWhatsappLink(), g.getCreatedAt());
    }
}