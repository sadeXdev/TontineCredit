package td.tontinecredit.api.scoring;

import java.util.List;

/**
 * The outcome of one calculation.
 * score is null when the member has no completed cycle yet.
 */
public record ScoreResult(Integer score, String band, String risk,
                          boolean provisional, boolean lenderVisible,
                          String confidence, int qualifyingCycles,
                          double penaltyMultiplier, List<Factor> factors) {

    /**
     * One line of the "why" panel.
     * value = 0 to 1. weight = share of the score. points = what it adds to the score
     * on the 300 to 850 scale, before any fraud penalty.
     */
    public record Factor(String key, double value, double weight, double points) {}

    public static ScoreResult noHistory() {
        return new ScoreResult(null, null, null, true, false, "none", 0, 1.0, List.of());
    }
}