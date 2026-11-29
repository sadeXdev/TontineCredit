package td.tontinecredit.api.dto.response;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public record CycleResponse(int cycleNumber, int roundNumber, UUID beneficiaryId,
                            String beneficiaryName, LocalDate dueDate,
                            BigDecimal potAmount, String status) {}