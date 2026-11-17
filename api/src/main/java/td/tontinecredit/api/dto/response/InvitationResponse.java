package td.tontinecredit.api.dto.response;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

public record InvitationResponse(UUID groupId, String groupName,
                                 BigDecimal contributionAmount, String frequency,
                                 int maxMembers, String managerName,
                                 LocalDateTime invitedAt) {}