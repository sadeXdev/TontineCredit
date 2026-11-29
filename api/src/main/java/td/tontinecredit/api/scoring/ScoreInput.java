package td.tontinecredit.api.scoring;

import java.util.List;

/** Everything the engine needs to know about one member. It never touches the database. */
public record ScoreInput(List<GroupEvidence> groups, int tenureMonths,
                         int cleanPayouts, List<PenaltyEvidence> penalties) {

    public ScoreInput {
        groups = groups == null ? List.of() : List.copyOf(groups);
        penalties = penalties == null ? List.of() : List.copyOf(penalties);
        tenureMonths = Math.max(0, tenureMonths);
        cleanPayouts = Math.max(0, cleanPayouts);
    }

    /**
     * One completed, undisputed cycle of this member.
     * value = confirmed share of the amount due (0 to 1), times the late factor if it was late.
     * afterPot = the member had already received the pot when this cycle was due.
     */
    public record CycleEvidence(double value, boolean afterPot) {
        public CycleEvidence {
            if (value < 0.0 || value > 1.0) {
                throw new IllegalArgumentException("cycle value must be between 0 and 1: " + value);
            }
        }
    }

    /** One group the member took part in, with its completed cycles. */
    public record GroupEvidence(int ageMonths, boolean adminVerified, List<CycleEvidence> cycles) {
        public GroupEvidence {
            cycles = cycles == null ? List.of() : List.copyOf(cycles);
        }
    }

    /** A fraud penalty recorded by an admin decision. */
    public record PenaltyEvidence(int percent, int monthsAgo) {}
}