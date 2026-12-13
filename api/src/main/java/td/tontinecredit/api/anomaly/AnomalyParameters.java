package td.tontinecredit.api.anomaly;

import lombok.Getter;
import lombok.Setter;

/** Every threshold is a setting: app.anomaly.<name-with-dashes> in application-dev.yml. */
@Getter
@Setter
public class AnomalyParameters {

    // A member who joined or created this many groups within this many days
    private int manyGroupsCount = 4;
    private int manyGroupsDays = 7;

    // A group with at least this many members (not counting its creator) who all accepted
    // within this many minutes
    private int syncMinMembers = 5;
    private int syncWindowMinutes = 15;

    // One device used by at least this many accounts (accounts declared "shared" are not flagged)
    private int deviceMinAccounts = 3;

    // A member who recorded payouts that got this many disputes within this many days
    private int disputeCount = 2;
    private int disputeDays = 180;

    // A lender who made this many lookups within this many minutes
    private int burstLookups = 40;
    private int burstMinutes = 60;

    // Do not raise the same flag again within this many days (whatever its status)
    private int cooldownDays = 30;
}