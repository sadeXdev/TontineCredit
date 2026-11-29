package td.tontinecredit.api.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import td.tontinecredit.api.dto.request.RecordPayoutRequest;
import td.tontinecredit.api.dto.request.RespondRequest;
import td.tontinecredit.api.dto.response.PayoutResponse;
import td.tontinecredit.api.dto.response.PayoutTaskResponse;
import td.tontinecredit.api.entity.Contribution;
import td.tontinecredit.api.entity.ContributionPayment;
import td.tontinecredit.api.entity.Cycle;
import td.tontinecredit.api.entity.DistributionConfirmation;
import td.tontinecredit.api.entity.GroupMembership;
import td.tontinecredit.api.entity.Member;
import td.tontinecredit.api.entity.PotDistribution;
import td.tontinecredit.api.entity.TontineGroup;
import td.tontinecredit.api.exception.ApiException;
import td.tontinecredit.api.repository.ContributionPaymentRepository;
import td.tontinecredit.api.repository.ContributionRepository;
import td.tontinecredit.api.repository.CycleRepository;
import td.tontinecredit.api.repository.DistributionConfirmationRepository;
import td.tontinecredit.api.repository.GroupMembershipRepository;
import td.tontinecredit.api.repository.MemberRepository;
import td.tontinecredit.api.repository.PotDistributionRepository;
import td.tontinecredit.api.repository.TontineGroupRepository;
import td.tontinecredit.api.util.FieldCryptoService;
import td.tontinecredit.api.entity.Dispute;
import td.tontinecredit.api.repository.DisputeRepository;

import java.util.HashSet;
import java.util.Set;
import org.springframework.context.ApplicationEventPublisher;
import td.tontinecredit.api.event.ScoreRecalcRequested;

@Service
@RequiredArgsConstructor
public class PayoutService {

    private static final ZoneId CHAD = ZoneId.of("Africa/Ndjamena");
    private static final int MAX_BACKDATE_DAYS = 7;
    private static final int QUORUM_PERCENT = 60;
    private static final int STRICT_QUORUM_PERCENT = 75;   // when the treasurer is the recipient
    private static final int QUORUM_HOURS = 48;

    private final TontineGroupRepository groupRepository;
    private final GroupMembershipRepository membershipRepository;
    private final CycleRepository cycleRepository;
    private final ContributionRepository contributionRepository;
    private final ContributionPaymentRepository paymentRepository;
    private final PotDistributionRepository payoutRepository;
    private final DistributionConfirmationRepository confirmationRepository;
    private final MemberRepository memberRepository;
    private final FieldCryptoService crypto;
    private final SmsService sms;
    private final ApplicationEventPublisher events;
    private final DisputeRepository disputeRepository;

    // ---------------------------------------------------------------
    // STEP 1: the treasurer (or the manager, if the treasurer is the
    // recipient) records the payout. Only the recipient is notified.
    // ---------------------------------------------------------------
    @Transactional
    public PayoutResponse record(UUID callerId, UUID groupId, int cycleNumber, RecordPayoutRequest req) {

        TontineGroup g = lockGroupForMember(callerId, groupId);
        if (!"active".equals(g.getStatus())) {
            throw new ApiException(HttpStatus.CONFLICT, "GROUP_NOT_ACTIVE", "Le groupe n'est pas actif.");
        }
        Cycle cycle = findCycle(groupId, cycleNumber);
        if (!"active".equals(cycle.getStatus())) {
            throw new ApiException(HttpStatus.CONFLICT, "CYCLE_NOT_ACTIVE",
                    "Seul le cycle en cours peut faire l'objet d'une remise de cagnotte.");
        }
        if (payoutRepository.findByCycleIdAndStatusNot(cycle.getId(), "voided").isPresent()) {
            throw new ApiException(HttpStatus.CONFLICT, "PAYOUT_ALREADY_RECORDED",
                    "La remise de ce cycle est déjà enregistrée.");
        }

        UUID recipientId = cycle.getBeneficiaryId();
        boolean strict = recipientId.equals(g.getTreasurerId());
        UUID requiredRecorder = strict ? g.getManagerId() : g.getTreasurerId();
        if (!callerId.equals(requiredRecorder)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "NOT_AUTHORIZED_TO_RECORD",
                    strict ? "Le trésorier est bénéficiaire : la remise est enregistrée par le manager."
                           : "Seul le trésorier du groupe peut enregistrer la remise.");
        }

        if (memberRepository.findById(callerId).map(Member::isTreasurerBanned).orElse(false)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "TREASURER_BANNED",
                    "Ce compte n'est plus autorisé à enregistrer des opérations de trésorerie.");
        }

        LocalDate today = LocalDate.now(CHAD);
        LocalDate date = req.distributionDate() != null ? req.distributionDate() : today;
        if (date.isAfter(today) || date.isBefore(today.minusDays(MAX_BACKDATE_DAYS))) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_DISTRIBUTION_DATE",
                    "La date de remise doit être aujourd'hui ou dans les 7 derniers jours.");
        }

        // Money recorded in this cycle: you cannot hand over more than that
        List<Contribution> contributions = contributionRepository.findByCycleId(cycle.getId());
        List<ContributionPayment> payments = paymentRepository.findByContributionIdIn(
                        contributions.stream().map(Contribution::getId).toList())
                .stream().filter(p -> !p.isVoided()).toList();
        BigDecimal recorded = sum(payments);
        BigDecimal confirmed = sum(payments.stream().filter(ContributionPayment::isMemberConfirmed).toList());

        if (req.amount().compareTo(recorded) > 0) {
            throw new ApiException(HttpStatus.CONFLICT, "AMOUNT_EXCEEDS_COLLECTED",
                    "Le montant dépasse les sommes enregistrées dans ce cycle (" + plain(recorded) + " FCFA).");
        }

        // Witnesses: everybody except the recipient and the recorder
        int eligible = (int) membershipRepository.findByGroupIdAndStatus(groupId, "accepted").stream()
                .map(GroupMembership::getMemberId)
                .filter(id -> !id.equals(recipientId) && !id.equals(callerId))
                .count();
        if (eligible < 1) {
            throw new ApiException(HttpStatus.CONFLICT, "NOT_ENOUGH_WITNESSES",
                    "Il faut au moins un témoin pour valider la remise.");
        }
        int percent = strict ? STRICT_QUORUM_PERCENT : QUORUM_PERCENT;
        int required = Math.max(1, (percent * eligible + 99) / 100);   // rounded up, integers only

        PotDistribution d = new PotDistribution();
        d.setCycleId(cycle.getId());
        d.setRecipientId(recipientId);
        d.setRecordedBy(callerId);
        d.setAmount(req.amount());
        d.setExpectedAmount(cycle.getPotAmount());
        d.setConfirmedCollected(confirmed);
        d.setDistributionDate(date);
        d.setQuorumEligible(eligible);
        d.setQuorumRequired(required);
        payoutRepository.save(d);

        // Frozen: no more payments, voids or swaps on this cycle
        cycle.setStatus("locked");
        cycleRepository.save(cycle);

        // Recipient only. Nobody else hears about it yet.
        notify(List.of(recipientId),
                "TontineCredit : votre trésorier a enregistré que vous avez reçu "
                + plain(req.amount()) + " FCFA (cycle " + cycleNumber + ", groupe « " + g.getName()
                + " »). L'avez-vous reçu ? Répondez dans l'application.");

        return toResponse(d, cycle);
    }

    // ---------------------------------------------------------------
    // STEP 2: the recipient answers first
    // ---------------------------------------------------------------
    @Transactional
    public PayoutResponse respondAsRecipient(UUID callerId, UUID groupId, int cycleNumber, RespondRequest req) {

        TontineGroup g = lockGroupForMember(callerId, groupId);
        Cycle cycle = findCycle(groupId, cycleNumber);
        PotDistribution d = findPayout(cycle);

        if (!d.getRecipientId().equals(callerId)) {
            throw payoutNotFound();          // not the recipient: it does not exist for you
        }
        if (!"awaiting_recipient".equals(d.getStatus())) {
            throw new ApiException(HttpStatus.CONFLICT, "ALREADY_ANSWERED",
                    "Vous avez déjà répondu à cette demande.");
        }

        if (Boolean.TRUE.equals(req.confirmed())) {
            LocalDateTime now = LocalDateTime.now();
            d.setRecipientConfirmed(true);
            d.setRecipientConfirmedAt(now);
            d.setStatus("awaiting_quorum");
            d.setQuorumDeadline(now.plusHours(QUORUM_HOURS));
            payoutRepository.save(d);

            // The quorum opens only now
            notify(witnessIds(groupId, d),
                    "TontineCredit : " + nameOf(d.getRecipientId()) + " confirme avoir reçu "
                    + plain(d.getAmount()) + " FCFA (cycle " + cycleNumber + ", groupe « " + g.getName()
                    + " »). Confirmez dans l'application. Délai : 48 h.");
        } else {
            String reason = requireReason(req.reason());
            d.setRecipientComment(reason);
            payoutRepository.save(d);
            markDisputed(g, cycle, d, callerId, reason);
        }
        return toResponse(d, cycle);
    }

    // ---------------------------------------------------------------
    // STEP 3: the witnesses confirm or dispute
    // ---------------------------------------------------------------
    @Transactional
    public PayoutResponse respondAsWitness(UUID callerId, UUID groupId, int cycleNumber, RespondRequest req) {

        TontineGroup g = lockGroupForMember(callerId, groupId);
        Cycle cycle = findCycle(groupId, cycleNumber);
        PotDistribution d = findPayout(cycle);

        if (!"awaiting_quorum".equals(d.getStatus())) {
            throw new ApiException(HttpStatus.CONFLICT, "QUORUM_NOT_OPEN",
                    "Cette remise n'attend pas de confirmation de témoin.");
        }
        if (callerId.equals(d.getRecipientId()) || callerId.equals(d.getRecordedBy())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "NOT_A_WITNESS",
                    "Le bénéficiaire et la personne qui a enregistré la remise ne peuvent pas la valider.");
        }
        if (confirmationRepository.existsByDistributionIdAndMemberId(d.getId(), callerId)) {
            throw new ApiException(HttpStatus.CONFLICT, "ALREADY_ANSWERED",
                    "Vous avez déjà répondu.");
        }

        boolean confirm = Boolean.TRUE.equals(req.confirmed());
        DistributionConfirmation c = new DistributionConfirmation();
        c.setDistributionId(d.getId());
        c.setMemberId(callerId);
        c.setResponse(confirm ? "confirmed" : "disputed");
        c.setComment(confirm ? null : requireReason(req.reason()));
        confirmationRepository.save(c);

        if (!confirm) {
            markDisputed(g, cycle, d, callerId, c.getComment());
        } else if (confirmationRepository.countByDistributionIdAndResponse(d.getId(), "confirmed")
                >= d.getQuorumRequired()) {
            complete(g, cycle, d);
        }
        return toResponse(d, cycle);
    }

    // ---------------------------------------------------------------
    // View the payout. Until the recipient has answered, only the
    // recipient, the recorder, the manager and the treasurer can see it.
    // ---------------------------------------------------------------
    @Transactional(readOnly = true)
    public PayoutResponse get(UUID callerId, UUID groupId, int cycleNumber) {

        TontineGroup g = requireAcceptedMember(callerId, groupId);
        Cycle cycle = findCycle(groupId, cycleNumber);
        PotDistribution d = findPayout(cycle);

        boolean privileged = callerId.equals(d.getRecipientId()) || callerId.equals(d.getRecordedBy())
                || callerId.equals(g.getManagerId()) || callerId.equals(g.getTreasurerId());
        if ("awaiting_recipient".equals(d.getStatus()) && !privileged) {
            throw payoutNotFound();
        }
        return toResponse(d, cycle);
    }

    // ---------------------------------------------------------------
    // What is waiting for ME: "did you receive it?" and "do you acknowledge it?"
    // ---------------------------------------------------------------
    @Transactional(readOnly = true)
    public List<PayoutTaskResponse> myTasks(UUID callerId) {

        List<PotDistribution> asRecipient = payoutRepository
                .findByRecipientIdAndStatus(callerId, "awaiting_recipient");
        List<PotDistribution> asWitness = payoutRepository.findWitnessTasks(callerId);

        List<PotDistribution> all = new java.util.ArrayList<>(asRecipient);
        all.addAll(asWitness);
        if (all.isEmpty()) {
            return List.of();
        }

        Map<UUID, Cycle> cycles = cycleRepository
                .findAllById(all.stream().map(PotDistribution::getCycleId).collect(Collectors.toSet()))
                .stream().collect(Collectors.toMap(Cycle::getId, c -> c));
        Map<UUID, TontineGroup> groups = groupRepository
                .findAllById(cycles.values().stream().map(Cycle::getGroupId).collect(Collectors.toSet()))
                .stream().collect(Collectors.toMap(TontineGroup::getId, x -> x));

        return all.stream().map(d -> {
            Cycle c = cycles.get(d.getCycleId());
            TontineGroup g = groups.get(c.getGroupId());
            String type = asRecipient.contains(d) ? "recipient" : "witness";
            return new PayoutTaskResponse(g.getId(), g.getName(), c.getCycleNumber(), type,
                    d.getAmount(), nameOf(d.getRecipientId()));
        }).toList();
    }

    // ---------------------------------------------------------------
    // Outcomes
    // ---------------------------------------------------------------
    private void markDisputed(TontineGroup g, Cycle cycle, PotDistribution d,
                              UUID openedBy, String reason) {
        d.setStatus("disputed");
        cycle.setStatus("disputed");
        payoutRepository.save(d);
        cycleRepository.save(cycle);

        // The case file for the admin
        Dispute dp = new Dispute();
        dp.setDistributionId(d.getId());
        dp.setOpenedBy(openedBy);          // null = opened by the system (deadline)
        dp.setReason(reason);
        disputeRepository.save(dp);

        List<UUID> everyone = membershipRepository.findByGroupIdAndStatus(g.getId(), "accepted").stream()
                .map(GroupMembership::getMemberId).toList();
        notify(everyone, "TontineCredit : un litige a été ouvert sur le cycle " + cycle.getCycleNumber()
                + " du groupe « " + g.getName() + " ». Aucune mise à jour de score tant qu'il n'est pas résolu.");
    }

    // ---------------------------------------------------------------
    // The 48-hour deadline: payouts that never reached their quorum
    // ---------------------------------------------------------------
    @Transactional(readOnly = true)
    public List<UUID> findStalledIds() {
        return payoutRepository.findStalledIds(LocalDateTime.now());
    }

    @Transactional
    public void expireOne(UUID distributionId) {
        UUID groupId = payoutRepository.findGroupIdById(distributionId).orElse(null);
        if (groupId == null) {
            return;
        }
        TontineGroup g = groupRepository.findByIdForUpdate(groupId).orElse(null);
        if (g == null) {
            return;
        }
        // Read AFTER taking the lock: someone may have completed it in the meantime
        PotDistribution d = payoutRepository.findById(distributionId).orElse(null);
        if (d == null || !"awaiting_quorum".equals(d.getStatus())
                || d.getQuorumDeadline() == null
                || d.getQuorumDeadline().isAfter(LocalDateTime.now())) {
            return;
        }
        Cycle cycle = cycleRepository.findById(d.getCycleId()).orElseThrow();
        markDisputed(g, cycle, d, null, "Quorum non atteint dans les 48 heures.");
    }

    private void complete(TontineGroup g, Cycle cycle, PotDistribution d) {
        d.setStatus("completed");
        d.setQuorumReached(true);
        d.setCompletedAt(LocalDateTime.now());
        payoutRepository.save(d);

        cycle.setStatus("completed");
        cycleRepository.save(cycle);

        // Nothing paid at all becomes "missed". Partial payments stay "partial".
        contributionRepository.findByCycleId(cycle.getId()).stream()
                .filter(k -> "pending".equals(k.getStatus()))
                .forEach(k -> {
                    k.setStatus("missed");
                    contributionRepository.save(k);
                });

        // Everyone who owed this cycle, plus whoever recorded the payout, gets a new score
        Set<UUID> affected = new HashSet<>();
        contributionRepository.findByCycleId(cycle.getId()).forEach(k -> affected.add(k.getMemberId()));
        affected.add(d.getRecordedBy());
        events.publishEvent(new ScoreRecalcRequested(affected));

        // The next cycle opens
        cycleRepository.findByGroupIdAndCycleNumber(g.getId(), cycle.getCycleNumber() + 1)
                .filter(next -> "upcoming".equals(next.getStatus()))
                .ifPresent(next -> {
                    next.setStatus("active");
                    cycleRepository.save(next);
                });
    }

    // ---------------------------------------------------------------
    // Helpers
    // ---------------------------------------------------------------
    private List<UUID> witnessIds(UUID groupId, PotDistribution d) {
        return membershipRepository.findByGroupIdAndStatus(groupId, "accepted").stream()
                .map(GroupMembership::getMemberId)
                .filter(id -> !id.equals(d.getRecipientId()) && !id.equals(d.getRecordedBy()))
                .toList();
    }

    private String requireReason(String reason) {
        if (reason == null || reason.trim().length() < 5) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "REASON_REQUIRED",
                    "Une raison d'au moins 5 caractères est obligatoire pour contester.");
        }
        return reason.trim();
    }

    /** Outsiders get "not found": they cannot even tell the group exists. */
    private TontineGroup requireAcceptedMember(UUID callerId, UUID groupId) {
        TontineGroup g = groupRepository.findById(groupId).orElse(null);
        boolean ok = g != null && membershipRepository.findByGroupIdAndMemberId(groupId, callerId)
                .map(m -> "accepted".equals(m.getStatus())).orElse(false);
        if (!ok) {
            throw new ApiException(HttpStatus.NOT_FOUND, "GROUP_NOT_FOUND", "Groupe introuvable");
        }
        return g;
    }

    /** Same check, but the group row is locked: all payout actions of a group run one at a time. */
    private TontineGroup lockGroupForMember(UUID callerId, UUID groupId) {
        requireAcceptedMember(callerId, groupId);
        return groupRepository.findByIdForUpdate(groupId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "GROUP_NOT_FOUND", "Groupe introuvable"));
    }

    private Cycle findCycle(UUID groupId, int cycleNumber) {
        return cycleRepository.findByGroupIdAndCycleNumber(groupId, cycleNumber)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND,
                        "CYCLE_NOT_FOUND", "Cycle " + cycleNumber + " introuvable"));
    }

    private PotDistribution findPayout(Cycle cycle) {
        return payoutRepository.findByCycleIdAndStatusNot(cycle.getId(), "voided")
                .orElseThrow(this::payoutNotFound);
    }

    private ApiException payoutNotFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "PAYOUT_NOT_FOUND", "Remise introuvable");
    }

    private BigDecimal sum(List<ContributionPayment> payments) {
        return payments.stream().map(ContributionPayment::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private String plain(BigDecimal v) {
        return v.stripTrailingZeros().toPlainString();
    }

    private String nameOf(UUID memberId) {
        return memberRepository.findById(memberId).map(Member::getFullName).orElse("");
    }

    private void notify(Collection<UUID> memberIds, String message) {
        memberRepository.findAllById(memberIds)
                .forEach(m -> sms.send(crypto.decrypt(m.getPhoneNumber()), message));
    }

    private PayoutResponse toResponse(PotDistribution d, Cycle cycle) {
        List<DistributionConfirmation> answers = confirmationRepository.findByDistributionId(d.getId());
        long confirmed = answers.stream().filter(a -> "confirmed".equals(a.getResponse())).count();
        long disputes = answers.stream().filter(a -> "disputed".equals(a.getResponse())).count();
        BigDecimal shortfall = d.getExpectedAmount().subtract(d.getAmount()).max(BigDecimal.ZERO);

        return new PayoutResponse(cycle.getCycleNumber(), d.getStatus(), nameOf(d.getRecipientId()),
                d.getAmount(), d.getExpectedAmount(), d.getConfirmedCollected(), shortfall,
                d.getAmount().compareTo(d.getConfirmedCollected()) > 0, d.getDistributionDate(),
                d.isRecipientConfirmed(), d.getQuorumEligible(), d.getQuorumRequired(),
                confirmed, disputes, d.getQuorumDeadline(), d.getCompletedAt(), d.getRecipientComment());
    }
}