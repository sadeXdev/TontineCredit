package td.tontinecredit.api.service;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import td.tontinecredit.api.dto.response.PendingPhoneInvitationResponse;
import td.tontinecredit.api.entity.GroupMembership;
import td.tontinecredit.api.entity.GroupPhoneInvitation;
import td.tontinecredit.api.entity.Member;
import td.tontinecredit.api.entity.TontineGroup;
import td.tontinecredit.api.exception.ApiException;
import td.tontinecredit.api.repository.GroupMembershipRepository;
import td.tontinecredit.api.repository.GroupPhoneInvitationRepository;
import td.tontinecredit.api.repository.TontineGroupRepository;
import td.tontinecredit.api.util.FieldCryptoService;

@Slf4j
@Service
@RequiredArgsConstructor
public class PhoneInvitationService {

    private static final int VALID_DAYS = 30;
    private static final int MAX_INVITATIONS_PER_MANAGER_PER_DAY = 30;
    private static final int MAX_SMS_PER_PHONE_PER_DAY = 3;

    private final GroupPhoneInvitationRepository repository;
    private final GroupMembershipRepository membershipRepository;
    private final TontineGroupRepository groupRepository;
    private final FieldCryptoService crypto;
    private final SmsService sms;
    private final StringRedisTemplate redis;

    // ---------------------------------------------------------------
    // Used by GroupService.invite
    // ---------------------------------------------------------------

    /** Counts EVERY invitation of the day, registered number or not, so the limit leaks nothing. */
    public void enforceManagerQuota(UUID managerId) {
        String key = "invite:quota:manager:" + managerId + ":" + LocalDate.now();
        Long n = redis.opsForValue().increment(key);
        if (n != null && n == 1L) {
            redis.expire(key, Duration.ofDays(1));
        }
        if (n != null && n > MAX_INVITATIONS_PER_MANAGER_PER_DAY) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "TOO_MANY_INVITATIONS",
                    "Limite quotidienne d'invitations atteinte.");
        }
    }

    /** Waiting invitations also take a seat in the group. */
    public long countWaiting(UUID groupId) {
        return repository.countByGroupIdAndStatusAndExpiresAtAfter(groupId, "waiting", LocalDateTime.now());
    }

    @Transactional
    public void inviteUnregistered(TontineGroup g, UUID managerId, String managerName, String phone) {
        String hash = crypto.hash(phone);
        LocalDateTime now = LocalDateTime.now();

        Optional<GroupPhoneInvitation> existing =
                repository.findByGroupIdAndPhoneHashAndStatus(g.getId(), hash, "waiting");
        if (existing.isPresent()) {
            if (existing.get().getExpiresAt().isAfter(now)) {
                return;                                  // already waiting: nothing to do, say nothing
            }
            existing.get().setStatus("expired");
            existing.get().setResolvedAt(now);
            repository.saveAndFlush(existing.get());     // frees the slot for a new invitation
        }

        GroupPhoneInvitation inv = new GroupPhoneInvitation();
        inv.setGroupId(g.getId());
        inv.setPhoneHash(hash);
        inv.setPhoneNumber(crypto.encrypt(phone));
        inv.setInvitedBy(managerId);
        inv.setCreatedAt(now);
        inv.setExpiresAt(now.plusDays(VALID_DAYS));
        repository.save(inv);

        // Nobody gets more than 3 invitation SMS a day, whoever sends them
        String key = "invite:sms:phone:" + hash + ":" + LocalDate.now();
        Long n = redis.opsForValue().increment(key);
        if (n != null && n == 1L) {
            redis.expire(key, Duration.ofDays(1));
        }
        if (n != null && n <= MAX_SMS_PER_PHONE_PER_DAY) {
            sms.send(phone, "TontineCredit : " + managerName + " vous invite à rejoindre le groupe « "
                    + g.getName() + " ». Installez l'application et inscrivez-vous avec ce numéro "
                    + "pour répondre. L'invitation est valable " + VALID_DAYS + " jours.");
        }
    }

    // ---------------------------------------------------------------
    // Used by MemberService.register, right after the new member is saved
    // ---------------------------------------------------------------
    @Transactional
    public void convertForNewMember(Member member) {
        LocalDateTime now = LocalDateTime.now();
        for (GroupPhoneInvitation inv : repository.findByPhoneHashAndStatus(member.getPhoneHash(), "waiting")) {

            if (inv.getExpiresAt().isBefore(now)) {
                close(inv, "expired", now);
                continue;
            }
            TontineGroup g = groupRepository.findById(inv.getGroupId()).orElse(null);
            if (g == null || !"pending".equals(g.getStatus())) {
                close(inv, "cancelled", now);
                continue;
            }
            // The person still has to accept: this only puts the invitation in their list
            if (!membershipRepository.existsByGroupIdAndMemberId(g.getId(), member.getId())) {
                GroupMembership gm = new GroupMembership();
                gm.setGroupId(g.getId());
                gm.setMemberId(member.getId());
                gm.setStatus("invited");
                membershipRepository.save(gm);
            }
            inv.setMemberId(member.getId());
            close(inv, "converted", now);
        }
    }

    // ---------------------------------------------------------------
    // The manager's view of invitations still waiting for a registration
    // ---------------------------------------------------------------
    @Transactional(readOnly = true)
    public List<PendingPhoneInvitationResponse> listWaiting(UUID callerId, UUID groupId) {
        TontineGroup g = managerGroup(callerId, groupId, false);
        if (!"pending".equals(g.getStatus())) {
            return List.of();
        }
        return repository.findByGroupIdAndStatusAndExpiresAtAfterOrderByCreatedAtAsc(
                        groupId, "waiting", LocalDateTime.now()).stream()
                .map(i -> new PendingPhoneInvitationResponse(i.getId(), mask(crypto.decrypt(i.getPhoneNumber())),
                        i.getCreatedAt(), i.getExpiresAt()))
                .toList();
    }

    @Transactional
    public void cancel(UUID callerId, UUID groupId, UUID invitationId) {
        managerGroup(callerId, groupId, true);
        GroupPhoneInvitation inv = repository.findByIdAndGroupId(invitationId, groupId)
                .filter(i -> "waiting".equals(i.getStatus()))
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "INVITATION_NOT_FOUND",
                        "Invitation introuvable"));
        close(inv, "cancelled", LocalDateTime.now());
    }

    // ---------------------------------------------------------------
    // Helpers
    // ---------------------------------------------------------------
    private void close(GroupPhoneInvitation inv, String status, LocalDateTime now) {
        inv.setStatus(status);
        inv.setResolvedAt(now);
        repository.save(inv);
    }

    // Outsiders get 404, group members who are not the manager get 403
    private TontineGroup managerGroup(UUID callerId, UUID groupId, boolean lock) {
        TontineGroup g = (lock ? groupRepository.findByIdForUpdate(groupId) : groupRepository.findById(groupId))
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "GROUP_NOT_FOUND",
                        "Groupe introuvable"));
        if (g.getManagerId().equals(callerId)) {
            return g;
        }
        boolean isMember = membershipRepository.findByGroupIdAndMemberId(groupId, callerId)
                .map(m -> "accepted".equals(m.getStatus())).orElse(false);
        if (isMember) {
            throw new ApiException(HttpStatus.FORBIDDEN, "NOT_GROUP_MANAGER",
                    "Seul le manager du groupe peut faire cela.");
        }
        throw new ApiException(HttpStatus.NOT_FOUND, "GROUP_NOT_FOUND", "Groupe introuvable");
    }

    private String mask(String phone) {
        String digits = phone.replaceAll("\\s", "");
        int keep = Math.min(3, digits.length());
        return "*".repeat(Math.max(0, digits.length() - keep)) + digits.substring(digits.length() - keep);
    }
}