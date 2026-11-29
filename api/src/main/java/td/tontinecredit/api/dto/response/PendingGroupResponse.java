package td.tontinecredit.api.dto.response;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

public record PendingGroupResponse(UUID id, String name, String managerName,
                                   BigDecimal contributionAmount, String frequency,
                                   int maxMembers, long acceptedMembers,
                                   boolean rolesAssigned, LocalDateTime createdAt) {}