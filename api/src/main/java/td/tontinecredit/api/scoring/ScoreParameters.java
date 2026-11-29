package td.tontinecredit.api.scoring;

import lombok.Getter;
import lombok.Setter;

/**
 * Every tunable number of the credit score. The defaults below are used when
 * application.yml says nothing; any value can be overridden under "app.score".
 */
@Getter
@Setter
public class ScoreParameters {

    // Weight of each factor. They must add up to 1.0 (checked at startup).
    private double weightPost = 0.30;          // payments AFTER receiving the pot
    private double weightConsistency = 0.25;   // on time / late / partial / missed
    private double weightDuration = 0.20;
    private double weightGroup = 0.10;         // how well the member's groups pay
    private double weightMulti = 0.10;         // trusted in several groups
    private double weightRole = 0.05;          // clean payouts recorded as treasurer/manager

    // How one cycle is valued: confirmed share of the amount due, times this if late
    private double lateFactor = 0.6;

    // Little evidence pulls a factor toward "neutral": value = (raw*n + neutral*k) / (n + k)
    private double shrinkK = 3.0;
    private double neutral = 0.5;

    // How much evidence is needed before a factor earns its full weight
    private int durationFullMonths = 36;
    private int roleFullCount = 5;
    private double postRampCycles = 3.0;

    // Score scale: floor + range * (weighted total)  =>  300 to 850
    private int floor = 300;
    private int range = 550;

    // Group age: the younger the group, the less its data counts
    private int ageYoungMonths = 3;
    private int ageMidMonths = 12;
    private int ageMatureMonths = 36;
    private double ageYoungWeight = 0.10;
    private double ageMidWeight = 0.35;
    private double ageMatureWeight = 0.75;
    private double ageFullWeight = 1.0;
    private double adminVerifiedCap = 0.75;    // admin-verified groups never count more than this

    // Number of trusted groups -> value of the multi-group factor (3 or more = 1.0)
    private double multiOneGroup = 0.4;
    private double multiTwoGroups = 0.7;

    // Fraud penalties last this long
    private int penaltyMonths = 24;

    // Lenders only see a score from this many cycles (in groups old enough to count)
    private int lenderMinCycles = 3;

    // Confidence labels shown next to the score, by number of qualifying cycles
    private int confidenceMediumCycles = 6;
    private int confidenceHighCycles = 18;

    // Bands
    private int bandFair = 600;
    private int bandGood = 700;
    private int bandExcellent = 800;

    /** Refuses a tuning mistake loudly instead of producing wrong scores quietly. */
    public void validate() {
        double sum = weightPost + weightConsistency + weightDuration
                + weightGroup + weightMulti + weightRole;
        if (Math.abs(sum - 1.0) > 1e-9) {
            throw new IllegalStateException("app.score weights must add up to 1.0, but add up to " + sum);
        }
        if (range <= 0 || shrinkK <= 0 || postRampCycles <= 0
                || durationFullMonths <= 0 || roleFullCount <= 0) {
            throw new IllegalStateException("app.score: range, shrink-k, post-ramp-cycles, "
                    + "duration-full-months and role-full-count must be positive");
        }
        if (!(bandFair < bandGood && bandGood < bandExcellent)) {
            throw new IllegalStateException("app.score bands must increase: fair < good < excellent");
        }
    }
}