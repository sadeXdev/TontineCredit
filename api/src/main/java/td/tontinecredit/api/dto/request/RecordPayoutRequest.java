package td.tontinecredit.api.dto.request;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;
import java.time.LocalDate;

public record RecordPayoutRequest(
        @NotNull @Positive @Digits(integer = 12, fraction = 2) BigDecimal amount,
        LocalDate distributionDate) {}