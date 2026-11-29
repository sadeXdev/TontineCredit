package td.tontinecredit.api.scoring;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.data.Offset.offset;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import td.tontinecredit.api.scoring.ScoreInput.CycleEvidence;
import td.tontinecredit.api.scoring.ScoreInput.GroupEvidence;
import td.tontinecredit.api.scoring.ScoreInput.PenaltyEvidence;

class ScoreEngineTest {

    private static final double LATE = 0.6;

    private final ScoreEngine engine = new ScoreEngine(new ScoreParameters());

    // ---------------- helpers: build a member's history in one line ----------------

    /** n completed cycles of one group; the member received the pot after cycle potAt. */
    private static GroupEvidence group(int ageMonths, int n, int potAt, double valuePerCycle, boolean admin) {
        List<CycleEvidence> cycles = new ArrayList<>();
        for (int i = 1; i <= n; i++) {
            cycles.add(new CycleEvidence(valuePerCycle, i > potAt));
        }
        return new GroupEvidence(ageMonths, admin, cycles);
    }

    private static GroupEvidence perfect(int age, int n, int potAt) {
        return group(age, n, potAt, 1.0, false);
    }

    /** Pays every cycle until the pot is received, then nothing. */
    private static GroupEvidence defaulter(int age, int n, int potAt) {
        List<CycleEvidence> cycles = new ArrayList<>();
        for (int i = 1; i <= n; i++) {
            cycles.add(new CycleEvidence(i <= potAt ? 1.0 : 0.0, i > potAt));
        }
        return new GroupEvidence(age, false, cycles);
    }

    private ScoreResult score(int tenure, int cleanPayouts, List<PenaltyEvidence> penalties,
                              GroupEvidence... groups) {
        return engine.compute(new ScoreInput(List.of(groups), tenure, cleanPayouts, penalties));
    }

    private int scoreOf(int tenure, GroupEvidence... groups) {
        return score(tenure, 0, List.of(), groups).score();
    }

    // ---------------- no data, thin data ----------------

    @Test
    void noCompletedCycle_meansNoScoreAndNothingForLenders() {
        ScoreResult r = engine.compute(new ScoreInput(List.of(), 0, 0, List.of()));
        assertThat(r.score()).isNull();
        assertThat(r.lenderVisible()).isFalse();
        assertThat(r.provisional()).isTrue();
        assertThat(r.factors()).isEmpty();
    }

    @Test
    void oneCycleInANewGroup_isProvisional_andHiddenFromLenders() {
        ScoreResult r = score(1, 0, List.of(), perfect(1, 1, 99));
        assertThat(r.score()).isBetween(483, 493);
        assertThat(r.provisional()).isTrue();
        assertThat(r.lenderVisible()).isFalse();
        assertThat(r.qualifyingCycles()).isZero();   // the group is too young to count
        assertThat(r.confidence()).isEqualTo("low");
    }

    @Test
    void threeCyclesInAGroupOldEnough_becomeVisibleToLenders_butWithLowConfidence() {
        ScoreResult r = score(4, 0, List.of(), perfect(4, 3, 99));
        assertThat(r.qualifyingCycles()).isEqualTo(3);
        assertThat(r.lenderVisible()).isTrue();
        assertThat(r.confidence()).isEqualTo("low");
        assertThat(r.score()).isBetween(554, 564);
    }

    // ---------------- the behaviors a lender cares about ----------------

    @Test
    void oneYearPerfect_isFair() {
        ScoreResult r = score(12, 0, List.of(), perfect(12, 12, 6));
        assertThat(r.score()).isBetween(654, 664);
        assertThat(r.band()).isEqualTo("fair");
        assertThat(r.risk()).isEqualTo("medium");
        assertThat(r.confidence()).isEqualTo("medium");
    }

    @Test
    void ordering_perfectBeatsLateBeatsPartialBeatsDefaulter() {
        int perfect = scoreOf(12, perfect(12, 12, 6));
        int late = scoreOf(12, group(12, 12, 6, LATE, false));
        int half = scoreOf(12, group(12, 12, 6, 0.5, false));
        int stopsAfterPot = scoreOf(12, defaulter(12, 12, 3));

        assertThat(perfect).isGreaterThan(late);
        assertThat(late).isGreaterThan(half);
        assertThat(half).isGreaterThan(stopsAfterPot);
        assertThat(stopsAfterPot).isBetween(439, 449);
    }

    @Test
    void stoppingAfterThePot_costsMoreThanBeingLate() {
        int late = scoreOf(12, group(12, 12, 6, LATE, false));
        int defaulter = scoreOf(12, defaulter(12, 12, 6));
        assertThat(late - defaulter).isGreaterThan(50);
    }

    @Test
    void waitingForThePot_isNotPunished() {
        // Same 6 perfect cycles, one member already received the pot, the other did not yet
        int waiting = scoreOf(6, perfect(6, 6, 99));
        int received = scoreOf(6, perfect(6, 6, 0));
        assertThat(Math.abs(waiting - received)).isLessThanOrEqualTo(15);
        assertThat(waiting).isBetween(588, 598);
    }

    // ---------------- long histories and the top band ----------------

    @Test
    void threeYearsInOneGroup_isGood_butNotExcellent() {
        assertThat(scoreOf(36, perfect(36, 36, 18))).isBetween(765, 775);
    }

    @Test
    void threeYearsInTwoGroups_isJustBelowExcellent() {
        ScoreResult r = score(36, 0, List.of(), perfect(36, 36, 18), perfect(36, 36, 18));
        assertThat(r.score()).isBetween(791, 799);
        assertThat(r.band()).isEqualTo("good");
    }

    @Test
    void excellentNeedsSeveralGroupsAndCleanPayoutsAsARole() {
        ScoreResult r = score(36, 5, List.of(),
                perfect(36, 36, 18), perfect(36, 36, 18), perfect(36, 36, 18));
        assertThat(r.score()).isBetween(838, 848);
        assertThat(r.band()).isEqualTo("excellent");
        assertThat(r.risk()).isEqualTo("low");
        assertThat(r.confidence()).isEqualTo("high");
    }

    // ---------------- fraud defenses ----------------

    @Test
    void adminVerifiedGroupsNeverCountMoreThanTheCap() {
        int organic = scoreOf(40, perfect(40, 36, 18));
        int verified = scoreOf(40, group(40, 36, 18, 1.0, true));
        assertThat(verified).isLessThan(organic);
    }

    @Test
    void aFraudPenaltyCutsThePointsAboveTheFloor() {
        int clean = scoreOf(12, perfect(12, 12, 6));
        ScoreResult r = score(12, 0, List.of(new PenaltyEvidence(50, 2)), perfect(12, 12, 6));
        assertThat(r.penaltyMultiplier()).isEqualTo(0.5);
        assertThat(r.score()).isBetween(477, 483);
        assertThat(r.score()).isCloseTo(300 + Math.round((clean - 300) * 0.5f), offset(1));
    }

    @Test
    void anOldPenalty_isForgotten() {
        int clean = scoreOf(12, perfect(12, 12, 6));
        ScoreResult r = score(12, 0, List.of(new PenaltyEvidence(50, 30)), perfect(12, 12, 6));
        assertThat(r.score()).isEqualTo(clean);
        assertThat(r.penaltyMultiplier()).isEqualTo(1.0);
    }

    @Test
    void theScoreNeverLeavesTheScale() {
        ScoreResult worst = score(0, 0,
                List.of(new PenaltyEvidence(100, 0)), defaulter(12, 12, 0));
        ScoreResult best = score(100, 50, List.of(),
                perfect(100, 100, 50), perfect(100, 100, 50), perfect(100, 100, 50));
        assertThat(worst.score()).isEqualTo(300);
        assertThat(best.score()).isLessThanOrEqualTo(850);
    }

    // ---------------- the "why" panel ----------------

    @Test
    void factorPointsAddUpToTheScore_whenThereIsNoPenalty() {
        ScoreResult r = score(12, 0, List.of(), perfect(12, 12, 6));
        double points = r.factors().stream().mapToDouble(ScoreResult.Factor::points).sum();
        assertThat(300 + points).isCloseTo(r.score().doubleValue(), offset(1.0));
    }

    @Test
    void factorWeightsAlwaysAddUpToOne() {
        ScoreResult waiting = score(6, 0, List.of(), perfect(6, 6, 99));
        ScoreResult received = score(12, 0, List.of(), perfect(12, 12, 6));
        for (ScoreResult r : List.of(waiting, received)) {
            assertThat(r.factors().stream().mapToDouble(ScoreResult.Factor::weight).sum())
                    .isCloseTo(1.0, offset(1e-9));
        }
    }

    // ---------------- safety nets ----------------

    @Test
    void weightsThatDoNotAddUpToOne_stopTheApplication() {
        ScoreParameters bad = new ScoreParameters();
        bad.setWeightPost(0.40);
        assertThatThrownBy(() -> new ScoreEngine(bad))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("add up to 1.0");
    }

    @Test
    void aCycleValueOutsideZeroToOne_isRefused() {
        assertThatThrownBy(() -> new CycleEvidence(1.2, false))
                .isInstanceOf(IllegalArgumentException.class);
    }
}