package td.tontinecredit.api.dto.request;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** confirmed = true: "yes". confirmed = false: dispute, and a reason is then required. */
public record RespondRequest(@NotNull Boolean confirmed, @Size(max = 500) String reason) {}