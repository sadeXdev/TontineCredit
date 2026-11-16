package td.tontinecredit.api.service;

import java.time.LocalDateTime;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import td.tontinecredit.api.dto.request.CreateGroupRequest;
import td.tontinecredit.api.dto.response.GroupResponse;
import td.tontinecredit.api.entity.GroupMembership;
import td.tontinecredit.api.entity.TontineGroup;
import td.tontinecredit.api.exception.ApiException;
import td.tontinecredit.api.repository.GroupMembershipRepository;
import td.tontinecredit.api.repository.TontineGroupRepository;

@Service
@RequiredArgsConstructor
public class GroupService {

    private static final int MAX_PENDING_GROUPS_PER_MEMBER = 3;

    private final TontineGroupRepository groupRepository;
    private final GroupMembershipRepository membershipRepository;

    @Transactional
    public GroupResponse createGroup(UUID creatorId, CreateGroupRequest req) {

        // 1. Anti-flood rule: max 3 pending groups per person
        long pending = groupRepository.countByCreatedByAndStatus(creatorId, "pending");
        if (pending >= MAX_PENDING_GROUPS_PER_MEMBER) {
            throw new ApiException(HttpStatus.CONFLICT, "TOO_MANY_PENDING_GROUPS",
                    "Vous avez déjà 3 groupes en attente d'activation.");
        }

        // 2. Create the group: the creator is the manager,
        //    treasurer and secretary are chosen later
        TontineGroup g = new TontineGroup();
        g.setName(req.name().trim());
        g.setCreatedBy(creatorId);
        g.setManagerId(creatorId);
        g.setContributionAmount(req.contributionAmount());
        g.setFrequency(req.frequency());
        g.setMaxMembers(req.maxMembers());
        g.setWhatsappLink(req.whatsappLink());
        groupRepository.save(g);

        // 3. The creator is the first member, already accepted
        GroupMembership m = new GroupMembership();
        m.setGroupId(g.getId());
        m.setMemberId(creatorId);
        m.setStatus("accepted");
        m.setInvitationAcceptedAt(LocalDateTime.now());
        membershipRepository.save(m);

        return toResponse(g);
    }

    private GroupResponse toResponse(TontineGroup g) {
        return new GroupResponse(g.getId(), g.getName(), g.getContributionAmount(),
                g.getFrequency(), g.getMaxMembers(), g.getStatus(),
                g.getManagerId(), g.getTreasurerId(), g.getSecretaryId(),
                g.getWhatsappLink(), g.getCreatedAt());
    }
}