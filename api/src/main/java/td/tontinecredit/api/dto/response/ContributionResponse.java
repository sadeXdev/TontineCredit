package td.tontinecredit.api.dto.response;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record ContributionResponse(UUID memberId, String fullName,
                                   BigDecimal amountDue, BigDecimal paidAmount,
                                   BigDecimal confirmedAmount, LocalDate dueDate,
                                   LocalDate completedDate, String status,
                                   List<PaymentResponse> payments) {}