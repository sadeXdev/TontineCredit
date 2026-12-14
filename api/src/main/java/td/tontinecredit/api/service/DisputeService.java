package td.tontinecredit.api.service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import td.tontinecredit.api.dto.response.DisputeDetailResponse;
import td.tontinecredit.api.dto.response.DisputeSummaryResponse;
import td.tontinecredit.api.dto.response.PagedResponse;
import td.tontinecredit.api.entity.Cycle;
import td.tontinecredit.api.entity.Dispute;
import td.tontinecredit.api.entity.DisputeStatement;
import td.tontinecredit.api.entity.DistributionConfirmation;
import td.tontinecredit.api.entity.GroupMembership;
import td.tontinecredit.api.entity.Member;
import td.tontinecredit.api.entity.PotDistribution;
import td.tontinecredit.api.entity.ScorePenalty;
import td.tontinecredit.api.entity.TontineGroup;
import td.tontinecredit.api.exception.ApiException;
import td.tontinecredit.api.repository.CycleRepository;
import td.tontinecredit.api.repository.DisputeRepository;
import td.tontinecredit.api.repository.DisputeStatementRepository;
import td.tontinecredit.api.repository.DistributionConfirmationRepository;
import td.tontinecredit.api.repository.GroupMembershipRepository;
import td.tontinecredit.api.repository.MemberRepository;
import td.tontinecredit.api.repository.PotDistributionRepository;
import td.tontinecredit.api.repository.ScorePenaltyRepository;
import td.tontinecredit.api.repository.TontineGroupRepository;
import td.tontinecredit.api.util.FieldCryptoService;
import java.util.Set;
import td.tontinecredit.api.event.ScoreRecalcRequested;

@Service
@RequiredArgsConstructor
public class DisputeService {

    private static final int MAX_PAGE_SIZE = 100;
    private static final int TREASURER_FRAUD_PENALTY = 30;
    private static final int RECIPIENT_FRAUD_PENALTY = 50;
    private static final int VOUCHER_FRAUD_PENALTY = 10;
    private static final int WARNINGS_BEFORE_BAN = 3;

    private final DisputeRepository disputeRepository;
    private final DisputeStatementRepository statementRepository;
    private final ScorePenaltyRepository penaltyRepository;
    private final PotDistributionRepository payoutRepository;
    private final DistributionConfirmationRepository confirmationRepository;
    private final CycleRepository cycleRepository;
    private final TontineGroupRepository groupRepository;
    private final GroupMembershipRepository membershipRepository;
    private final MemberRepository memberRepository;
    private final AuditService auditService;
    private final FieldCryptoService crypto;
    private final SmsService sms;
    private final ApplicationEventPublisher events;

    // ---------------------------------------------------------------
    // A party submits a written statement (once, cannot be edited)
    // ---------------------------------------------------------------
    @Transactional
    public void addStatement(UUID callerId, UUID groupId, int cycleNumber, String text) {

        boolean isMember = membershipRepository.findByGroupIdAndMemberId(groupId, callerId)
                .map(m -> "accepted".equals(m.getStatus())).orElse(false);
        if (!isMember) {
            throw new ApiException(HttpStatus.NOT_FOUND, "GROUP_NOT_FOUND", "Groupe introuvable");
        }
        Cycle cycle = cycleRepository.findByGroupIdAndCycleNumber(groupId, cycleNumber)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "CYCLE_NOT_FOUND", "Cycle introuvable"));
        PotDistribution d = payoutRepository.findByCycleIdAndStatusNot(cycle.getId(), "voided")
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "DISPUTE_NOT_FOUND", "Aucun litige"));
        Dispute dp = disputeRepository.findByDistributionId(d.getId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "DISPUTE_NOT_FOUND", "Aucun litige"));

        if (!"open".equals(dp.getStatus())) {
            throw new ApiException(HttpStatus.CONFLICT, "DISPUTE_CLOSED", "Ce litige est déjà résolu.");
        }

        boolean isParty = callerId.equals(d.getRecipientId()) || callerId.equals(d.getRecordedBy())
                || callerId.equals(dp.getOpenedBy())
                || confirmationRepository.findByDistributionId(d.getId()).stream()
                        .anyMatch(c -> c.getMemberId().equals(callerId) && "disputed".equals(c.getResponse()));
        if (!isParty) {
            throw new ApiException(HttpStatus.FORBIDDEN, "NOT_A_PARTY",
                    "Seules les parties concernées peuvent déposer une déclaration.");
        }
        if (statementRepository.existsByDisputeIdAndMemberId(dp.getId(), callerId)) {
            throw new ApiException(HttpStatus.CONFLICT, "STATEMENT_ALREADY_SUBMITTED",
                    "Vous avez déjà déposé votre déclaration.");
        }

        DisputeStatement s = new DisputeStatement();
        s.setDisputeId(dp.getId());
        s.setMemberId(callerId);
        s.setStatement(text.trim());
        statementRepository.save(s);
    }

    // ---------------------------------------------------------------
    // Admin: the queue
    // ---------------------------------------------------------------
    @Transactional(readOnly = true)
    public PagedResponse<DisputeSummaryResponse> list(String status, int page, int size) {
        if (!"open".equals(status) && !"resolved".equals(status)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_STATUS",
                    "Valeurs permises : open, resolved");
        }
        int safePage = Math.max(page, 1);
        int safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);

        Page<Dispute> result = disputeRepository.findByStatusOrderByOpenedAtAsc(
                status, PageRequest.of(safePage - 1, safeSize));

        return new PagedResponse<>(result.getContent().stream().map(this::summary).toList(),
                safePage, safeSize, result.getTotalPages(), result.getTotalElements());
    }

    // ---------------------------------------------------------------
    // Admin: one case file
    // ---------------------------------------------------------------
    @Transactional(readOnly = true)
    public DisputeDetailResponse get(UUID disputeId) {
        return detail(disputeRepository.findById(disputeId).orElseThrow(this::notFound));
    }

    // ---------------------------------------------------------------
    // Admin: resolve with one of the four outcomes
    // ---------------------------------------------------------------
    @Transactional
    public DisputeDetailResponse resolve(UUID adminId, UUID disputeId, String type, String note) {

        // Lock the group first, then read everything fresh
        UUID groupId = disputeRepository.findGroupIdById(disputeId).orElseThrow(this::notFound);
        TontineGroup g = groupRepository.findByIdForUpdate(groupId).orElseThrow(this::notFound);

        Dispute dp = disputeRepository.findById(disputeId).orElseThrow(this::notFound);
        if (!"open".equals(dp.getStatus())) {
            throw new ApiException(HttpStatus.CONFLICT, "DISPUTE_ALREADY_RESOLVED",
                    "Ce litige est déjà résolu.");
        }
        PotDistribution d = payoutRepository.findById(dp.getDistributionId()).orElseThrow(this::notFound);
        Cycle cycle = cycleRepository.findById(d.getCycleId()).orElseThrow(this::notFound);

        switch (type) {
            case "treasurer_error" -> {
                Member m = memberRepository.findById(d.getRecordedBy()).orElseThrow(this::notFound);
                m.setTreasurerWarnings(m.getTreasurerWarnings() + 1);
                if (m.getTreasurerWarnings() >= WARNINGS_BEFORE_BAN) {
                    m.setTreasurerBanned(true);
                }
                memberRepository.save(m);
                voidAndReopen(d, cycle);
            }
            case "unresolved" -> voidAndReopen(d, cycle);
            case "treasurer_fraud" -> {
                addPenalty(d.getRecordedBy(), TREASURER_FRAUD_PENALTY, "treasurer_fraud", dp);
                Member m = memberRepository.findById(d.getRecordedBy()).orElseThrow(this::notFound);
                m.setTreasurerBanned(true);
                memberRepository.save(m);
                penalizeVoucher(g, dp, d.getRecordedBy());
                suspend(g);
            }
            case "recipient_fraud" -> {
                addPenalty(d.getRecipientId(), RECIPIENT_FRAUD_PENALTY, "recipient_fraud", dp);
                penalizeVoucher(g, dp, d.getRecipientId());
                suspend(g);
            }
            default -> throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_RESOLUTION",
                    "Type de résolution inconnu.");
        }

        dp.setStatus("resolved");
        dp.setResolutionType(type);
        dp.setResolutionNote(note.trim());
        dp.setResolvedBy(adminId);
        dp.setResolvedAt(LocalDateTime.now());
        disputeRepository.save(dp);

        // Neutral message: nobody is named or accused
        List<UUID> everyone = membershipRepository.findByGroupIdAndStatus(groupId, "accepted").stream()
                .map(GroupMembership::getMemberId).toList();
        memberRepository.findAllById(everyone).forEach(m -> sms.send(crypto.decrypt(m.getPhoneNumber()),
                "TontineCredit : le litige du cycle " + cycle.getCycleNumber() + " du groupe « "
                + g.getName() + " » a été examiné par l'administration."));

        auditService.record(adminId, "RESOLVED_DISPUTE", "DISPUTE", disputeId, type + " : " + note.trim());
        return detail(dp);
    }

    // ---------------------------------------------------------------
    // Outcome helpers
    // ---------------------------------------------------------------
    private void voidAndReopen(PotDistribution d, Cycle cycle) {
        d.setStatus("voided");
        cycle.setStatus("active");
        payoutRepository.save(d);
        cycleRepository.save(cycle);
    }

    private void suspend(TontineGroup g) {
        g.setStatus("suspended");
        groupRepository.save(g);
    }

    /** The voucher answers for the group. Skipped when the voucher is the fraudster (already penalized). */
    private void penalizeVoucher(TontineGroup g, Dispute dp, UUID alreadyPenalized) {
        if ("organic".equals(g.getVouchingType())
                && g.getVoucherId() != null
                && !g.getVoucherId().equals(alreadyPenalized)) {
            addPenalty(g.getVoucherId(), VOUCHER_FRAUD_PENALTY, "voucher_fraud", dp);
        }
    }

    private void addPenalty(UUID memberId, int percent, String kind, Dispute dp) {
        ScorePenalty p = new ScorePenalty();
        p.setMemberId(memberId);
        p.setPercent(percent);
        p.setKind(kind);
        p.setDisputeId(dp.getId());
        penaltyRepository.save(p);
        events.publishEvent(new ScoreRecalcRequested(Set.of(memberId)));
    }

    // ---------------------------------------------------------------
    // Response builders
    // ---------------------------------------------------------------
    private DisputeSummaryResponse summary(Dispute dp) {
        PotDistribution d = payoutRepository.findById(dp.getDistributionId()).orElseThrow(this::notFound);
        Cycle c = cycleRepository.findById(d.getCycleId()).orElseThrow(this::notFound);
        TontineGroup g = groupRepository.findById(c.getGroupId()).orElseThrow(this::notFound);

        return new DisputeSummaryResponse(dp.getId(), g.getName(), c.getCycleNumber(),
                nameOf(d.getRecipientId()), nameOf(d.getRecordedBy()),
                d.getAmount(), d.getExpectedAmount(),
                dp.getOpenedBy() == null ? "Système (délai de 48 h dépassé)" : nameOf(dp.getOpenedBy()),
                dp.getReason(), dp.getOpenedAt(), dp.getStatus(), dp.getResolutionType());
    }

    private DisputeDetailResponse detail(Dispute dp) {
        PotDistribution d = payoutRepository.findById(dp.getDistributionId()).orElseThrow(this::notFound);

        List<DisputeDetailResponse.WitnessDispute> witnesses = confirmationRepository
                .findByDistributionId(d.getId()).stream()
                .filter(c -> "disputed".equals(c.getResponse()))
                .map((DistributionConfirmation c) ->
                        new DisputeDetailResponse.WitnessDispute(nameOf(c.getMemberId()), c.getComment()))
                .toList();

        List<DisputeDetailResponse.StatementResponse> statements = statementRepository
                .findByDisputeIdOrderBySubmittedAtAsc(dp.getId()).stream()
                .map(s -> new DisputeDetailResponse.StatementResponse(
                        nameOf(s.getMemberId()), s.getStatement(), s.getSubmittedAt()))
                .toList();

        return new DisputeDetailResponse(summary(dp), d.getRecipientComment(), witnesses,
                statements, dp.getResolutionNote(), dp.getResolvedAt());
    }

    private String nameOf(UUID memberId) {
        return memberRepository.findById(memberId).map(Member::getFullName).orElse("");
    }

    private ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "DISPUTE_NOT_FOUND", "Litige introuvable");
    }
}