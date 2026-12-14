package td.tontinecredit.api.dto.request;

import jakarta.validation.constraints.NotNull;
import java.util.UUID;

public record ProposeVoucherRequest(@NotNull UUID voucherId) {}
