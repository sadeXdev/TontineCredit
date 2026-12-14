package td.tontinecredit.api.dto.request;

import jakarta.validation.constraints.NotNull;

public record VouchResponseRequest(@NotNull Boolean accept) {}
