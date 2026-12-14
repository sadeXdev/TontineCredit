package td.tontinecredit.api.service;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import td.tontinecredit.api.dto.response.LenderScoreView;
import td.tontinecredit.api.dto.response.ScoreResponse;
import td.tontinecredit.api.entity.Member;
import td.tontinecredit.api.event.ScoreRecalcRequested;
import td.tontinecredit.api.exception.ApiException;
import td.tontinecredit.api.repository.MemberRepository;
import td.tontinecredit.api.repository.ScoreEvidenceRepository;
import td.tontinecredit.api.scoring.EvidenceBuilder;
import td.tontinecredit.api.scoring.EvidenceBuilder.CycleRow;
import td.tontinecredit.api.scoring.EvidenceBuilder.PaymentRow;
import td.tontinecredit.api.scoring.ScoreEngine;
import td.tontinecredit.api.scoring.ScoreInput;
import td.tontinecredit.api.scoring.ScoreParameters;
import td.tontinecredit.api.scoring.ScoreResult;
import td.tontinecredit.api.scoring.ScoreTips;

@Slf4j
@Service
@RequiredArgsConstructor
public class ScoreService {

    private final ScoreEvidenceRepository evidence;
    private final ScoreEngine engine;
    private final ScoreParameters params;
    private final MemberRepository memberRepository;

    // ---------------------------------------------------------------
    // What the member sees: always calculated live, so it is never stale
    // ---------------------------------------------------------------
    @Transactional(readOnly = true)
    public ScoreResponse myScore(UUID memberId, String lang) {
        Member member = findMember(memberId);
        ScoreResult r = compute(member);
        String band = r.score() == null ? null : (r.provisional() ? ScoreTips.provisionalLabel(lang) : r.band());
        return new ScoreResponse(r.score(), band, r.provisional(), r.confidence(),
                r.qualifyingCycles(), params.getLenderMinCycles(), r.factors(),
                ScoreTips.forResult(r, lang), LocalDateTime.now());
    }

    // ---------------------------------------------------------------
    // What a lender sees: nothing until 3 qualifying cycles
    // ---------------------------------------------------------------
    @Transactional(readOnly = true)
    public LenderScoreView lenderView(UUID memberId) {
        ScoreResult r = compute(findMember(memberId));
        int required = params.getLenderMinCycles();
        if (r.score() == null || !r.lenderVisible()) {
            return new LenderScoreView(false, null, null, null, r.confidence(),
                    r.qualifyingCycles(), required,
                    "Historique insuffisant : " + r.qualifyingCycles() + " / " + required
                    + " cycles qualifiants.");
        }
        return new LenderScoreView(true, r.score(), r.band(), r.risk(), r.confidence(),
                r.qualifyingCycles(), required, null);
    }

    // ---------------------------------------------------------------
    // Saves the score on the member row, after the triggering transaction committed
    // ---------------------------------------------------------------
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void onRecalcRequested(ScoreRecalcRequested event) {
        for (UUID id : event.memberIds()) {
            try {
                recalculate(id);
            } catch (Exception e) {
                // A scoring problem must never break a payout or a dispute decision
                log.error("Score recalculation failed for member {}", id, e);
            }
        }
    }

    public void recalculate(UUID memberId) {
        Member member = findMember(memberId);
        ScoreResult r = compute(member);
        if (r.score() != null) {
            member.setCreditScore(BigDecimal.valueOf(r.score()));
        }
        member.setScoreUpdatedAt(LocalDateTime.now());
        memberRepository.save(member);
    }

    // ---------------------------------------------------------------
    // Reads the evidence from the database and runs the engine. Writes nothing.
    // ---------------------------------------------------------------
    public ScoreResult compute(Member member) {
        UUID id = member.getId();
        List<CycleRow> cycles = evidence.completedCycles(id);
        if (cycles.isEmpty()) {
            return ScoreResult.noHistory();
        }
        Set<UUID> contributionIds = cycles.stream().map(CycleRow::contributionId).collect(Collectors.toSet());
        Set<UUID> groupIds = cycles.stream().map(CycleRow::groupId).collect(Collectors.toSet());
        List<PaymentRow> payments = evidence.confirmedPayments(contributionIds);

        LocalDateTime firstJoined = evidence.firstAccepted(id);
        if (firstJoined == null) {
            firstJoined = member.getCreatedAt();
        }

        ScoreInput input = EvidenceBuilder.build(
                cycles, payments, evidence.groups(groupIds), evidence.potsReceived(id),
                evidence.penalties(id), firstJoined, evidence.cleanPayoutsRecorded(id),
                LocalDateTime.now(), params.getLateFactor());
        return engine.compute(input);
    }

    private Member findMember(UUID memberId) {
        return memberRepository.findById(memberId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "MEMBER_NOT_FOUND",
                        "Membre introuvable"));
    }
}