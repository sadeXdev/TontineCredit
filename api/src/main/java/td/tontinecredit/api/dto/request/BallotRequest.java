package td.tontinecredit.api.dto.request;

import jakarta.validation.constraints.NotNull;

public record BallotRequest(@NotNull Boolean approve) {}
