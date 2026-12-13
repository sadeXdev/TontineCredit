package td.tontinecredit.api.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

public record ProposeTreasurerRequest(
        @NotNull UUID newTreasurerId,
        @NotBlank @Size(min = 5, max = 500, message = "La raison doit contenir 5 à 500 caractères")
        String reason) {}
