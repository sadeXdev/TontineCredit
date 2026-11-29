package td.tontinecredit.api.dto.request;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** "amount" is optional: if absent, the full remaining amount is recorded. */
public record RecordContributionRequest(
        @NotNull UUID memberId,
        @Positive @Digits(integer = 10, fraction = 2) BigDecimal amount,
        LocalDate paidDate) {}