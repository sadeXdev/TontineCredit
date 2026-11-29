package td.tontinecredit.api.scoring;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Turns raw database rows into a ScoreInput. Pure code: no database, no Spring.
 * Only completed, undisputed cycles are handed to it by the repository.
 */
public final class EvidenceBuilder {

    private EvidenceBuilder() {}

    /** A completed cycle where the member owed a contribution. */
    public record CycleRow(UUID contributionId, UUID groupId, int cycleNumber,
                           BigDecimal amountDue, LocalDate dueDate) {}

    /** A payment that the member confirmed (voided ones are never passed in). */
    public record PaymentRow(UUID contributionId, BigDecimal amount, LocalDate paidDate) {}

    public record GroupRow(UUID groupId, LocalDateTime createdAt, boolean adminVerified) {}

    /** A completed cycle where this member was the beneficiary. */
    public record PotRow(UUID groupId, int cycleNumber) {}

    public record PenaltyRow(int percent, LocalDateTime createdAt) {}

    public static ScoreInput build(List<CycleRow> cycles, List<PaymentRow> payments,
                                   List<GroupRow> groups, List<PotRow> pots,
                                   List<PenaltyRow> penalties, LocalDateTime firstJoined,
                                   int cleanPayouts, LocalDateTime now, double lateFactor) {

        LocalDate today = now.toLocalDate();

        // Confirmed money per contribution, on time at full weight, late at lateFactor
        Map<UUID, Double> weightedPaid = new HashMap<>();
        Map<UUID, LocalDate> dueByContribution = new HashMap<>();
        for (CycleRow c : cycles) {
            dueByContribution.put(c.contributionId(), c.dueDate());
        }
        for (PaymentRow p : payments) {
            LocalDate due = dueByContribution.get(p.contributionId());
            if (due == null) {
                continue;
            }
            double factor = p.paidDate().isAfter(due) ? lateFactor : 1.0;
            weightedPaid.merge(p.contributionId(), p.amount().doubleValue() * factor, Double::sum);
        }

        // When did the member receive the pot in each group?
        Map<UUID, Integer> potCycle = new HashMap<>();
        for (PotRow r : pots) {
            potCycle.merge(r.groupId(), r.cycleNumber(), Math::min);
        }

        Map<UUID, List<ScoreInput.CycleEvidence>> byGroup = new LinkedHashMap<>();
        for (CycleRow c : cycles) {
            double due = c.amountDue().doubleValue();
            double value = due <= 0 ? 0.0
                    : Math.min(1.0, weightedPaid.getOrDefault(c.contributionId(), 0.0) / due);
            Integer pot = potCycle.get(c.groupId());
            boolean afterPot = pot != null && c.cycleNumber() > pot;
            byGroup.computeIfAbsent(c.groupId(), k -> new ArrayList<>())
                   .add(new ScoreInput.CycleEvidence(value, afterPot));
        }

        List<ScoreInput.GroupEvidence> groupEvidence = new ArrayList<>();
        for (GroupRow g : groups) {
            List<ScoreInput.CycleEvidence> list = byGroup.get(g.groupId());
            if (list == null || list.isEmpty()) {
                continue;
            }
            int age = (int) ChronoUnit.MONTHS.between(g.createdAt().toLocalDate(), today);
            groupEvidence.add(new ScoreInput.GroupEvidence(Math.max(0, age), g.adminVerified(), list));
        }

        int tenure = firstJoined == null ? 0
                : (int) ChronoUnit.MONTHS.between(firstJoined.toLocalDate(), today);

        List<ScoreInput.PenaltyEvidence> pen = new ArrayList<>();
        for (PenaltyRow p : penalties) {
            int ago = (int) ChronoUnit.MONTHS.between(p.createdAt().toLocalDate(), today);
            pen.add(new ScoreInput.PenaltyEvidence(p.percent(), Math.max(0, ago)));
        }

        return new ScoreInput(groupEvidence, tenure, cleanPayouts, pen);
    }
}