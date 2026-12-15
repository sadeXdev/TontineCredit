package td.tontinecredit.api.dto.response;

import java.math.BigDecimal;
import java.util.UUID;

/** currentCycle is null when no cycle is running (group pending or finished). */
public record MyGroupResponse(UUID id, String name, BigDecimal contributionAmount, String frequency,
                              String status, String myRole, int acceptedMembers, int maxMembers,
                              Integer currentCycle, int totalCycles) {}