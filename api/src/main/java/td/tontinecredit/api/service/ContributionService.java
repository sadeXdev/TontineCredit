package td.tontinecredit.api.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Comparator;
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
import td.tontinecredit.api.dto.request.RecordContributionRequest;
import td.tontinecredit.api.dto.response.AwaitingConfirmationResponse;
import td.tontinecredit.api.dto.response.ContributionResponse;
import td.tontinecredit.api.dto.response.PaymentResponse;
import td.tontinecredit.api.entity.Contribution;
import td.tontinecredit.api.entity.ContributionPayment;
import td.tontinecredit.api.entity.Cycle;
import td.tontinecredit.api.entity.Member;
import td.tontinecredit.api.entity.TontineGroup;
import td.tontinecredit.api.exception.ApiException;
import td.tontinecredit.api.repository.ContributionPaymentRepository;
import td.tontinecredit.api.repository.ContributionRepository;
import td.tontinecredit.api.repository.CycleRepository;
import td.tontinecredit.api.repository.GroupMembershipRepository;
import td.tontinecredit.api.repository.MemberRepository;
import td.tontinecredit.api.repository.TontineGroupRepository;
import td.tontinecredit.api.util.FieldCryptoService;

@Service
@RequiredArgsConstructor
public class ContributionService {

    private static final ZoneId CHAD = ZoneId.of("Africa/Ndjamena");
    private static final int MAX_BACKDATE_DAYS = 7;

    private final TontineGroupRepository groupRepository;
    private final GroupMembershipRepository membershipRepository;
    private final CycleRepository cycleRepository;
    private final ContributionRepository contributionRepository;
    private final ContributionPaymentRepository paymentRepository;
    private final MemberRepository memberRepository;
    private final FieldCryptoService crypto;
    private final SmsService sms;

    // ---------------------------------------------------------------
    // The treasurer records a payment (full or partial).
    // The manager records the treasurer's own payments.
    // ---------------------------------------------------------------
    @Transactional
    public ContributionResponse record(UUID callerId, UUID groupId, int cycleNumber,
                                       RecordContributionRequest req) {

        TontineGroup g = loadGroupForMember(callerId, groupId);
        if (!"active".equals(g.getStatus())) {
            throw new ApiException(HttpStatus.CONFLICT, "GROUP_NOT_ACTIVE", "Le groupe n'est pas actif.");
        }
        Cycle cycle = findCycle(groupId, cycleNumber);
        if (!"active".equals(cycle.getStatus())) {
            throw new ApiException(HttpStatus.CONFLICT, "CYCLE_NOT_ACTIVE",
                    "Seul le cycle en cours accepte des paiements.");
        }

        UUID payerId = req.memberId();
        UUID requiredRecorder = payerId.equals(g.getTreasurerId()) ? g.getManagerId() : g.getTreasurerId();
        if (!callerId.equals(requiredRecorder)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "NOT_AUTHORIZED_TO_RECORD",
                    payerId.equals(g.getTreasurerId())
                            ? "Le paiement du trésorier est enregistré par le manager."
                            : "Seul le trésorier du groupe peut enregistrer un paiement.");
        }

        if (memberRepository.findById(callerId).map(Member::isTreasurerBanned).orElse(false)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "TREASURER_BANNED",
                    "Ce compte n'est plus autorisé à enregistrer des opérations de trésorerie.");
        }

        Contribution k = contributionRepository.findForUpdate(cycle.getId(), payerId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "CONTRIBUTION_NOT_FOUND",
                        "Ce membre n'a pas de contribution dans ce cycle."));

        BigDecimal remaining = k.getAmount().subtract(k.getPaidAmount());
        if (remaining.signum() <= 0) {
            throw new ApiException(HttpStatus.CONFLICT, "ALREADY_FULLY_PAID",
                    "Cette contribution est déjà payée en totalité.");
        }
        BigDecimal amount = req.amount() != null ? req.amount() : remaining;
        if (amount.compareTo(remaining) > 0) {
            throw new ApiException(HttpStatus.CONFLICT, "AMOUNT_EXCEEDS_REMAINING",
                    "Le montant dépasse le reste à payer (" + plain(remaining) + " FCFA).");
        }

        LocalDate today = LocalDate.now(CHAD);
        LocalDate paid = req.paidDate() != null ? req.paidDate() : today;
        if (paid.isAfter(today) || paid.isBefore(today.minusDays(MAX_BACKDATE_DAYS))) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_PAID_DATE",
                    "La date de paiement doit être aujourd'hui ou dans les 7 derniers jours.");
        }

        ContributionPayment p = new ContributionPayment();
        p.setContributionId(k.getId());
        p.setAmount(amount);
        p.setPaidDate(paid);
        p.setRecordedBy(callerId);
        paymentRepository.save(p);

        recompute(k, paymentRepository.findByContributionId(k.getId()));
        contributionRepository.save(k);

        BigDecimal stillToPay = k.getAmount().subtract(k.getPaidAmount());
        memberRepository.findById(payerId).ifPresent(m ->
                sms.send(crypto.decrypt(m.getPhoneNumber()),
                        "TontineCredit : un paiement de " + plain(amount) + " FCFA a été enregistré à votre nom "
                        + "(cycle " + cycleNumber + ", groupe « " + g.getName() + " »). "
                        + (stillToPay.signum() > 0 ? "Reste à payer : " + plain(stillToPay) + " FCFA. " : "")
                        + "Confirmez-le dans l'application."));

        return toResponses(List.of(k)).get(0);
    }

    // ---------------------------------------------------------------
    // The member confirms ONE payment recorded in their name
    // ---------------------------------------------------------------
    @Transactional
    public ContributionResponse confirm(UUID callerId, UUID groupId, int cycleNumber, UUID paymentId) {

        loadGroupForMember(callerId, groupId);
        Cycle cycle = findCycle(groupId, cycleNumber);

        Contribution k = lockContributionOf(paymentId);
        ContributionPayment p = paymentRepository.lockById(paymentId).orElseThrow(this::paymentNotFound);

        // Not yours, or not in this cycle: it does not exist as far as you are concerned
        if (!k.getCycleId().equals(cycle.getId()) || !k.getMemberId().equals(callerId)) {
            throw paymentNotFound();
        }
        if (p.isVoided()) {
            throw new ApiException(HttpStatus.CONFLICT, "PAYMENT_VOIDED",
                    "Ce paiement a été annulé par le trésorier.");
        }
        if (p.isMemberConfirmed()) {
            throw new ApiException(HttpStatus.CONFLICT, "ALREADY_CONFIRMED",
                    "Vous avez déjà confirmé ce paiement.");
        }

        p.setMemberConfirmed(true);
        p.setMemberConfirmedAt(LocalDateTime.now());
        paymentRepository.save(p);
        return toResponses(List.of(k)).get(0);
    }

    // ---------------------------------------------------------------
    // The recorder voids a payment, only while the member has not confirmed it
    // ---------------------------------------------------------------
    @Transactional
    public ContributionResponse voidPayment(UUID callerId, UUID groupId, int cycleNumber, UUID paymentId) {

        loadGroupForMember(callerId, groupId);
        Cycle cycle = findCycle(groupId, cycleNumber);

        Contribution k = lockContributionOf(paymentId);
        ContributionPayment p = paymentRepository.lockById(paymentId).orElseThrow(this::paymentNotFound);

        if (!k.getCycleId().equals(cycle.getId())) {
            throw paymentNotFound();
        }
        if (!"active".equals(cycle.getStatus())) {
            throw new ApiException(HttpStatus.CONFLICT, "CYCLE_NOT_ACTIVE",
                    "Le cycle est clos : plus aucune modification possible.");
        }
        if (!p.getRecordedBy().equals(callerId)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "NOT_AUTHORIZED_TO_VOID",
                    "Seule la personne qui a enregistré ce paiement peut l'annuler.");
        }
        if (p.isMemberConfirmed()) {
            throw new ApiException(HttpStatus.CONFLICT, "PAYMENT_CONFIRMED",
                    "Un paiement confirmé par le membre ne peut plus être annulé.");
        }
        if (p.isVoided()) {
            throw new ApiException(HttpStatus.CONFLICT, "ALREADY_VOIDED", "Ce paiement est déjà annulé.");
        }

        p.setVoided(true);
        p.setVoidedAt(LocalDateTime.now());
        paymentRepository.save(p);

        recompute(k, paymentRepository.findByContributionId(k.getId()));
        contributionRepository.save(k);
        return toResponses(List.of(k)).get(0);
    }

    // ---------------------------------------------------------------
    // Who paid what in a cycle (visible to every accepted member)
    // ---------------------------------------------------------------
    @Transactional(readOnly = true)
    public List<ContributionResponse> listForCycle(UUID callerId, UUID groupId, int cycleNumber) {
        loadGroupForMember(callerId, groupId);
        Cycle cycle = findCycle(groupId, cycleNumber);
        return toResponses(contributionRepository.findByCycleId(cycle.getId()));
    }

    // ---------------------------------------------------------------
    // My payments waiting for my confirmation
    // ---------------------------------------------------------------
    @Transactional(readOnly = true)
    public List<AwaitingConfirmationResponse> awaitingMyConfirmation(UUID callerId) {

        List<Contribution> mine = contributionRepository.findByMemberId(callerId);
        if (mine.isEmpty()) {
            return List.of();
        }
        Map<UUID, Contribution> byId = mine.stream().collect(Collectors.toMap(Contribution::getId, c -> c));
        List<ContributionPayment> pending = paymentRepository
                .findByContributionIdInAndMemberConfirmedFalseAndVoidedFalse(byId.keySet());

        Map<UUID, Cycle> cycles = cycleRepository
                .findAllById(mine.stream().map(Contribution::getCycleId).collect(Collectors.toSet()))
                .stream().collect(Collectors.toMap(Cycle::getId, c -> c));
        Map<UUID, TontineGroup> groups = groupRepository
                .findAllById(cycles.values().stream().map(Cycle::getGroupId).collect(Collectors.toSet()))
                .stream().collect(Collectors.toMap(TontineGroup::getId, x -> x));

        return pending.stream().map(p -> {
            Cycle c = cycles.get(byId.get(p.getContributionId()).getCycleId());
            TontineGroup g = groups.get(c.getGroupId());
            return new AwaitingConfirmationResponse(p.getId(), g.getId(), g.getName(),
                    c.getCycleNumber(), p.getAmount(), p.getPaidDate());
        }).toList();
    }

    // ---------------------------------------------------------------
    // Helpers
    // ---------------------------------------------------------------

    /** Status and totals always follow the non-voided payments. */
    private void recompute(Contribution k, List<ContributionPayment> payments) {
        List<ContributionPayment> valid = payments.stream().filter(p -> !p.isVoided()).toList();
        BigDecimal total = valid.stream().map(ContributionPayment::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        k.setPaidAmount(total);

        if (total.signum() == 0) {
            k.setStatus("pending");
            k.setCompletedDate(null);
        } else if (total.compareTo(k.getAmount()) < 0) {
            k.setStatus("partial");
            k.setCompletedDate(null);
        } else {
            LocalDate completed = valid.stream().map(ContributionPayment::getPaidDate)
                    .max(Comparator.naturalOrder()).orElseThrow();
            k.setCompletedDate(completed);
            k.setStatus(completed.isAfter(k.getDueDate()) ? "late" : "on_time");
        }
    }

    /** Locks the contribution a payment belongs to, before touching the payment itself. */
    private Contribution lockContributionOf(UUID paymentId) {
        UUID contributionId = paymentRepository.findContributionIdById(paymentId)
                .orElseThrow(this::paymentNotFound);
        return contributionRepository.lockById(contributionId).orElseThrow(this::paymentNotFound);
    }

    /** Outsiders get "not found": they cannot even tell the group exists. */
    private TontineGroup loadGroupForMember(UUID callerId, UUID groupId) {
        TontineGroup g = groupRepository.findById(groupId).orElse(null);
        boolean isAccepted = g != null && membershipRepository
                .findByGroupIdAndMemberId(groupId, callerId)
                .map(m -> "accepted".equals(m.getStatus())).orElse(false);
        if (!isAccepted) {
            throw new ApiException(HttpStatus.NOT_FOUND, "GROUP_NOT_FOUND", "Groupe introuvable");
        }
        return g;
    }

    private Cycle findCycle(UUID groupId, int cycleNumber) {
        return cycleRepository.findByGroupIdAndCycleNumber(groupId, cycleNumber)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND,
                        "CYCLE_NOT_FOUND", "Cycle " + cycleNumber + " introuvable"));
    }

    private ApiException paymentNotFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "PAYMENT_NOT_FOUND", "Paiement introuvable");
    }

    private String plain(BigDecimal value) {
        return value.stripTrailingZeros().toPlainString();
    }

    private List<ContributionResponse> toResponses(List<Contribution> rows) {
        Set<UUID> memberIds = new HashSet<>();
        rows.forEach(k -> memberIds.add(k.getMemberId()));
        Map<UUID, String> names = memberRepository.findAllById(memberIds).stream()
                .collect(Collectors.toMap(Member::getId, Member::getFullName));

        Map<UUID, List<ContributionPayment>> payments = rows.isEmpty() ? Map.of()
                : paymentRepository.findByContributionIdIn(
                        rows.stream().map(Contribution::getId).toList())
                .stream().collect(Collectors.groupingBy(ContributionPayment::getContributionId));

        return rows.stream().map(k -> {
            List<ContributionPayment> list = payments.getOrDefault(k.getId(), List.of()).stream()
                    .sorted(Comparator.comparing(ContributionPayment::getRecordedAt)).toList();
            BigDecimal confirmed = list.stream()
                    .filter(p -> p.isMemberConfirmed() && !p.isVoided())
                    .map(ContributionPayment::getAmount)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            return new ContributionResponse(k.getMemberId(), names.getOrDefault(k.getMemberId(), ""),
                    k.getAmount(), k.getPaidAmount(), confirmed, k.getDueDate(),
                    k.getCompletedDate(), k.getStatus(),
                    list.stream().map(p -> new PaymentResponse(p.getId(), p.getAmount(),
                            p.getPaidDate(), p.isMemberConfirmed(), p.isVoided())).toList());
        }).toList();
    }
}