package td.tontinecredit.api.dto.request;

import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;

public record ActivateGroupRequest(@NotNull LocalDate firstCycleDate) {}