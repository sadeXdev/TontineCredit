package td.tontinecredit.api.service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import td.tontinecredit.api.dto.response.ScoreResponse;
import td.tontinecredit.api.entity.Member;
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

@Service
@RequiredArgsConstructor
public class ScoreService {

    private final ScoreEvidenceRepository evidence;
    private final ScoreEngine engine;
    private final ScoreParameters params;
    private final MemberRepository memberRepository;

    @Transactional(readOnly = true)
    public ScoreResponse myScore(UUID memberId, String lang) {
        Member member = memberRepository.findById(memberId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "MEMBER_NOT_FOUND",
                        "Membre introuvable"));
        ScoreResult r = compute(member);
        String band = r.score() == null ? null : (r.provisional() ? "Provisoire" : r.band());
        return new ScoreResponse(r.score(), band, r.provisional(), r.confidence(),
                r.qualifyingCycles(), params.getLenderMinCycles(), r.factors(),
                ScoreTips.forResult(r, lang), LocalDateTime.now());
    }

    /** Reads the evidence from the database and runs the engine. Writes nothing. */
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
}