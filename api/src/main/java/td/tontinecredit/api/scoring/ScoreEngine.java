package td.tontinecredit.api.scoring;

import java.util.ArrayList;
import java.util.List;
import td.tontinecredit.api.scoring.ScoreInput.CycleEvidence;
import td.tontinecredit.api.scoring.ScoreInput.GroupEvidence;
import td.tontinecredit.api.scoring.ScoreInput.PenaltyEvidence;
import td.tontinecredit.api.scoring.ScoreResult.Factor;

/**
 * A pure function: same input, same score. No database, no clock, no randomness.
 * That is what makes it testable and explainable.
 */
public class ScoreEngine {

    private final ScoreParameters p;

    public ScoreEngine(ScoreParameters parameters) {
        parameters.validate();
        this.p = parameters;
    }

    public ScoreResult compute(ScoreInput in) {

        int totalCycles = in.groups().stream().mapToInt(g -> g.cycles().size()).sum();
        if (totalCycles == 0) {
            return ScoreResult.noHistory();
        }

        double sumW = 0, sumWV = 0;        // all cycles, weighted by group age
        double postW = 0, postWV = 0;      // only cycles after the member received the pot
        double groupEvidence = 0, groupSum = 0;
        int qualifyingCycles = 0, qualifyingGroups = 0;

        for (GroupEvidence g : in.groups()) {
            if (g.cycles().isEmpty()) {
                continue;
            }
            double w = ageWeight(g);
            if (g.ageMonths() >= p.getAgeYoungMonths()) {
                qualifyingGroups++;
                qualifyingCycles += g.cycles().size();
            }
            double valueSum = 0;
            for (CycleEvidence c : g.cycles()) {
                valueSum += c.value();
                sumW += w;
                sumWV += w * c.value();
                if (c.afterPot()) {
                    postW += w;
                    postWV += w * c.value();
                }
            }
            groupEvidence += w * g.cycles().size();
            groupSum += w * valueSum;
        }

        double consistency = shrink(sumWV / sumW, sumW);
        double post = postW > 0 ? shrink(postWV / postW, postW) : p.getNeutral();
        double group = shrink(groupSum / groupEvidence, groupEvidence);
        double duration = Math.min(1.0, in.tenureMonths() / (double) p.getDurationFullMonths());
        double multi = multiGroupValue(qualifyingGroups);
        double role = Math.min(1.0, in.cleanPayouts() / (double) p.getRoleFullCount());

        // The post-pot factor earns its weight gradually. Until then, its share
        // goes to consistency, so a member still waiting for the pot is not punished.
        double postWeight = p.getWeightPost() * Math.min(1.0, postW / p.getPostRampCycles());
        double consistencyWeight = p.getWeightConsistency() + (p.getWeightPost() - postWeight);

        List<Factor> factors = new ArrayList<>();
        factors.add(factor("post_pot_behavior", post, postWeight));
        factors.add(factor("payment_consistency", consistency, consistencyWeight));
        factors.add(factor("participation_duration", duration, p.getWeightDuration()));
        factors.add(factor("group_quality", group, p.getWeightGroup()));
        factors.add(factor("multi_group", multi, p.getWeightMulti()));
        factors.add(factor("role_history", role, p.getWeightRole()));

        double total = factors.stream().mapToDouble(f -> f.weight() * f.value()).sum();
        double penaltyMultiplier = penaltyMultiplier(in.penalties());

        // Penalties only cut the points above the floor, so nobody drops below 300
        long rounded = Math.round(p.getFloor() + p.getRange() * total * penaltyMultiplier);
        int score = (int) Math.max(p.getFloor(), Math.min(p.getFloor() + p.getRange(), rounded));

        boolean provisional = qualifyingCycles < p.getLenderMinCycles();
        return new ScoreResult(score, band(score), risk(score), provisional, !provisional,
                confidence(qualifyingCycles), qualifyingCycles, penaltyMultiplier, factors);
    }

    // -----------------------------------------------------------------

    private Factor factor(String key, double value, double weight) {
        return new Factor(key, value, weight, weight * value * p.getRange());
    }

    private double shrink(double raw, double evidence) {
        return (raw * evidence + p.getNeutral() * p.getShrinkK()) / (evidence + p.getShrinkK());
    }

    private double ageWeight(GroupEvidence g) {
        int age = g.ageMonths();
        double w;
        if (age < p.getAgeYoungMonths()) {
            w = p.getAgeYoungWeight();
        } else if (age < p.getAgeMidMonths()) {
            w = p.getAgeMidWeight();
        } else if (age < p.getAgeMatureMonths()) {
            w = p.getAgeMatureWeight();
        } else {
            w = p.getAgeFullWeight();
        }
        return g.adminVerified() ? Math.min(w, p.getAdminVerifiedCap()) : w;
    }

    private double multiGroupValue(int trustedGroups) {
        if (trustedGroups <= 0) return 0.0;
        if (trustedGroups == 1) return p.getMultiOneGroup();
        if (trustedGroups == 2) return p.getMultiTwoGroups();
        return 1.0;
    }

    private double penaltyMultiplier(List<PenaltyEvidence> penalties) {
        double m = 1.0;
        for (PenaltyEvidence pe : penalties) {
            if (pe.monthsAgo() < p.getPenaltyMonths()) {
                m *= 1.0 - Math.max(0, Math.min(100, pe.percent())) / 100.0;
            }
        }
        return m;
    }

    private String band(int score) {
        if (score >= p.getBandExcellent()) return "excellent";
        if (score >= p.getBandGood()) return "good";
        if (score >= p.getBandFair()) return "fair";
        return "poor";
    }

    private String risk(int score) {
        if (score >= p.getBandGood()) return "low";
        if (score >= p.getBandFair()) return "medium";
        return "high";
    }

    private String confidence(int qualifyingCycles) {
        if (qualifyingCycles >= p.getConfidenceHighCycles()) return "high";
        if (qualifyingCycles >= p.getConfidenceMediumCycles()) return "medium";
        return "low";
    }
}