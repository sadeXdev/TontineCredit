package td.tontinecredit.api.dto.response;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public record AwaitingConfirmationResponse(UUID paymentId, UUID groupId, String groupName,
                                           int cycleNumber, BigDecimal amount, LocalDate paidDate) {}