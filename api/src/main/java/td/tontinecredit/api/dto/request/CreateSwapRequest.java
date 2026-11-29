package td.tontinecredit.api.dto.request;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CreateSwapRequest(
        @NotNull @Min(1) Integer cycleNumberA,
        @NotNull @Min(1) Integer cycleNumberB,
        @NotBlank @Size(min = 5, max = 500, message = "La raison doit contenir 5 à 500 caractères")
        String reason) {}