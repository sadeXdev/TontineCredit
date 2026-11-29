package td.tontinecredit.api.service;

import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import td.tontinecredit.api.dto.request.CreateSwapRequest;
import td.tontinecredit.api.dto.response.SwapResponse;
import td.tontinecredit.api.entity.Cycle;
import td.tontinecredit.api.entity.CycleSwap;
import td.tontinecredit.api.entity.Member;
import td.tontinecredit.api.entity.TontineGroup;
import td.tontinecredit.api.exception.ApiException;
import td.tontinecredit.api.repository.CycleRepository;
import td.tontinecredit.api.repository.CycleSwapRepository;
import td.tontinecredit.api.repository.GroupMembershipRepository;
import td.tontinecredit.api.repository.MemberRepository;
import td.tontinecredit.api.repository.TontineGroupRepository;
import td.tontinecredit.api.util.FieldCryptoService;

@Service
@RequiredArgsConstructor
public class SwapService {

    private final TontineGroupRepository groupRepository;
    private final GroupMembershipRepository membershipRepository;
    private final CycleRepository cycleRepository;
    private final CycleSwapRepository swapRepository;
    private final MemberRepository memberRepository;
    private final FieldCryptoService crypto;
    private final SmsService sms;

    // ---------------------------------------------------------------
    // The manager proposes a swap between two cycles
    // ---------------------------------------------------------------
    @Transactional
    public SwapResponse requestSwap(UUID callerId, UUID groupId, CreateSwapRequest req) {

        TontineGroup g = lockGroup(groupId);

        if (!g.getManagerId().equals(callerId)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "NOT_GROUP_MANAGER",
                    "Seul le manager du groupe peut proposer un échange.");
        }
        if (!"active".equals(g.getStatus())) {
            throw new ApiException(HttpStatus.CONFLICT, "GROUP_NOT_ACTIVE",
                    "Les échanges ne sont possibles que dans un groupe actif.");
        }

        Cycle a = findCycle(groupId, req.cycleNumberA());
        Cycle b = findCycle(groupId, req.cycleNumberB());

        if (a.getId().equals(b.getId())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "SAME_CYCLE",
                    "Choisissez deux cycles différents.");
        }
        if (a.getRoundNumber() != b.getRoundNumber()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "DIFFERENT_ROUNDS",
                    "Les deux cycles doivent appartenir au même tour.");
        }
        if (!isSwappable(a) || !isSwappable(b)) {
            throw new ApiException(HttpStatus.CONFLICT, "CYCLE_LOCKED",
                    "Un des cycles est déjà terminé, verrouillé ou en litige.");
        }
        if (swapRepository.countPendingInvolving(List.of(a.getId(), b.getId())) > 0) {
            throw new ApiException(HttpStatus.CONFLICT, "SWAP_ALREADY_PENDING",
                    "Une demande d'échange est déjà en cours pour l'un de ces cycles.");
        }

        CycleSwap s = new CycleSwap();
        s.setGroupId(groupId);
        s.setCycleAId(a.getId());
        s.setCycleBId(b.getId());
        s.setMemberAId(a.getBeneficiaryId());
        s.setMemberBId(b.getBeneficiaryId());
        s.setRequestedBy(callerId);
        s.setReason(req.reason().trim());

        // If the manager is one of the two members, their side is accepted automatically
        if (a.getBeneficiaryId().equals(callerId)) s.setMemberAResponse("accepted");
        if (b.getBeneficiaryId().equals(callerId)) s.setMemberBResponse("accepted");
        swapRepository.save(s);

        if ("pending".equals(s.getMemberAResponse())) notifyMember(s.getMemberAId(), g.getName());
        if ("pending".equals(s.getMemberBResponse())) notifyMember(s.getMemberBId(), g.getName());

        return toResponses(List.of(s)).get(0);
    }

    // ---------------------------------------------------------------
    // One of the two members accepts or declines
    // ---------------------------------------------------------------
    @Transactional
    public SwapResponse respond(UUID callerId, UUID groupId, UUID swapId, boolean accept) {

        lockGroup(groupId);

        CycleSwap s = swapRepository.findById(swapId)
                .filter(x -> x.getGroupId().equals(groupId))
                .orElseThrow(this::swapNotFound);

        boolean isA = callerId.equals(s.getMemberAId());
        boolean isB = callerId.equals(s.getMemberBId());
        if (!isA && !isB) {
            throw swapNotFound();      // not involved: pretend it does not exist
        }
        if (!"pending".equals(s.getStatus())) {
            throw new ApiException(HttpStatus.CONFLICT, "SWAP_NOT_PENDING",
                    "Cette demande d'échange est déjà terminée.");
        }
        String current = isA ? s.getMemberAResponse() : s.getMemberBResponse();
        if (!"pending".equals(current)) {
            throw new ApiException(HttpStatus.CONFLICT, "ALREADY_ANSWERED",
                    "Vous avez déjà répondu à cette demande.");
        }

        String answer = accept ? "accepted" : "declined";
        if (isA) s.setMemberAResponse(answer); else s.setMemberBResponse(answer);

        if (!accept) {
            s.setStatus("declined");
            s.setResolvedAt(LocalDateTime.now());
        } else if ("accepted".equals(s.getMemberAResponse()) && "accepted".equals(s.getMemberBResponse())) {
            applySwap(s);
        }

        swapRepository.save(s);
        return toResponses(List.of(s)).get(0);
    }

    // ---------------------------------------------------------------
    // The manager withdraws a pending request
    // ---------------------------------------------------------------
    @Transactional
    public SwapResponse cancel(UUID callerId, UUID groupId, UUID swapId) {

        TontineGroup g = lockGroup(groupId);

        if (!g.getManagerId().equals(callerId)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "NOT_GROUP_MANAGER",
                    "Seul le manager du groupe peut annuler une demande.");
        }
        CycleSwap s = swapRepository.findById(swapId)
                .filter(x -> x.getGroupId().equals(groupId))
                .orElseThrow(this::swapNotFound);

        if (!"pending".equals(s.getStatus())) {
            throw new ApiException(HttpStatus.CONFLICT, "SWAP_NOT_PENDING",
                    "Cette demande d'échange est déjà terminée.");
        }
        s.setStatus("cancelled");
        s.setResolvedAt(LocalDateTime.now());
        swapRepository.save(s);
        return toResponses(List.of(s)).get(0);
    }

    // ---------------------------------------------------------------
    // History of swaps, visible to every accepted member of the group
    // ---------------------------------------------------------------
    @Transactional(readOnly = true)
    public List<SwapResponse> listForGroup(UUID callerId, UUID groupId) {
        boolean isAccepted = membershipRepository.findByGroupIdAndMemberId(groupId, callerId)
                .map(m -> "accepted".equals(m.getStatus())).orElse(false);
        if (!isAccepted) {
            throw new ApiException(HttpStatus.NOT_FOUND, "GROUP_NOT_FOUND", "Groupe introuvable");
        }
        return toResponses(swapRepository.findByGroupIdOrderByCreatedAtDesc(groupId));
    }

    // ---------------------------------------------------------------
    // Requests waiting for MY answer
    // ---------------------------------------------------------------
    @Transactional(readOnly = true)
    public List<SwapResponse> listAwaitingMyResponse(UUID callerId) {
        return toResponses(swapRepository.findAwaitingResponseFrom(callerId));
    }

    // ---------------------------------------------------------------
    // Helpers
    // ---------------------------------------------------------------
    private void applySwap(CycleSwap s) {
        Cycle a = cycleRepository.findById(s.getCycleAId()).orElse(null);
        Cycle b = cycleRepository.findById(s.getCycleBId()).orElse(null);

        // Re-check: nothing may have changed since the request was made
        boolean stillValid = a != null && b != null
                && isSwappable(a) && isSwappable(b)
                && a.getBeneficiaryId().equals(s.getMemberAId())
                && b.getBeneficiaryId().equals(s.getMemberBId());

        if (!stillValid) {
            s.setStatus("cancelled");
            s.setResolvedAt(LocalDateTime.now());
            return;
        }

        a.setBeneficiaryId(s.getMemberBId());
        b.setBeneficiaryId(s.getMemberAId());
        cycleRepository.saveAll(List.of(a, b));   // the unique rule is checked at commit

        s.setStatus("applied");
        s.setResolvedAt(LocalDateTime.now());
    }

    private TontineGroup lockGroup(UUID groupId) {
        return groupRepository.findByIdForUpdate(groupId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND,
                        "GROUP_NOT_FOUND", "Groupe introuvable"));
    }

    private Cycle findCycle(UUID groupId, int cycleNumber) {
        return cycleRepository.findByGroupIdAndCycleNumber(groupId, cycleNumber)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND,
                        "CYCLE_NOT_FOUND", "Cycle " + cycleNumber + " introuvable"));
    }

    private boolean isSwappable(Cycle c) {
        return "upcoming".equals(c.getStatus()) || "active".equals(c.getStatus());
    }

    private ApiException swapNotFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "SWAP_NOT_FOUND", "Demande introuvable");
    }

    private void notifyMember(UUID memberId, String groupName) {
        memberRepository.findById(memberId).ifPresent(m ->
                sms.send(crypto.decrypt(m.getPhoneNumber()),
                        "TontineCredit : le manager propose d'échanger votre tour dans le groupe « "
                        + groupName + " ». Ouvrez l'application pour accepter ou refuser."));
    }

    private List<SwapResponse> toResponses(List<CycleSwap> swaps) {
        Set<UUID> memberIds = new HashSet<>();
        Set<UUID> cycleIds = new HashSet<>();
        for (CycleSwap s : swaps) {
            memberIds.add(s.getMemberAId());
            memberIds.add(s.getMemberBId());
            memberIds.add(s.getRequestedBy());
            cycleIds.add(s.getCycleAId());
            cycleIds.add(s.getCycleBId());
        }
        Map<UUID, String> names = memberRepository.findAllById(memberIds).stream()
                .collect(Collectors.toMap(Member::getId, Member::getFullName));
        Map<UUID, Integer> numbers = cycleRepository.findAllById(cycleIds).stream()
                .collect(Collectors.toMap(Cycle::getId, Cycle::getCycleNumber));

        return swaps.stream()
                .map(s -> new SwapResponse(s.getId(),
                        numbers.getOrDefault(s.getCycleAId(), 0), names.getOrDefault(s.getMemberAId(), ""),
                        numbers.getOrDefault(s.getCycleBId(), 0), names.getOrDefault(s.getMemberBId(), ""),
                        names.getOrDefault(s.getRequestedBy(), ""), s.getReason(),
                        s.getMemberAResponse(), s.getMemberBResponse(),
                        s.getStatus(), s.getCreatedAt(), s.getResolvedAt()))
                .toList();
    }
}