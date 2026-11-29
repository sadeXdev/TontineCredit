package td.tontinecredit.api.dto.response;

import java.math.BigDecimal;
import java.util.UUID;

/** type = "recipient" (did you receive it?) or "witness" (do you acknowledge it?) */
public record PayoutTaskResponse(UUID groupId, String groupName, int cycleNumber,
                                 String type, BigDecimal amount, String recipientName) {}