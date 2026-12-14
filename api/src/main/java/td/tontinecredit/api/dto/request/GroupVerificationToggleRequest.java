package td.tontinecredit.api.dto.request;

import jakarta.validation.constraints.NotNull;

public record GroupVerificationToggleRequest(@NotNull Boolean enabled) {}
