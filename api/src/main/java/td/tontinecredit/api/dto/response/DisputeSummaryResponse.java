package td.tontinecredit.api.dto.response;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

public record DisputeSummaryResponse(UUID id, String groupName, int cycleNumber,
                                     String recipientName, String recordedByName,
                                     BigDecimal amount, BigDecimal expectedAmount,
                                     String openedByName, String reason,
                                     LocalDateTime openedAt, String status,
                                     String resolutionType) {}