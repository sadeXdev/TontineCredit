package td.tontinecredit.api.dto.response;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

public record PayoutResponse(int cycleNumber, String status, String recipientName,
                             BigDecimal amount, BigDecimal expectedAmount,
                             BigDecimal confirmedCollected, BigDecimal shortfall,
                             boolean exceedsConfirmed, LocalDate distributionDate,
                             boolean recipientConfirmed, int quorumEligible,
                             int quorumRequired, long quorumConfirmed, long disputes,
                             LocalDateTime quorumDeadline, LocalDateTime completedAt,
                             String recipientComment) {}