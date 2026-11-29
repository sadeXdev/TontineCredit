package td.tontinecredit.api.dto.response;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public record PaymentResponse(UUID id, BigDecimal amount, LocalDate paidDate,
                              boolean memberConfirmed, boolean voided) {}